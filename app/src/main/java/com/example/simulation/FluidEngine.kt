package com.example.simulation

import java.util.Arrays
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

data class ProbeSample(
    val gridX: Int,
    val gridY: Int,
    val material: MaterialType,
    val temperatureC: Float,
    val isBurning: Boolean = false,
    val tapDispenseMaterial: MaterialType? = null,
    val materialId: Byte = material.id,
    val tapDispenseMaterialId: Byte? = tapDispenseMaterial?.id,
    val moltenParentMaterial: MaterialType? = null,
    val moltenParentMaterialId: Byte? = moltenParentMaterial?.id,
    val absorbedLiquidId: Byte? = null
)

class FullEngineState(
    val width: Int,
    val height: Int,
    val ambientTempC: Float,
    val gravityScale: Float,
    val gravityX: Float,
    val gravityY: Float,
    val thermalVision: Boolean,
    val autoCraftEnabled: Boolean,
    val tickCounter: Int,
    val types: ByteArray,
    val temps: FloatArray,
    val life: ByteArray,
    val vx: FloatArray,
    val vy: FloatArray,
    val fracX: FloatArray,
    val fracY: FloatArray,
    val burning: BooleanArray,
    val flameStyle: ByteArray,
    val fuelRemainder: FloatArray,
    val noCraftMask: BooleanArray
)

/**
 * High-resolution 2D thermodynamic fluid, powder, & reactive combustion engine (162x264 grid, 324x528 crisp 2x render).
 * - Sub-pixel fractional velocity accumulators + axis-separated collision resolution (zero corner snagging)
 * - Bidirectional hydrostatic liquid leveling + calm settling (no surface jitter at rest)
 * - Bidirectional density displacement & buoyancy (heavy liquids/powders sink, light powders float)
 * - Granular powder physics, Sand->Glass thermal fusion, metallic glints, ballistic Sparks, localized Shockwaves
 * - Sandbox powder crafting combinations + zero-allocation hot loops for consistent frame pacing
 */
class FluidEngine(
    val width: Int = GRID_WIDTH,
    val height: Int = GRID_HEIGHT
) {
    companion object {
        const val GRID_WIDTH = 162
        const val GRID_HEIGHT = 264
        const val RENDER_SCALE = 2
        private const val MAX_FX_PARTICLES = 384
        private const val FX_KIND_FIZZ: Byte = 0
        private const val FX_KIND_EMBER: Byte = 1
        private const val FX_KIND_SPLASH: Byte = 2
        private const val FX_KIND_SPARKLE: Byte = 3
    }

    val size: Int = width * height
    val renderWidth: Int = width * RENDER_SCALE
    val renderHeight: Int = height * RENDER_SCALE
    val renderSize: Int = renderWidth * renderHeight

    val types = ByteArray(size)
    val temps = FloatArray(size) { 22f }
    val life = ByteArray(size)
    val vx = FloatArray(size)
    val vy = FloatArray(size)
    private val fracX = FloatArray(size)
    private val fracY = FloatArray(size)
    val burning = BooleanArray(size)
    val flameStyle = ByteArray(size)
    private val fuelRemainder = FloatArray(size)
    private val noCraftMask = BooleanArray(size)
    private val stampedTick = IntArray(size)
    private val cellColorBuffer = IntArray(size)
    private val rowHasMover = BooleanArray(height) { true }
    private val rowHasContent = BooleanArray(height) { true }
    private val rowHasThermo = BooleanArray(height) { true }
    private val rowHasLiquid = BooleanArray(height) { false }
    val pixelBuffer = IntArray(renderSize)

    // Zero-allocation transient sub-pixel visual particle pool (rendered at 2x resolution)
    private val fxX = FloatArray(MAX_FX_PARTICLES)
    private val fxY = FloatArray(MAX_FX_PARTICLES)
    private val fxVx = FloatArray(MAX_FX_PARTICLES)
    private val fxVy = FloatArray(MAX_FX_PARTICLES)
    private val fxLife = FloatArray(MAX_FX_PARTICLES)
    private val fxMaxLife = FloatArray(MAX_FX_PARTICLES)
    private val fxColor = IntArray(MAX_FX_PARTICLES)
    private val fxKind = ByteArray(MAX_FX_PARTICLES)
    private var fxCursor = 0
    var activeFxParticleCount: Int = 0
        private set

    // O(1) flat lookup tables indexed by (id.toInt() and 0x7F) to eliminate per-cell MaterialCatalog branching
    private var cachedCatalogVer: Int = -1
    private var cachedConfigVer: Int = -1
    private val matPhaseOrd = IntArray(128)
    private val matDensity = FloatArray(128)
    private val matViscosity = IntArray(128) { 1 }
    private val matCond = FloatArray(128)
    private val matInvCp = FloatArray(128) { 1f }
    private val matBaseColor = IntArray(128)
    private val matAccentColor = IntArray(128)
    private val matBrightAccentColor = IntArray(128)
    private val matInteriorLiquidColor = IntArray(128)
    private val matDefaultTemp = FloatArray(128) { 22f }
    private val matCalmMinTemp = FloatArray(128) { -270f }
    private val matCalmMaxTemp = FloatArray(128) { 3190f }
    private val matHasFlash = BooleanArray(128)
    private val matFlashPt = FloatArray(128)
    private val matAutoIgn = FloatArray(128)
    private val matBurnRate = FloatArray(128)
    private val matCombTemp = FloatArray(128) { 22f }
    private val matFlameStyle = ByteArray(128)
    private val matProducesSmoke = BooleanArray(128)
    private val matIsOxidizer = BooleanArray(128)
    private val matIsRocketProp = BooleanArray(128)
    private val matMiscOrd = IntArray(128)
    private val matHasFreezePt = BooleanArray(128)
    private val matFreezePt = FloatArray(128)
    private val matHasBoilPt = BooleanArray(128)
    private val matBoilPt = FloatArray(128)
    private val matIsThermalSpecial = BooleanArray(128)
    private val matIsCraftPowder = BooleanArray(128)
    private val matMisciblePair = BooleanArray(128 * 128)

    var ambientTempC: Float = 22f
    private var prevAmbientTempC: Float = 22f
    var gravityScale: Float = 1.0f
    var gravityX: Float = 0.0f
    var gravityY: Float = 1.0f
    var thermalVision: Boolean = false
    var autoCraftEnabled: Boolean = true
    var activeParticleCount: Int = 0
        private set
    var liquidParticleCount: Int = 0
        private set
    var averageTempC: Float = 22f
        private set
    var maxTempC: Float = 22f
        private set

    private var tickCounter = 1
    private var shockwavesThisTick = 0
    private var sawLiquidThisTick = true
    private var tapLikelyPresent = true
    private var hasAnyActiveThermoRow = true

    fun hasRenderActivity(): Boolean = hasAnyActiveThermoRow || activeFxParticleCount > 0 || thermalVision

    private class FastRng(var state: Int = 0x6D2B79F5) {
        fun nextFloat(): Float {
            var x = state
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            if (x == 0) x = 0x6D2B79F5
            state = x
            return (x ushr 8) * (1.0f / 16777216.0f)
        }
        fun nextBoolean(): Boolean {
            var x = state
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            if (x == 0) x = 0x6D2B79F5
            state = x
            return (x and 1) == 0
        }
        fun nextInt(bound: Int): Int {
            if (bound <= 1) return 0
            var x = state
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            if (x == 0) x = 0x6D2B79F5
            state = x
            return (x ushr 1) % bound
        }
        fun nextInt(from: Int, until: Int): Int {
            if (from >= until) return from
            val range = until - from
            return from + nextInt(range)
        }
    }
    private val rng = FastRng(42)

    init {
        ensureMaterialCache()
    }

    private fun ensureMaterialCache() {
        val catV = CustomFuelRegistry.catalogVersion
        val cfgV = BlockConfigRegistry.configVersion
        if (catV == cachedCatalogVer && cfgV == cachedConfigVer) return
        cachedCatalogVer = catV
        cachedConfigVer = cfgV
        val liquidOrd = PhaseState.LIQUID.ordinal
        for (idInt in 0 until 128) {
            val id = idInt.toByte()
            val enumMat = MaterialCatalog.enumOrNull(id)
            val custom = MaterialCatalog.customSpec(id)
            if (enumMat == null && custom == null) {
                matPhaseOrd[idInt] = PhaseState.EMPTY.ordinal
                matDensity[idInt] = 0f
                matViscosity[idInt] = 1
                matCond[idInt] = 0.04f
                matInvCp[idInt] = 1f
                matBaseColor[idInt] = 0xFF000000.toInt()
                matAccentColor[idInt] = 0xFF000000.toInt()
                matBrightAccentColor[idInt] = 0xFF202020.toInt()
                matDefaultTemp[idInt] = 22f
                matHasFlash[idInt] = false
                matFlashPt[idInt] = 0f
                matAutoIgn[idInt] = 0f
                matBurnRate[idInt] = 0f
                matCombTemp[idInt] = 22f
                matFlameStyle[idInt] = 0
                matProducesSmoke[idInt] = false
                matIsOxidizer[idInt] = false
                matIsRocketProp[idInt] = false
                matMiscOrd[idInt] = MiscibilityGroup.NONE.ordinal
                matHasFreezePt[idInt] = false
                matFreezePt[idInt] = 0f
                matHasBoilPt[idInt] = false
                matBoilPt[idInt] = 0f
                matIsThermalSpecial[idInt] = idInt == (MaterialType.EMPTY.id.toInt() and 0x7F)
                matIsCraftPowder[idInt] = false
                continue
            }
            val phaseO = if (custom != null) liquidOrd else MaterialCatalog.phase(id).ordinal
            matPhaseOrd[idInt] = phaseO
            matDensity[idInt] = MaterialCatalog.density(id)
            matViscosity[idInt] = MaterialCatalog.viscosity(id).coerceIn(1, 10)
            matCond[idInt] = MaterialCatalog.thermalConductivity(id)
            matInvCp[idInt] = 1f / MaterialCatalog.specificHeat(id).coerceAtLeast(0.12f)
            val bc = MaterialCatalog.baseColor(id)
            val ac = MaterialCatalog.accentColor(id)
            matBaseColor[idInt] = bc
            matAccentColor[idInt] = ac
            matBrightAccentColor[idInt] = ColorPaletteHelper.brighten(ac)
            matInteriorLiquidColor[idInt] = lerpColor(bc, 0xFF000000.toInt(), 0.10f)
            matDefaultTemp[idInt] = MaterialCatalog.defaultTempC(id)
            val fp = MaterialCatalog.flashPointC(id)
            val ai = MaterialCatalog.autoIgnitionC(id)
            matHasFlash[idInt] = fp != null
            matFlashPt[idInt] = fp ?: 0f
            matAutoIgn[idInt] = ai ?: ((fp ?: 0f) + 180f)
            matBurnRate[idInt] = MaterialCatalog.burnRatePerTick(id)
            matCombTemp[idInt] = MaterialCatalog.combustionTempC(id)
            matFlameStyle[idInt] = MaterialCatalog.flameColorStyle(id)
            matProducesSmoke[idInt] = MaterialCatalog.producesSmoke(id)
            matIsOxidizer[idInt] = MaterialCatalog.isOxidizer(id)
            matIsRocketProp[idInt] = MaterialCatalog.isRocketPropellant(id)
            matMiscOrd[idInt] = MaterialCatalog.miscibility(id).ordinal
            val fr = MaterialCatalog.freezingPointC(id)
            matHasFreezePt[idInt] = fr != null
            matFreezePt[idInt] = fr ?: 0f
            val bp = MaterialCatalog.boilingPointC(id)
            matHasBoilPt[idInt] = bp != null
            matBoilPt[idInt] = bp ?: 0f

            var calmMin = if (fr != null) fr + 4f else -270f
            var calmMax = 3190f
            if (bp != null) calmMax = min(calmMax, bp - 5f)
            if (fp != null) calmMax = min(calmMax, min(fp, matAutoIgn[idInt]) - 12f)
            when (id) {
                MaterialType.WATER.id -> {
                    calmMin = max(calmMin, 3f)
                    calmMax = min(calmMax, 92f)
                }
                MaterialType.HEAVY_BRINE.id -> {
                    calmMin = max(calmMin, -18f)
                    calmMax = min(calmMax, 102f)
                }
                MaterialType.SOLID_GALLIUM.id -> calmMax = min(calmMax, 25f)
                MaterialType.LIQUID_GALLIUM.id -> calmMin = max(calmMin, 31f)
                MaterialType.PARAFFIN_WAX.id -> calmMax = min(calmMax, 50f)
                MaterialType.TIN.id -> calmMax = min(calmMax, 222f)
                MaterialType.LEAD.id -> calmMax = min(calmMax, 315f)
                MaterialType.SOLID_ALUMINUM.id, MaterialType.ALUMINUM_DUST.id -> calmMax = min(calmMax, 640f)
                MaterialType.SOLID_GOLD.id -> calmMax = min(calmMax, 1045f)
                MaterialType.COPPER_WALL.id -> calmMax = min(calmMax, 1065f)
                MaterialType.BASALT.id -> calmMax = min(calmMax, 1260f)
                MaterialType.STEEL.id -> calmMax = min(calmMax, 1350f)
                MaterialType.SAND.id -> calmMax = min(calmMax, 1430f)
                MaterialType.BRICK.id -> calmMax = min(calmMax, 1500f)
                MaterialType.CONCRETE.id, MaterialType.OBSIDIAN.id -> calmMax = min(calmMax, 1630f)
                MaterialType.SOLID_TITANIUM.id, MaterialType.TITANIUM_POWDER.id -> calmMax = min(calmMax, 1650f)
                MaterialType.GLASS.id -> calmMax = min(calmMax, 1830f)
                MaterialType.CERAMIC.id -> calmMax = min(calmMax, 2480f)
            }
            matCalmMinTemp[idInt] = calmMin
            matCalmMaxTemp[idInt] = calmMax

            matIsCraftPowder[idInt] = id == MaterialType.OXIDISER_SALT.id ||
                id == MaterialType.CHARCOAL_DUST.id || id == MaterialType.SULFUR_POWDER.id ||
                id == MaterialType.ALUMINUM_DUST.id || id == MaterialType.MAGNESIUM_GRAIN.id ||
                id == MaterialType.IRON_OXIDE.id || id == MaterialType.SAND.id ||
                id == MaterialType.COPPER_SALT.id || id == MaterialType.STRONTIUM_SALT.id ||
                id == MaterialType.TITANIUM_POWDER.id || id == MaterialType.IRON_FILINGS.id

            matIsThermalSpecial[idInt] = phaseO == PhaseState.EMPTY.ordinal ||
                phaseO == PhaseState.GAS.ordinal ||
                id == MaterialType.TORCH.id || id == MaterialType.LAVA.id ||
                id == MaterialType.URANIUM.id || id == MaterialType.PLUTONIUM.id ||
                id == MaterialType.RADIUM.id || id == MaterialType.PHOSPHORUS.id ||
                id == MaterialType.DRY_ICE.id || id == MaterialType.MOLTEN_METAL.id ||
                id == MaterialType.MOLTEN_TIN.id || id == MaterialType.SODIUM.id ||
                id == MaterialType.LITHIUM.id || id == MaterialType.SOLID_SODIUM.id ||
                id == MaterialType.SOLID_POTASSIUM.id || id == MaterialType.CALCIUM_CARBIDE.id ||
                id == MaterialType.POLYACRYLIC.id || id == MaterialType.POLYACRYLIC_GEL.id ||
                id == MaterialType.SALT.id || id == MaterialType.SOIL.id ||
                id == MaterialType.MUD.id || id == MaterialType.SNOW.id ||
                id == MaterialType.HONEY.id || id == MaterialType.ICE.id ||
                id == MaterialType.CLAY.id || id == MaterialType.CHALK.id ||
                id == MaterialType.EXPLODER.id || id == MaterialType.PEROXIDE.id ||
                id == MaterialType.HYDRAZINE.id || id == MaterialType.HYDROX.id ||
                id == MaterialType.LOX.id || id == MaterialType.LIQUID_NITROGEN.id ||
                id == MaterialType.LIQUID_METHANE.id || id == MaterialType.SUPERFLUID_HE.id ||
                id == MaterialType.NITRIC_ACID.id || id == MaterialType.SULFURIC_ACID.id ||
                id == MaterialType.HYDROCHLORIC_ACID.id || id == MaterialType.CITRIC_ACID.id
        }
        val noneOrd = MiscibilityGroup.NONE.ordinal
        val amphOrd = MiscibilityGroup.AMPHIPHILIC.ordinal
        val hcOrd = MiscibilityGroup.HYDROCARBON.ordinal
        val aqOrd = MiscibilityGroup.AQUEOUS.ordinal
        matMisciblePair.fill(false)
        for (i1 in 0 until 128) {
            if (matPhaseOrd[i1] != liquidOrd) continue
            val m1 = matMiscOrd[i1]
            if (m1 == noneOrd) continue
            val rowOff = i1 shl 7
            for (i2 in 0 until 128) {
                if (i1 == i2 || matPhaseOrd[i2] != liquidOrd) continue
                val m2 = matMiscOrd[i2]
                if (m2 == noneOrd) continue
                if (m1 == m2 ||
                    (m1 == amphOrd && (m2 == hcOrd || m2 == aqOrd)) ||
                    (m2 == amphOrd && (m1 == hcOrd || m1 == aqOrd))
                ) {
                    matMisciblePair[rowOff or i2] = true
                }
            }
        }
    }

    private fun fastAreMiscible(id1: Byte, id2: Byte): Boolean =
        id1 != id2 && matMisciblePair[((id1.toInt() and 0x7F) shl 7) or (id2.toInt() and 0x7F)]

    private fun markRowNeighborhoodDirty(y: Int) {
        if (y in 0 until height) {
            rowHasThermo[y] = true
            rowHasMover[y] = true
        }
        if (y > 0) {
            rowHasThermo[y - 1] = true
            rowHasMover[y - 1] = true
        }
        if (y + 1 < height) {
            rowHasThermo[y + 1] = true
            rowHasMover[y + 1] = true
        }
        hasAnyActiveThermoRow = true
    }

    fun markAllRowsDirty() {
        rowHasMover.fill(true)
        rowHasContent.fill(true)
        rowHasThermo.fill(true)
        rowHasLiquid.fill(true)
        hasAnyActiveThermoRow = true
        tapLikelyPresent = true
    }

    fun clear() {
        types.fill(MaterialType.EMPTY.id)
        temps.fill(ambientTempC)
        life.fill(0)
        vx.fill(0f)
        vy.fill(0f)
        fracX.fill(0f)
        fracY.fill(0f)
        burning.fill(false)
        flameStyle.fill(0)
        fuelRemainder.fill(0f)
        noCraftMask.fill(false)
        stampedTick.fill(0)
        rowHasMover.fill(false)
        rowHasContent.fill(false)
        rowHasThermo.fill(false)
        rowHasLiquid.fill(false)
        hasAnyActiveThermoRow = false
        tapLikelyPresent = false
        prevAmbientTempC = ambientTempC
        fxLife.fill(0f)
        fxCursor = 0
        activeFxParticleCount = 0
        activeParticleCount = 0
        liquidParticleCount = 0
        averageTempC = ambientTempC
        maxTempC = ambientTempC
    }

    fun loadSnapshot(
        loadedTypes: ByteArray,
        loadedTemps: FloatArray,
        loadedLife: ByteArray
    ) {
        ensureMaterialCache()
        clear()
        markAllRowsDirty()
        val count = min(size, loadedTypes.size)
        System.arraycopy(loadedTypes, 0, types, 0, count)
        System.arraycopy(loadedTemps, 0, temps, 0, count)
        System.arraycopy(loadedLife, 0, life, 0, count)
        for (i in 0 until count) {
            val id = types[i]
            val idInt = id.toInt() and 0x7F
            if (matBurnRate[idInt] > 0f && matHasFlash[idInt]) {
                val savedRem = (life[i].toInt() and 0xFF).toFloat()
                fuelRemainder[i] = if (savedRem > 0f) savedRem.coerceAtMost(100f) else 100f
            } else if (id == MaterialType.MOLTEN_METAL.id || id == MaterialType.LAVA.id) {
                flameStyle[i] = life[i]
            }
        }
        recomputeStats()
    }

    fun captureFullState(): FullEngineState = FullEngineState(
        width = width,
        height = height,
        ambientTempC = ambientTempC,
        gravityScale = gravityScale,
        gravityX = gravityX,
        gravityY = gravityY,
        thermalVision = thermalVision,
        autoCraftEnabled = autoCraftEnabled,
        tickCounter = tickCounter,
        types = types.copyOf(),
        temps = temps.copyOf(),
        life = life.copyOf(),
        vx = vx.copyOf(),
        vy = vy.copyOf(),
        fracX = fracX.copyOf(),
        fracY = fracY.copyOf(),
        burning = burning.copyOf(),
        flameStyle = flameStyle.copyOf(),
        fuelRemainder = fuelRemainder.copyOf(),
        noCraftMask = noCraftMask.copyOf()
    )

    fun restoreFullState(state: FullEngineState) {
        clear()
        markAllRowsDirty()
        ambientTempC = state.ambientTempC
        gravityScale = state.gravityScale
        gravityX = state.gravityX
        gravityY = state.gravityY
        thermalVision = state.thermalVision
        autoCraftEnabled = state.autoCraftEnabled
        tickCounter = state.tickCounter.coerceAtLeast(1)

        if (state.width == width && state.height == height) {
            val count = min(size, state.types.size)
            System.arraycopy(state.types, 0, types, 0, count)
            System.arraycopy(state.temps, 0, temps, 0, count)
            System.arraycopy(state.life, 0, life, 0, count)
            System.arraycopy(state.vx, 0, vx, 0, count)
            System.arraycopy(state.vy, 0, vy, 0, count)
            System.arraycopy(state.fracX, 0, fracX, 0, count)
            System.arraycopy(state.fracY, 0, fracY, 0, count)
            System.arraycopy(state.burning, 0, burning, 0, count)
            System.arraycopy(state.flameStyle, 0, flameStyle, 0, count)
            System.arraycopy(state.fuelRemainder, 0, fuelRemainder, 0, count)
            System.arraycopy(state.noCraftMask, 0, noCraftMask, 0, count)
        } else {
            val srcW = state.width.coerceAtLeast(1)
            val srcH = state.height.coerceAtLeast(1)
            for (dy in 0 until height) {
                val sy = (dy * srcH) / height
                for (dx in 0 until width) {
                    val sx = (dx * srcW) / width
                    val sIdx = sy * srcW + sx
                    val dIdx = dy * width + dx
                    if (sIdx < state.types.size) {
                        types[dIdx] = state.types[sIdx]
                        temps[dIdx] = state.temps[sIdx]
                        life[dIdx] = state.life[sIdx]
                        vx[dIdx] = state.vx[sIdx]
                        vy[dIdx] = state.vy[sIdx]
                        fracX[dIdx] = state.fracX[sIdx]
                        fracY[dIdx] = state.fracY[sIdx]
                        burning[dIdx] = state.burning[sIdx]
                        flameStyle[dIdx] = state.flameStyle[sIdx]
                        fuelRemainder[dIdx] = state.fuelRemainder[sIdx]
                        noCraftMask[dIdx] = state.noCraftMask[sIdx]
                    }
                }
            }
        }
        recomputeStats()
    }

    private fun dominantDownDx(): Int {
        val gx = gravityX
        val gy = gravityY
        if (abs(gx) + abs(gy) < 0.08f || abs(gy) >= abs(gx)) return 0
        return if (gx >= 0f) 1 else -1
    }

    private fun dominantDownDy(): Int {
        val gx = gravityX
        val gy = gravityY
        if (abs(gx) + abs(gy) < 0.08f) return 1
        return if (abs(gy) >= abs(gx)) (if (gy >= 0f) 1 else -1) else 0
    }

    fun paintDisc(
        centerX: Int,
        centerY: Int,
        radius: Int,
        material: MaterialType,
        erase: Boolean = false
    ): Int = paintDisc(centerX, centerY, radius.toFloat(), material.id, erase)

    fun paintDisc(
        centerX: Int,
        centerY: Int,
        radiusCells: Float,
        material: MaterialType,
        erase: Boolean = false
    ): Int = paintDisc(centerX, centerY, radiusCells, material.id, erase)

    fun paintDisc(
        centerX: Int,
        centerY: Int,
        radiusCells: Float,
        materialId: Byte,
        erase: Boolean = false
    ): Int {
        ensureMaterialCache()
        var addedCount = 0
        val clampedR = radiusCells.coerceAtLeast(0f)
        val maxR = kotlin.math.ceil(clampedR.toDouble()).toInt()
        val rSq = clampedR * clampedR
        val downDx = dominantDownDx()
        val downDy = dominantDownDy()
        val hasGrav = abs(gravityX) + abs(gravityY) >= 0.08f
        val solidOrd = PhaseState.SOLID.ordinal
        val gasOrd = PhaseState.GAS.ordinal
        val liqOrd = PhaseState.LIQUID.ordinal
        val powOrd = PhaseState.POWDER.ordinal
        val matIdInt = materialId.toInt() and 0x7F
        val matPhaseO = matPhaseOrd[matIdInt]
        val matDefTemp = matDefaultTemp[matIdInt]
        val needsFuel = matPhaseO == liqOrd || matPhaseO == powOrd || (matBurnRate[matIdInt] > 0f && matHasFlash[matIdInt])
        for (dy in -maxR..maxR) {
            val y = centerY + dy
            if (y !in 0 until height) continue
            markRowNeighborhoodDirty(y)
            for (dx in -maxR..maxR) {
                val x = centerX + dx
                if (x !in 0 until width) continue
                if ((dx * dx + dy * dy).toFloat() <= rSq) {
                    val idx = y * width + x
                    if (erase) {
                        clearCell(idx)
                    } else {
                        val existingId = types[idx]
                        val existingIdInt = existingId.toInt() and 0x7F
                        val existingPhaseO = matPhaseOrd[existingIdInt]
                        when (materialId) {
                            MaterialType.FIRE.id, MaterialType.BLUE_FLAME.id, MaterialType.CHEMICAL_FLAME.id -> {
                                val fStyle: Byte = when (materialId) {
                                    MaterialType.BLUE_FLAME.id -> 1
                                    MaterialType.CHEMICAL_FLAME.id -> 8
                                    else -> 0
                                }
                                val heatAdd = if (materialId == MaterialType.BLUE_FLAME.id) 185f else 95f
                                val riseVx = if (hasGrav) -downDx * 0.65f else 0f
                                val riseVy = if (hasGrav) -downDy * (if (materialId == MaterialType.BLUE_FLAME.id) 0.95f else 0.7f) else 0f
                                when {
                                    existingId == MaterialType.EMPTY.id || existingPhaseO == gasOrd -> {
                                        if (existingId != materialId) addedCount++
                                        types[idx] = materialId
                                        temps[idx] = matDefTemp
                                        life[idx] = rng.nextInt(22, 42).toByte()
                                        flameStyle[idx] = fStyle
                                        burning[idx] = false
                                        noCraftMask[idx] = false
                                        fuelRemainder[idx] = 0f
                                        vx[idx] = riseVx + (rng.nextFloat() - 0.5f) * 0.45f
                                        vy[idx] = riseVy + (rng.nextFloat() - 0.5f) * 0.25f
                                        fracX[idx] = 0f
                                        fracY[idx] = 0f
                                    }
                                    existingId == MaterialType.WATER.id -> {
                                        temps[idx] = max(temps[idx] + if (materialId == MaterialType.BLUE_FLAME.id) 85f else 55f, 108f)
                                        vx[idx] += (rng.nextFloat() - 0.5f) * 1.4f
                                        vy[idx] -= downDy * 0.8f
                                    }
                                    existingId == MaterialType.ICE.id -> {
                                        temps[idx] = max(temps[idx] + if (materialId == MaterialType.BLUE_FLAME.id) 65f else 40f, 12f)
                                    }
                                    matHasFlash[existingIdInt] -> {
                                        igniteMaterialCell(x, y, idx, existingId)
                                    }
                                    else -> {
                                        temps[idx] = min(2200f, temps[idx] + heatAdd)
                                    }
                                }
                            }
                            MaterialType.SPARK.id -> {
                                if (existingId == MaterialType.EMPTY.id || existingPhaseO == gasOrd) {
                                    if (existingId != MaterialType.SPARK.id) addedCount++
                                    spawnSparkCell(
                                        idx = idx,
                                        initVx = (rng.nextFloat() - 0.5f) * 3.4f - downDx * 1.4f,
                                        initVy = -downDy * (1.2f + rng.nextFloat() * 2.2f) + (rng.nextFloat() - 0.5f) * 0.8f,
                                        style = rng.nextInt(0, 7).toByte(),
                                        tempC = 1550f
                                    )
                                } else if (matHasFlash[existingIdInt]) {
                                    igniteMaterialCell(x, y, idx, existingId)
                                } else {
                                    temps[idx] = min(1800f, temps[idx] + 140f)
                                }
                            }
                            else -> {
                                if (existingId != materialId && existingPhaseO != solidOrd) {
                                    addedCount++
                                    types[idx] = materialId
                                    temps[idx] = matDefTemp
                                    val initLife: Byte = when {
                                        materialId == MaterialType.LAVA.id -> MaterialType.BASALT.id
                                        materialId == MaterialType.MOLTEN_METAL.id -> MaterialType.STEEL.id
                                        needsFuel -> 100
                                        else -> rng.nextInt(0, 16).toByte()
                                    }
                                    life[idx] = initLife
                                    fuelRemainder[idx] = if (needsFuel) 100f else 0f
                                    burning[idx] = false
                                    noCraftMask[idx] = false
                                    flameStyle[idx] = if (materialId == MaterialType.LAVA.id || materialId == MaterialType.MOLTEN_METAL.id) {
                                        initLife
                                    } else {
                                        matFlameStyle[matIdInt]
                                    }
                                    vx[idx] = if (matPhaseO == powOrd) (rng.nextFloat() - 0.5f) * 0.25f + downDx * 0.45f else downDx * 0.55f
                                    vy[idx] = if (matPhaseO == liqOrd || matPhaseO == powOrd) downDy * 0.65f else 0f
                                    fracX[idx] = 0f
                                    fracY[idx] = 0f
                                    if (matPhaseO == liqOrd) rowHasLiquid[y] = true
                                }
                            }
                        }
                    }
                }
            }
        }
        return addedCount
    }

    private fun igniteMaterialCell(x: Int, y: Int, idx: Int, existingId: Byte) {
        val eInt = existingId.toInt() and 0x7F
        if (!matHasFlash[eInt]) return
        val flash = matFlashPt[eInt]
        val autoIgn = matAutoIgn[eInt]
        val existingPhaseO = matPhaseOrd[eInt]
        val isOx = matIsOxidizer[eInt]

        var hasSurface = false
        for (dir in 0..3) {
            val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
            val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
            if (nx in 0 until width && ny in 0 until height) {
                val nIdx = ny * width + nx
                val nId = types[nIdx]
                if (nId == MaterialType.EMPTY.id || nId == MaterialType.STEAM.id || nId == MaterialType.CRYO_MIST.id) {
                    hasSurface = true
                }
                if (matHasFlash[nId.toInt() and 0x7F]) {
                    temps[nIdx] = max(temps[nIdx] + 35f, flash + 15f)
                }
            }
        }

        if (existingPhaseO == PhaseState.LIQUID.ordinal && !isOx) {
            // Gently warm liquid oil so submerged pockets buoyantly rise instead of flashing or vaporizing instantly
            temps[idx] = max(temps[idx] + 150f, autoIgn + 55f)
            if (hasSurface) {
                burning[idx] = true
                if (fuelRemainder[idx] <= 0f) fuelRemainder[idx] = 100f
            }
        } else {
            // Powders & flammable solids only ignite directly at oxygen/surface boundary or if self-oxidizing
            val targetHeat = max(autoIgn + 45f, flash + 65f)
            temps[idx] = max(temps[idx] + 120f, targetHeat)
            if (hasSurface || isOx) {
                burning[idx] = true
                if (fuelRemainder[idx] <= 0f) fuelRemainder[idx] = 100f
            }
        }
    }

    fun paintLine(
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radius: Int,
        material: MaterialType,
        erase: Boolean = false
    ): Int = paintLine(x0, y0, x1, y1, radius.toFloat(), material.id, erase)

    fun paintLine(
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radiusCells: Float,
        material: MaterialType,
        erase: Boolean = false
    ): Int = paintLine(x0, y0, x1, y1, radiusCells, material.id, erase)

    fun paintLine(
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radiusCells: Float,
        materialId: Byte,
        erase: Boolean = false
    ): Int {
        var totalAdded = 0
        val steps = max(abs(x1 - x0), abs(y1 - y0)).coerceAtLeast(1)
        val strokeVx = ((x1 - x0).toFloat() / steps).coerceIn(-0.65f, 0.65f)
        val strokeVy = ((y1 - y0).toFloat() / steps).coerceIn(-0.45f, 0.85f)
        val matPhase = MaterialCatalog.phase(materialId)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = (x0 + (x1 - x0) * t).roundToInt()
            val y = (y0 + (y1 - y0) * t).roundToInt()
            totalAdded += paintDisc(x, y, radiusCells, materialId, erase)
            if (!erase && (matPhase == PhaseState.LIQUID || matPhase == PhaseState.POWDER) && x in 0 until width && y in 0 until height) {
                val idx = y * width + x
                vx[idx] = (vx[idx] + strokeVx * 0.16f).coerceIn(-0.6f, 0.6f)
                vy[idx] = max(vy[idx], 0.55f + strokeVy * 0.12f).coerceIn(0.45f, 1.1f)
            }
        }
        return totalAdded
    }

    fun paintTapDisc(
        centerX: Int,
        centerY: Int,
        radiusCells: Float,
        dispenseMaterial: MaterialType
    ): Int = paintTapDisc(centerX, centerY, radiusCells, dispenseMaterial.id)

    fun paintTapDisc(
        centerX: Int,
        centerY: Int,
        radiusCells: Float,
        dispenseMaterialId: Byte
    ): Int {
        val phase = MaterialCatalog.phase(dispenseMaterialId)
        if (phase != PhaseState.LIQUID && phase != PhaseState.POWDER) {
            return 0
        }
        var addedCount = 0
        val clampedR = radiusCells.coerceAtLeast(0f)
        val maxR = kotlin.math.ceil(clampedR.toDouble()).toInt()
        val rSq = clampedR * clampedR
        val defTemp = MaterialCatalog.defaultTempC(dispenseMaterialId)
        for (dy in -maxR..maxR) {
            val y = centerY + dy
            if (y !in 0 until height) continue
            for (dx in -maxR..maxR) {
                val x = centerX + dx
                if (x !in 0 until width) continue
                if ((dx * dx + dy * dy).toFloat() <= rSq) {
                    val idx = y * width + x
                    val existingId = types[idx]
                    val existingPhase = MaterialCatalog.phase(existingId)
                    val canPlace = existingId == MaterialType.TAP.id || existingPhase != PhaseState.SOLID
                    val changed = existingId != MaterialType.TAP.id || life[idx] != dispenseMaterialId
                    if (canPlace && changed) {
                        addedCount++
                        tapLikelyPresent = true
                        markRowNeighborhoodDirty(y)
                        types[idx] = MaterialType.TAP.id
                        life[idx] = dispenseMaterialId
                        temps[idx] = defTemp
                        burning[idx] = false
                        fuelRemainder[idx] = 0f
                        noCraftMask[idx] = false
                        flameStyle[idx] = 0
                        vx[idx] = 0f
                        vy[idx] = 0f
                        fracX[idx] = 0f
                        fracY[idx] = 0f
                    }
                }
            }
        }
        return addedCount
    }

    fun paintTapLine(
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radiusCells: Float,
        dispenseMaterial: MaterialType
    ): Int = paintTapLine(x0, y0, x1, y1, radiusCells, dispenseMaterial.id)

    fun paintTapLine(
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radiusCells: Float,
        dispenseMaterialId: Byte
    ): Int {
        val phase = MaterialCatalog.phase(dispenseMaterialId)
        if (phase != PhaseState.LIQUID && phase != PhaseState.POWDER) {
            return 0
        }
        var totalAdded = 0
        val steps = max(abs(x1 - x0), abs(y1 - y0)).coerceAtLeast(1)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = (x0 + (x1 - x0) * t).roundToInt()
            val y = (y0 + (y1 - y0) * t).roundToInt()
            totalAdded += paintTapDisc(x, y, radiusCells, dispenseMaterialId)
        }
        return totalAdded
    }

    /**
     * Spawns a single drop/grain cell at (x, y) for Auto-Pour or Auto Powder Mix, only into EMPTY or GAS.
     */
    fun spawnDropCell(
        x: Int,
        y: Int,
        material: MaterialType,
        initVx: Float = 0f,
        initVy: Float = 0.7f,
        preventAutoCraft: Boolean = false
    ): Boolean = spawnDropCell(x, y, material.id, initVx, initVy, preventAutoCraft)

    fun spawnDropCell(
        x: Int,
        y: Int,
        materialId: Byte,
        initVx: Float = 0f,
        initVy: Float = 0.7f,
        preventAutoCraft: Boolean = false
    ): Boolean {
        if (x !in 0 until width || y !in 0 until height) return false
        val idx = y * width + x
        val existingId = types[idx]
        if (existingId != MaterialType.EMPTY.id && MaterialCatalog.phase(existingId) != PhaseState.GAS) return false
        types[idx] = materialId
        temps[idx] = MaterialCatalog.defaultTempC(materialId)
        val initLife: Byte = when (materialId) {
            MaterialType.LAVA.id -> MaterialType.BASALT.id
            MaterialType.MOLTEN_METAL.id -> MaterialType.STEEL.id
            else -> 100
        }
        life[idx] = initLife
        fuelRemainder[idx] = if (materialId == MaterialType.LAVA.id || materialId == MaterialType.MOLTEN_METAL.id) 0f else 100f
        burning[idx] = false
        noCraftMask[idx] = preventAutoCraft
        flameStyle[idx] = if (materialId == MaterialType.LAVA.id || materialId == MaterialType.MOLTEN_METAL.id) {
            initLife
        } else {
            MaterialCatalog.flameColorStyle(materialId)
        }
        vx[idx] = initVx
        vy[idx] = initVy
        fracX[idx] = 0f
        fracY[idx] = 0f
        markRowNeighborhoodDirty(y)
        if (matPhaseOrd[materialId.toInt() and 0x7F] == PhaseState.LIQUID.ordinal) rowHasLiquid[y] = true
        return true
    }

    fun isNoCraftMasked(x: Int, y: Int): Boolean {
        if (x !in 0 until width || y !in 0 until height) return false
        return noCraftMask[y * width + x]
    }

    /**
     * Builds a non-clumping layered/pocketed grain schedule where small pockets of minor
     * reactive powders are nestled inside blankets of the dominant carrier powder.
     */
    fun buildPocketedDropSequence(
        entries: List<Pair<MaterialType, Int>>
    ): List<MaterialType> {
        val valid = entries.filter { it.first.phase == PhaseState.POWDER && it.second > 0 }
        if (valid.isEmpty()) return emptyList()
        if (valid.size == 1) {
            return List(valid[0].second) { valid[0].first }
        }

        val carrierIndex = valid.indices.maxWithOrNull(
            compareBy<Int>(
                { valid[it].second },
                {
                    val m = valid[it].first
                    if (m == MaterialType.CHARCOAL_DUST || m == MaterialType.SMOKE_FLARE ||
                        m == MaterialType.WOOD_DUST || m == MaterialType.COAL_DUST ||
                        m == MaterialType.SAND || m == MaterialType.SOIL
                    ) 1 else 0
                }
            )
        ) ?: 0
        val carrierMat = valid[carrierIndex].first
        val totalCarrier = valid[carrierIndex].second
        val minorEntries = valid.filterIndexed { idx, _ -> idx != carrierIndex }
        val totalMinor = minorEntries.sumOf { it.second }.coerceAtLeast(1)

        // Break minor powders into small 2..5 grain pockets distributed round-robin across minor types
        val minorPockets = mutableListOf<List<MaterialType>>()
        val remainingMinor = minorEntries.map { it.second }.toIntArray()
        val targetPocketSize = (totalMinor / 6).coerceIn(2, 5)
        var minorLeft = totalMinor
        var cursor = 0
        while (minorLeft > 0) {
            if (remainingMinor[cursor] > 0) {
                val take = min(remainingMinor[cursor], targetPocketSize)
                minorPockets += List(take) { minorEntries[cursor].first }
                remainingMinor[cursor] -= take
                minorLeft -= take
            }
            cursor = (cursor + 1) % minorEntries.size
        }

        val numPockets = minorPockets.size.coerceAtLeast(1)
        val result = ArrayList<MaterialType>(totalCarrier + totalMinor)
        val baseCushion = ((totalCarrier * 0.18f).roundToInt()).coerceAtMost(totalCarrier)
        val topCap = ((totalCarrier * 0.12f).roundToInt()).coerceAtMost(totalCarrier - baseCushion)
        val midCarrier = (totalCarrier - baseCushion - topCap).coerceAtLeast(0)

        repeat(baseCushion) { result.add(carrierMat) }

        var midLeft = midCarrier
        for (pIdx in minorPockets.indices) {
            val layersLeft = numPockets - pIdx
            val blanket = if (layersLeft > 0) midLeft / layersLeft else 0
            val halfBlanket = blanket / 2
            repeat(halfBlanket) {
                if (midLeft > 0) {
                    result.add(carrierMat)
                    midLeft--
                }
            }
            result.addAll(minorPockets[pIdx])
            val otherHalf = (blanket - halfBlanket).coerceAtMost(midLeft)
            repeat(otherHalf) {
                if (midLeft > 0) {
                    result.add(carrierMat)
                    midLeft--
                }
            }
        }
        repeat(midLeft + topCap) { result.add(carrierMat) }
        return result
    }

    private fun spawnSparkCell(
        idx: Int,
        initVx: Float,
        initVy: Float,
        style: Byte,
        tempC: Float
    ) {
        types[idx] = MaterialType.SPARK.id
        temps[idx] = tempC
        life[idx] = rng.nextInt(16, 30).toByte()
        flameStyle[idx] = style
        burning[idx] = false
        noCraftMask[idx] = false
        fuelRemainder[idx] = 0f
        vx[idx] = initVx.coerceIn(-3.6f, 3.6f)
        vy[idx] = initVy.coerceIn(-3.6f, 3.6f)
        fracX[idx] = 0f
        fracY[idx] = 0f
        stampedTick[idx] = tickCounter
    }

    private fun resolveMoltenMetalParentId(idx: Int): Byte {
        val candidate = if (life[idx].toInt() > 0) life[idx] else flameStyle[idx]
        return when (candidate) {
            MaterialType.STEEL.id,
            MaterialType.COPPER_WALL.id,
            MaterialType.LEAD.id,
            MaterialType.URANIUM.id,
            MaterialType.PLUTONIUM.id,
            MaterialType.RADIUM.id,
            MaterialType.ALUMINUM_DUST.id,
            MaterialType.MAGNESIUM_GRAIN.id,
            MaterialType.SODIUM.id,
            MaterialType.LITHIUM.id,
            MaterialType.TIN.id,
            MaterialType.SOLID_ALUMINUM.id,
            MaterialType.SOLID_SODIUM.id,
            MaterialType.SOLID_POTASSIUM.id,
            MaterialType.SOLID_TITANIUM.id,
            MaterialType.SOLID_GOLD.id,
            MaterialType.IRON_FILINGS.id,
            MaterialType.TITANIUM_POWDER.id -> candidate
            else -> MaterialType.STEEL.id
        }
    }

    private fun resolveLavaParentId(idx: Int): Byte {
        val candidate = if (life[idx].toInt() > 0) life[idx] else flameStyle[idx]
        return when (candidate) {
            MaterialType.BRICK.id,
            MaterialType.CONCRETE.id,
            MaterialType.OBSIDIAN.id,
            MaterialType.GLASS.id,
            MaterialType.CERAMIC.id,
            MaterialType.BASALT.id -> candidate
            else -> MaterialType.BASALT.id
        }
    }

    private fun moltenMetalFreezePointC(parentId: Byte): Float = when (parentId) {
        MaterialType.SOLID_POTASSIUM.id -> 58f
        MaterialType.SODIUM.id, MaterialType.SOLID_SODIUM.id -> 92f
        MaterialType.LITHIUM.id -> 172f
        MaterialType.TIN.id -> 228f
        MaterialType.LEAD.id -> 320f
        MaterialType.PLUTONIUM.id -> 628f
        MaterialType.MAGNESIUM_GRAIN.id -> 638f
        MaterialType.ALUMINUM_DUST.id, MaterialType.SOLID_ALUMINUM.id -> 648f
        MaterialType.RADIUM.id -> 688f
        MaterialType.SOLID_GOLD.id -> 1045f
        MaterialType.COPPER_WALL.id -> 1065f
        MaterialType.URANIUM.id -> 1115f
        MaterialType.SOLID_TITANIUM.id, MaterialType.TITANIUM_POWDER.id -> 1650f
        else -> 1345f
    }

    private fun lavaFreezeTargetId(parentId: Byte): Byte = when (parentId) {
        MaterialType.BRICK.id,
        MaterialType.CONCRETE.id,
        MaterialType.OBSIDIAN.id,
        MaterialType.GLASS.id,
        MaterialType.CERAMIC.id -> parentId
        else -> MaterialType.BASALT.id
    }

    private fun lavaFreezeTempC(parentId: Byte): Float = when (parentId) {
        MaterialType.BRICK.id -> 900f
        MaterialType.CONCRETE.id, MaterialType.OBSIDIAN.id -> 950f
        MaterialType.GLASS.id -> 1100f
        MaterialType.CERAMIC.id -> 1450f
        else -> 650f
    }

    private fun effectiveCellDensity(idx: Int, matId: Byte): Float {
        if (matId == MaterialType.MOLTEN_METAL.id) {
            val parentId = resolveMoltenMetalParentId(idx)
            return (matDensity[parentId.toInt() and 0x7F] * 0.94f).coerceIn(0.45f, 19.5f)
        }
        return matDensity[matId.toInt() and 0x7F]
    }

    fun sampleAt(x: Int, y: Int): ProbeSample? {
        if (x !in 0 until width || y !in 0 until height) return null
        val idx = y * width + x
        val matId = types[idx]
        val mat = MaterialType.fromId(matId)
        val rawTapId = if (matId == MaterialType.TAP.id) {
            val candidate = life[idx]
            val p = MaterialCatalog.phase(candidate)
            if (p == PhaseState.LIQUID || p == PhaseState.POWDER) candidate else null
        } else null
        val tapTarget = rawTapId?.let { MaterialType.fromId(it) }
        val moltenParentId = when (matId) {
            MaterialType.MOLTEN_METAL.id -> resolveMoltenMetalParentId(idx)
            MaterialType.LAVA.id -> resolveLavaParentId(idx).takeIf { it != MaterialType.BASALT.id }
            else -> null
        }
        val moltenParent = moltenParentId?.let { MaterialType.fromId(it) }
        val absorbedId = if (matId == MaterialType.POLYACRYLIC_GEL.id) {
            val candidate = flameStyle[idx]
            if (candidate.toInt() != 0 && matPhaseOrd[candidate.toInt() and 0x7F] == PhaseState.LIQUID.ordinal) candidate else null
        } else null
        return ProbeSample(
            gridX = x,
            gridY = y,
            material = if (mat == MaterialType.EMPTY && matId != MaterialType.EMPTY.id) MaterialType.CUSTOM_FUEL_1 else mat,
            temperatureC = temps[idx],
            isBurning = burning[idx],
            tapDispenseMaterial = tapTarget,
            materialId = matId,
            tapDispenseMaterialId = rawTapId,
            moltenParentMaterial = moltenParent,
            moltenParentMaterialId = moltenParentId,
            absorbedLiquidId = absorbedId
        )
    }

    fun refreshStats() = recomputeStats()

    fun step(computeStats: Boolean = true) {
        ensureMaterialCache()
        if (ambientTempC != prevAmbientTempC) {
            prevAmbientTempC = ambientTempC
            markAllRowsDirty()
        }
        tickCounter++
        shockwavesThisTick = 0
        if (tickCounter == Int.MAX_VALUE) {
            tickCounter = 1
            stampedTick.fill(0)
        }

        if (tapLikelyPresent || size <= 4096) {
            stepTaps()
        }
        stepThermodynamics()
        stepFluidKinematics()
        if (sawLiquidThisTick) {
            stepWavePropagationAndHeavyMixing()
        }
        stepFxParticles()
        if (computeStats) {
            recomputeStats()
        }
    }

    private fun stepTaps() {
        val tapId = MaterialType.TAP.id
        var firstTap = -1
        for (i in 0 until size) {
            if (types[i] == tapId) {
                firstTap = i
                break
            }
        }
        if (firstTap < 0) {
            tapLikelyPresent = false
            return
        }
        tapLikelyPresent = true

        val w = width
        val h = height
        val dxDown = dominantDownDx()
        val dyDown = dominantDownDy()
        val perpX = if (dyDown != 0) 1 else 0
        val perpY = if (dxDown != 0) 1 else 0
        val liqOrd = PhaseState.LIQUID.ordinal
        val powOrd = PhaseState.POWDER.ordinal
        val gasOrd = PhaseState.GAS.ordinal
        val solidOrd = PhaseState.SOLID.ordinal

        val startY = firstTap / w
        for (y in startY until h) {
            val rowOffset = y * w
            val startX = if (y == startY) firstTap - rowOffset else 0
            for (x in startX until w) {
                val idx = rowOffset + x
                if (types[idx] != tapId) continue
                val dispenseId = life[idx]
                val dispensePhaseO = matPhaseOrd[dispenseId.toInt() and 0x7F]
                if (dispensePhaseO != liqOrd && dispensePhaseO != powOrd) continue

                // Staggered continuous stream (~1 drop every 2 ticks per exposed tap cell)
                if (((x * 3 + y * 5 + tickCounter) and 1) != 0) continue

                val outX = x + dxDown
                val outY = y + dyDown
                if (outX in 0 until w && outY in 0 until h) {
                    val outIdx = outY * w + outX
                    val outId = types[outIdx]
                    if (outId == MaterialType.TAP.id) continue
                    val outPhaseO = matPhaseOrd[outId.toInt() and 0x7F]
                    if (outId == MaterialType.EMPTY.id || outPhaseO == gasOrd) {
                        val jitter = (rng.nextFloat() - 0.5f) * 0.24f
                        val initVx = dxDown * 0.72f + perpX * jitter
                        val initVy = dyDown * 0.72f + perpY * jitter
                        spawnTapCell(outIdx, dispenseId, initVx, initVy)
                        continue
                    }
                    // If resting directly against a solid non-tap barrier along gravity, allow perpendicular side-spout emission
                    if (outPhaseO == solidOrd) {
                        val sx1 = x - perpX
                        val sy1 = y - perpY
                        val sx2 = x + perpX
                        val sy2 = y + perpY
                        val s1Ok = sx1 in 0 until w && sy1 in 0 until h && types[sy1 * w + sx1].let { it == MaterialType.EMPTY.id || matPhaseOrd[it.toInt() and 0x7F] == gasOrd }
                        val s2Ok = sx2 in 0 until w && sy2 in 0 until h && types[sy2 * w + sx2].let { it == MaterialType.EMPTY.id || matPhaseOrd[it.toInt() and 0x7F] == gasOrd }
                        if (s1Ok && (!s2Ok || rng.nextBoolean())) {
                            spawnTapCell(sy1 * w + sx1, dispenseId, -perpX * 0.55f + dxDown * 0.25f, -perpY * 0.55f + dyDown * 0.25f)
                        } else if (s2Ok) {
                            spawnTapCell(sy2 * w + sx2, dispenseId, perpX * 0.55f + dxDown * 0.25f, perpY * 0.55f + dyDown * 0.25f)
                        }
                    }
                } else {
                    val sx1 = x - perpX
                    val sy1 = y - perpY
                    val sx2 = x + perpX
                    val sy2 = y + perpY
                    val s1Ok = sx1 in 0 until w && sy1 in 0 until h && types[sy1 * w + sx1].let { it == MaterialType.EMPTY.id || matPhaseOrd[it.toInt() and 0x7F] == gasOrd }
                    val s2Ok = sx2 in 0 until w && sy2 in 0 until h && types[sy2 * w + sx2].let { it == MaterialType.EMPTY.id || matPhaseOrd[it.toInt() and 0x7F] == gasOrd }
                    if (s1Ok && (!s2Ok || rng.nextBoolean())) {
                        spawnTapCell(sy1 * w + sx1, dispenseId, -perpX * 0.55f, -perpY * 0.55f)
                    } else if (s2Ok) {
                        spawnTapCell(sy2 * w + sx2, dispenseId, perpX * 0.55f, perpY * 0.55f)
                    }
                }
            }
        }
    }

    private fun spawnTapCell(outIdx: Int, dispenseId: Byte, initVx: Float, initVy: Float) {
        val dInt = dispenseId.toInt() and 0x7F
        types[outIdx] = dispenseId
        temps[outIdx] = matDefaultTemp[dInt]
        life[outIdx] = 100
        fuelRemainder[outIdx] = 100f
        burning[outIdx] = false
        noCraftMask[outIdx] = false
        flameStyle[outIdx] = matFlameStyle[dInt]
        vx[outIdx] = initVx
        vy[outIdx] = initVy
        fracX[outIdx] = 0f
        fracY[outIdx] = 0f
        markRowNeighborhoodDirty(outIdx / width)
        if (matPhaseOrd[dInt] == PhaseState.LIQUID.ordinal) rowHasLiquid[outIdx / width] = true
    }

    private fun clearCell(idx: Int) {
        types[idx] = MaterialType.EMPTY.id
        temps[idx] = ambientTempC
        life[idx] = 0
        vx[idx] = 0f
        vy[idx] = 0f
        fracX[idx] = 0f
        fracY[idx] = 0f
        burning[idx] = false
        flameStyle[idx] = 0
        fuelRemainder[idx] = 0f
        noCraftMask[idx] = false
    }

    private fun stepThermodynamics() {
        val w = width
        val h = height
        val amb = ambientTempC
        val doCraftPass = autoCraftEnabled && ((tickCounter and 1) == 0)
        val emptyId = MaterialType.EMPTY.id
        val solidOrd = PhaseState.SOLID.ordinal
        val powOrd = PhaseState.POWDER.ordinal
        val liqOrd = PhaseState.LIQUID.ordinal

        val gx = gravityX
        val gy = gravityY
        val gMag = sqrt(gx * gx + gy * gy)
        val hasGrav = gMag >= 0.08f
        val gNx = if (hasGrav) gx / gMag else 0f
        val gNy = if (hasGrav) gy / gMag else 1f
        val downDx = dominantDownDx()
        val downDy = dominantDownDy()
        val upDx = -downDx
        val upDy = -downDy
        val perpX = if (upDy != 0) 1 else 0
        val perpY = if (upDx != 0) 1 else 0

        val skipCleanRows = size > 4096
        var anyThermoRow = false
        val tapId = MaterialType.TAP.id
        rowHasMover.fill(false)
        for (y in 0 until h) {
            if (skipCleanRows && !rowHasThermo[y]) continue
            val rowOffset = y * w
            val inCoolZone = when {
                !hasGrav -> (y < h / 4 || y > 3 * h / 4 || xEdgeCool(0, w))
                abs(upDy) >= abs(upDx) -> if (upDy < 0) y < h / 3 else y > (2 * h) / 3
                else -> false
            }
            var rowAnyNonEmpty = false
            var rowAnyNonAmbTemp = false
            for (x in 0 until w) {
                val idx = rowOffset + x
                val matId = types[idx]
                var temp = temps[idx]

                if (matId == emptyId) {
                    val diff = amb - temp
                    if (abs(diff) > 0.01f) {
                        temps[idx] = temp + diff * 0.06f
                        rowAnyNonAmbTemp = true
                    } else if (temp != amb) {
                        temps[idx] = amb
                    }
                    continue
                }

                rowAnyNonEmpty = true
                if (matId == tapId) tapLikelyPresent = true
                val matIdInt = matId.toInt() and 0x7F
                val matPhaseO = matPhaseOrd[matIdInt]
                if (matPhaseO != solidOrd) {
                    rowHasMover[y] = true
                    if (burning[idx] || matIsThermalSpecial[matIdInt] || matPhaseO == liqOrd || matPhaseO == PhaseState.GAS.ordinal) {
                        if (y > 0) rowHasMover[y - 1] = true
                        if (y + 1 < h) rowHasMover[y + 1] = true
                    }
                } else if (matIsThermalSpecial[matIdInt] || burning[idx] || temp >= 45f) {
                    if (y > 0) rowHasMover[y - 1] = true
                    rowHasMover[y] = true
                    if (y + 1 < h) rowHasMover[y + 1] = true
                }
                // Lossless calm-interior skip: uniform non-special cells & calm non-special boundaries safely away from phase/ignition thresholds cannot react
                if (!burning[idx] && x in 1 until w - 1 && y in 1 until h - 1 &&
                    !matIsThermalSpecial[matIdInt] &&
                    (!doCraftPass || matPhaseO != powOrd || !matIsCraftPowder[matIdInt]) &&
                    temp >= matCalmMinTemp[matIdInt] && temp <= matCalmMaxTemp[matIdInt]
                ) {
                    val lt = idx - 1
                    val rt = idx + 1
                    val up = idx - w
                    val dn = idx + w
                    val ltInt = types[lt].toInt() and 0x7F
                    val rtInt = types[rt].toInt() and 0x7F
                    val upInt = types[up].toInt() and 0x7F
                    val dnInt = types[dn].toInt() and 0x7F
                    if (!matIsThermalSpecial[ltInt] && !matIsThermalSpecial[rtInt] &&
                        !matIsThermalSpecial[upInt] && !matIsThermalSpecial[dnInt] &&
                        !matIsOxidizer[ltInt] && !matIsOxidizer[rtInt] &&
                        !matIsOxidizer[upInt] && !matIsOxidizer[dnInt] &&
                        !burning[lt] && !burning[rt] && !burning[up] && !burning[dn] &&
                        abs(temps[lt] - temp) < 0.25f && abs(temps[rt] - temp) < 0.25f &&
                        abs(temps[up] - temp) < 0.25f && abs(temps[dn] - temp) < 0.25f
                    ) {
                        val diff = amb - temp
                        if (abs(diff) > 0.01f) {
                            temps[idx] = (temp + diff * 0.002f).coerceIn(-273f, 3200f)
                        }
                        continue
                    }
                }
                val effectiveInCoolZone = when {
                    !hasGrav -> true
                    abs(upDy) >= abs(upDx) -> inCoolZone
                    else -> if (upDx < 0) x < w / 3 else x > (2 * w) / 3
                }

                when (matId) {
                    MaterialType.TORCH.id -> {
                        temp = 1800f
                        temps[idx] = 1800f
                        val ux = x + upDx
                        val uy = y + upDy
                        if (ux in 0 until w && uy in 0 until h) {
                            val up = uy * w + ux
                            if (types[up] == emptyId && rng.nextFloat() < 0.25f) {
                                types[up] = MaterialType.FIRE.id
                                temps[up] = 900f
                                life[up] = rng.nextInt(16, 30).toByte()
                                flameStyle[up] = 0
                            }
                        }
                    }
                    MaterialType.LAVA.id -> {
                        if (temp > 750f && rng.nextFloat() < 0.008f) {
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h) {
                                val up = uy * w + ux
                                if (types[up] == emptyId) {
                                    types[up] = MaterialType.FIRE.id
                                    temps[up] = 650f
                                    life[up] = rng.nextInt(10, 18).toByte()
                                    flameStyle[up] = 4
                                }
                            }
                        }
                    }
                    MaterialType.HYDROX.id -> temp += (-190f - temp) * 0.02f
                    MaterialType.LOX.id -> temp += (-183f - temp) * 0.015f
                    MaterialType.LIQUID_NITROGEN.id -> temp += (-196f - temp) * 0.025f
                    MaterialType.LIQUID_METHANE.id -> temp += (-162f - temp) * 0.015f
                    MaterialType.SUPERFLUID_HE.id -> temp += (-269f - temp) * 0.04f
                }

                var hasOpenFlame = false
                var hasBurningNeighbor = false
                var hasAdjacentSpark = false
                var hasAdjacentOxidizer = false
                var hasAdjacentCatalyst = false
                var hasAdjacentWater = false
                var hasAdjacentAlkaliTrigger = false
                var hasAdjacentCopper = false
                var hasAdjacentLead = false
                var hasCoolSurface = false
                var radioNeighbors = 0
                var hasAirOrGasContact = false

                val cond = matCond[matIdInt]
                val invCp = matInvCp[matIdInt]

                for (dir in 0..3) {
                    val nx = when (dir) {
                        0 -> x - 1
                        1 -> x + 1
                        else -> x
                    }
                    val ny = when (dir) {
                        2 -> y - 1
                        3 -> y + 1
                        else -> y
                    }
                    if (nx !in 0 until w || ny !in 0 until h) continue
                    val nIdx = ny * w + nx
                    val nId = types[nIdx]
                    val nIdInt = nId.toInt() and 0x7F
                    val nTemp = temps[nIdx]

                    val dT = nTemp - temp
                    if (abs(dT) > 0.05f && dT.isFinite()) {
                        var pairCond = min(cond, matCond[nIdInt]) * 0.25f
                        if (matId == MaterialType.LAVA.id || nId == MaterialType.LAVA.id) {
                            val otherId = if (matId == MaterialType.LAVA.id) nId else matId
                            val isCoolant = otherId == MaterialType.WATER.id ||
                                otherId == MaterialType.HEAVY_BRINE.id ||
                                otherId == MaterialType.ICE.id ||
                                otherId == MaterialType.SNOW.id ||
                                otherId == MaterialType.LIQUID_NITROGEN.id ||
                                otherId == MaterialType.SUPERFLUID_HE.id ||
                                otherId == MaterialType.DRY_ICE.id ||
                                otherId == MaterialType.LOX.id ||
                                otherId == MaterialType.HYDROX.id ||
                                otherId == MaterialType.LIQUID_METHANE.id ||
                                otherId == MaterialType.SILICONE_OIL.id
                            if (!isCoolant) {
                                pairCond *= 0.014f
                            }
                        }
                        val kA = (pairCond * invCp).coerceAtMost(0.18f)
                        val kB = (pairCond * matInvCp[nIdInt]).coerceAtMost(0.18f)
                        temp += dT * kA
                        temps[nIdx] = (nTemp - dT * kB).coerceIn(-273f, 3200f)
                    }

                    if (nId == emptyId || nId == MaterialType.STEAM.id || nId == MaterialType.CRYO_MIST.id ||
                        nId == MaterialType.SMOKE.id || nId == MaterialType.ROCKET_PLUME.id ||
                        nId == MaterialType.FIRE.id || nId == MaterialType.BLUE_FLAME.id || nId == MaterialType.CHEMICAL_FLAME.id ||
                        nId == MaterialType.SPARK.id || nId == MaterialType.RAD_PARTICLE.id
                    ) {
                        val gravDot = (nx - x) * gNx + (ny - y) * gNy
                        if (!hasGrav || gravDot <= 0.25f || nId == MaterialType.FIRE.id || nId == MaterialType.BLUE_FLAME.id || nId == MaterialType.CHEMICAL_FLAME.id || nId == MaterialType.SPARK.id) {
                            hasAirOrGasContact = true
                        }
                    }
                    if (nId == MaterialType.FIRE.id || nId == MaterialType.BLUE_FLAME.id || nId == MaterialType.CHEMICAL_FLAME.id ||
                        nId == MaterialType.ROCKET_PLUME.id || nId == MaterialType.TORCH.id || nId == MaterialType.LAVA.id ||
                        nId == MaterialType.MOLTEN_METAL.id
                    ) {
                        hasOpenFlame = true
                    }
                    if (burning[nIdx]) {
                        hasBurningNeighbor = true
                    }
                    if (nId == MaterialType.SPARK.id) {
                        hasAdjacentSpark = true
                        hasOpenFlame = true
                    }
                    if (nId != matId && matIsOxidizer[nIdInt]) hasAdjacentOxidizer = true
                    if (nId == MaterialType.STEEL.id || nId == MaterialType.LAVA.id || nId == MaterialType.TORCH.id ||
                        (nId == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(nIdx) == MaterialType.STEEL.id)
                    ) hasAdjacentCatalyst = true
                    if (nId == MaterialType.WATER.id || nId == MaterialType.HEAVY_BRINE.id || nId == MaterialType.ICE.id || nId == MaterialType.SNOW.id || nId == MaterialType.LIQUID_NITROGEN.id || nId == MaterialType.SUPERFLUID_HE.id || nId == MaterialType.DRY_ICE.id) {
                        hasAdjacentWater = true
                        hasCoolSurface = true
                    } else if (matPhaseOrd[nIdInt] == solidOrd && nTemp < amb + 25f) {
                        hasCoolSurface = true
                    }
                    val isWaterVaporTrigger = nId == MaterialType.STEAM.id &&
                        (BlockConfigRegistry.alkaliVaporSensitivityEnabled || flameStyle[nIdx].toInt() != 9)
                    if (nId == MaterialType.WATER.id || nId == MaterialType.HEAVY_BRINE.id || nId == MaterialType.ICE.id ||
                        isWaterVaporTrigger ||
                        nId == MaterialType.NITRIC_ACID.id || nId == MaterialType.SULFURIC_ACID.id || nId == MaterialType.HYDROCHLORIC_ACID.id ||
                        nId == MaterialType.CITRIC_ACID.id || nId == MaterialType.PEROXIDE.id
                    ) {
                        hasAdjacentAlkaliTrigger = true
                    }
                    if (nId == MaterialType.COPPER_SALT.id || nId == MaterialType.COPPER_WALL.id ||
                        (nId == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(nIdx) == MaterialType.COPPER_WALL.id)
                    ) {
                        hasAdjacentCopper = true
                    }
                    if (nId == MaterialType.LEAD.id ||
                        (nId == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(nIdx) == MaterialType.LEAD.id)
                    ) {
                        hasAdjacentLead = true
                    }
                    if (nId == MaterialType.URANIUM.id || nId == MaterialType.PLUTONIUM.id || nId == MaterialType.RADIUM.id ||
                        (nId == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(nIdx).let {
                            it == MaterialType.URANIUM.id || it == MaterialType.PLUTONIUM.id || it == MaterialType.RADIUM.id
                        })
                    ) {
                        radioNeighbors++
                    }

                    // Hypergolic ignition
                    if (matId == MaterialType.HYDRAZINE.id && (nId == MaterialType.LOX.id || nId == MaterialType.NITRIC_ACID.id || nId == MaterialType.SULFURIC_ACID.id || nId == MaterialType.PEROXIDE.id)) {
                        igniteToPlume(idx, 2300f)
                        igniteToPlume(nIdx, 2300f)
                        break
                    }

                    // Corrosive liquid reactions & acid-specific fizzing (HCl, H2SO4, HNO3, Citric)
                    if (matId == MaterialType.NITRIC_ACID.id || matId == MaterialType.SULFURIC_ACID.id ||
                        matId == MaterialType.HYDROCHLORIC_ACID.id || matId == MaterialType.CITRIC_ACID.id
                    ) {
                        temp = stepAcidNeighborReaction(
                            acidX = x, acidY = y, acidIdx = idx, acidId = matId, acidTemp = temp,
                            nx = nx, ny = ny, nIdx = nIdx, nId = nId,
                            upDx = upDx, upDy = upDy
                        )
                    }

                    // Thermite / Magnesium extreme heat melts metals and walls into their exact molten state
                    if ((matId == MaterialType.THERMITE.id || matId == MaterialType.MAGNESIUM_GRAIN.id) && burning[idx] &&
                        (nId == MaterialType.STEEL.id || nId == MaterialType.COPPER_WALL.id || nId == MaterialType.LEAD.id ||
                            nId == MaterialType.SOLID_ALUMINUM.id || nId == MaterialType.SOLID_GOLD.id ||
                            nId == MaterialType.SOLID_TITANIUM.id || nId == MaterialType.BASALT.id ||
                            nId == MaterialType.BRICK.id || nId == MaterialType.CONCRETE.id) &&
                        temps[nIdx] >= (if (nId == MaterialType.SOLID_ALUMINUM.id) 660f else if (nId == MaterialType.SOLID_GOLD.id) 1064f else 1220f) && rng.nextFloat() < 0.08f
                    ) {
                        val isMetal = nId == MaterialType.STEEL.id || nId == MaterialType.COPPER_WALL.id ||
                            nId == MaterialType.LEAD.id || nId == MaterialType.SOLID_ALUMINUM.id ||
                            nId == MaterialType.SOLID_GOLD.id || nId == MaterialType.SOLID_TITANIUM.id
                        types[nIdx] = if (isMetal) MaterialType.MOLTEN_METAL.id else MaterialType.LAVA.id
                        life[nIdx] = nId
                        flameStyle[nIdx] = nId
                        burning[nIdx] = false
                        fuelRemainder[nIdx] = 0f
                        temps[nIdx] = max(temps[nIdx], if (nId == MaterialType.SOLID_ALUMINUM.id) 720f else if (nId == MaterialType.SOLID_GOLD.id) 1140f else 1400f)
                        vx[nIdx] = 0f
                        vy[nIdx] = downDy * 0.2f
                    }
                }

                val hasAdjacentFlame = hasOpenFlame || hasBurningNeighbor

                // Ambient thermal relaxation (Lava retains core heat >=10s at ambient; gases cool briskly)
                when (matId) {
                    MaterialType.STEAM.id -> {
                        val topCoolBoost = if (effectiveInCoolZone || hasCoolSurface) 1.9f else 0.75f
                        temp += (amb - temp) * 0.030f - topCoolBoost
                    }
                    MaterialType.SMOKE.id -> {
                        temp += (amb - temp) * 0.045f
                    }
                    MaterialType.LAVA.id -> {
                        temp += (amb - temp) * 0.00030f
                    }
                    MaterialType.TORCH.id, MaterialType.RAD_PARTICLE.id -> Unit
                    else -> {
                        temp += (amb - temp) * 0.002f
                    }
                }

                if (!temp.isFinite()) temp = amb
                temp = temp.coerceIn(-273f, 3200f)
                temps[idx] = temp

                // Sandbox Powder Crafting Combinations (when base powders tumble & settle together)
                if (doCraftPass && matPhaseO == powOrd && !burning[idx] && !noCraftMask[idx] && !hasAdjacentWater && matIsCraftPowder[matIdInt]) {
                    if (life[idx] > 86) {
                        life[idx] = (life[idx].toInt() - 1).toByte()
                    } else if (((x + y + (tickCounter ushr 1)) and 3) == 0) {
                        if (tryCraftPowderAt(x, y, idx, matId)) {
                            continue
                        }
                    }
                }

                when (matId) {
                    MaterialType.FIRE.id, MaterialType.BLUE_FLAME.id, MaterialType.CHEMICAL_FLAME.id -> {
                        val rem = life[idx].toInt() - 1
                        if (hasAdjacentCopper && matId == MaterialType.FIRE.id) {
                            flameStyle[idx] = 8
                        }
                        if (rem <= 0 || hasAdjacentWater) {
                            if (hasAdjacentWater) {
                                for (dir in 0..3) {
                                    val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                                    val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                                    if (nx in 0 until w && ny in 0 until h) {
                                        val nIdx = ny * w + nx
                                        if (types[nIdx] == MaterialType.WATER.id) {
                                            temps[nIdx] += if (matId == MaterialType.BLUE_FLAME.id) 42f else 26f
                                        }
                                    }
                                }
                                if (rng.nextFloat() < 0.45f) {
                                    types[idx] = MaterialType.STEAM.id
                                    temps[idx] = 108f
                                    life[idx] = 55
                                } else {
                                    clearCell(idx)
                                }
                            } else {
                                clearCell(idx)
                            }
                        } else {
                            life[idx] = rem.toByte()
                            val floorTemp = when (matId) {
                                MaterialType.BLUE_FLAME.id -> 980f
                                MaterialType.CHEMICAL_FLAME.id -> 760f
                                else -> 520f
                            }
                            temps[idx] = max(temp * 0.985f, floorTemp)
                        }
                    }
                    MaterialType.SPARK.id -> {
                        val rem = life[idx].toInt() - 1
                        if (hasAdjacentCopper) {
                            flameStyle[idx] = 8
                        }
                        if (rem <= 0 || hasAdjacentWater) {
                            clearCell(idx)
                        } else {
                            life[idx] = rem.toByte()
                            temps[idx] = max(temp * 0.97f, 750f)
                        }
                    }
                    MaterialType.RAD_PARTICLE.id -> {
                        val rem = life[idx].toInt() - 1
                        if (rem <= 0 || hasAdjacentLead) {
                            clearCell(idx)
                        } else {
                            life[idx] = rem.toByte()
                            temps[idx] = max(temp * 0.99f, 380f)
                            for (dir in 0..3) {
                                val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                                val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                                if (nx in 0 until w && ny in 0 until h) {
                                    val nIdx = ny * w + nx
                                    val nId = types[nIdx]
                                    if (nId != emptyId && nId != MaterialType.LEAD.id && nId != MaterialType.INDESTRUCTIBLE.id && nId != MaterialType.RAD_PARTICLE.id) {
                                        temps[nIdx] = min(2200f, temps[nIdx] + 22f)
                                    }
                                }
                            }
                        }
                    }
                    MaterialType.ROCKET_PLUME.id -> {
                        val rem = life[idx].toInt() - 1
                        if (rem <= 0) {
                            if (rng.nextFloat() < 0.30f) {
                                types[idx] = MaterialType.STEAM.id
                                temps[idx] = 148f
                                life[idx] = 45
                            } else {
                                clearCell(idx)
                            }
                        } else {
                            life[idx] = rem.toByte()
                        }
                    }
                    MaterialType.STEAM.id -> {
                        if (BlockConfigRegistry.alkaliVaporSensitivityEnabled || flameStyle[idx].toInt() != 9) {
                            if (x > 0) {
                                val li = idx - 1
                                val lt = types[li]
                                if (lt == MaterialType.SOLID_SODIUM.id || lt == MaterialType.SOLID_POTASSIUM.id || lt == MaterialType.SODIUM.id) {
                                    burning[li] = true
                                }
                            }
                            if (x + 1 < w) {
                                val ri = idx + 1
                                val rt = types[ri]
                                if (rt == MaterialType.SOLID_SODIUM.id || rt == MaterialType.SOLID_POTASSIUM.id || rt == MaterialType.SODIUM.id) {
                                    burning[ri] = true
                                }
                            }
                            if (y > 0) {
                                val ui = idx - w
                                val ut = types[ui]
                                if (ut == MaterialType.SOLID_SODIUM.id || ut == MaterialType.SOLID_POTASSIUM.id || ut == MaterialType.SODIUM.id) {
                                    burning[ui] = true
                                }
                            }
                            if (y + 1 < h) {
                                val di = idx + w
                                val dt = types[di]
                                if (dt == MaterialType.SOLID_SODIUM.id || dt == MaterialType.SOLID_POTASSIUM.id || dt == MaterialType.SODIUM.id) {
                                    burning[di] = true
                                }
                            }
                        }
                        if (flameStyle[idx].toInt() == 9) {
                            // Subtle ambient surface vapor mist cools & dissipates without inflating water mass
                            val rem = life[idx].toInt() - 1
                            if (rem <= 0 || temp <= 74f) {
                                clearCell(idx)
                            } else {
                                life[idx] = rem.toByte()
                            }
                        } else if (temp <= 96f || hasAdjacentWater) {
                            types[idx] = MaterialType.WATER.id
                            temps[idx] = min(temp, 85f)
                            life[idx] = 100
                            fuelRemainder[idx] = 100f
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.6f
                        }
                    }
                    MaterialType.MOLTEN_METAL.id -> {
                        val parentId = resolveMoltenMetalParentId(idx)
                        when (parentId) {
                            MaterialType.URANIUM.id -> {
                                val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                                val fissionBoost = if (radioNeighbors >= 2) radioNeighbors * 16f else 0f
                                temp = min(2200f, temp + (1.4f + fissionBoost) * shieldFactor)
                                temps[idx] = temp
                                if (!hasAdjacentLead) {
                                    if ((radioNeighbors >= 2 && rng.nextFloat() < 0.024f) || rng.nextFloat() < 0.0025f) {
                                        emitRadiationSpark(x, y, style = 8, tempC = 1450f)
                                    }
                                    if (rng.nextFloat() < (if (radioNeighbors >= 2) 0.055f else 0.014f)) {
                                        emitRadiationParticle(x, y, style = 8, tempC = 680f)
                                    }
                                }
                            }
                            MaterialType.PLUTONIUM.id -> {
                                val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                                val fissionBoost = if (radioNeighbors >= 1) (radioNeighbors + 1) * 26f else 0f
                                temp = min(2850f, temp + (3.8f + fissionBoost) * shieldFactor)
                                temps[idx] = temp
                                if (!hasAdjacentLead) {
                                    if ((radioNeighbors >= 1 && rng.nextFloat() < 0.036f) || rng.nextFloat() < 0.006f) {
                                        emitRadiationSpark(x, y, style = 3, tempC = 1850f)
                                    }
                                    if (rng.nextFloat() < (if (radioNeighbors >= 1) 0.090f else 0.024f)) {
                                        emitRadiationParticle(x, y, style = 3, tempC = 920f)
                                    }
                                }
                            }
                            MaterialType.RADIUM.id -> {
                                val shieldFactor = if (hasAdjacentLead) 0.25f else 1.0f
                                if (temp < 320f) {
                                    temp = min(320f, temp + 2.6f * shieldFactor)
                                    temps[idx] = temp
                                }
                                if (!hasAdjacentLead) {
                                    if (rng.nextFloat() < 0.006f) {
                                        emitRadiationSpark(x, y, style = 8, tempC = 920f)
                                    }
                                    if (rng.nextFloat() < 0.032f) {
                                        emitRadiationParticle(x, y, style = 8, tempC = 420f)
                                    }
                                }
                            }
                            MaterialType.SODIUM.id, MaterialType.SOLID_SODIUM.id -> {
                                if (hasAdjacentAlkaliTrigger || burning[idx]) {
                                    burning[idx] = false
                                    fuelRemainder[idx] = 0f
                                    triggerShockwave(x, y, idx, radius = 5, force = 3.2f, isFlash = false)
                                    continue
                                }
                            }
                            MaterialType.SOLID_POTASSIUM.id -> {
                                if (hasAdjacentAlkaliTrigger || burning[idx]) {
                                    burning[idx] = false
                                    fuelRemainder[idx] = 0f
                                    triggerShockwave(x, y, idx, radius = 6, force = 3.5f, isFlash = true)
                                    emitRadiationSpark(x, y, style = 2, tempC = 1620f)
                                    continue
                                }
                            }
                            MaterialType.LITHIUM.id -> {
                                if (hasAdjacentAlkaliTrigger) {
                                    types[idx] = MaterialType.FIRE.id
                                    temps[idx] = 1620f
                                    life[idx] = rng.nextInt(16, 28).toByte()
                                    flameStyle[idx] = 2
                                    emitRadiationSpark(x, y, style = 2, tempC = 1580f)
                                    continue
                                }
                            }
                        }

                        val freezeTemp = moltenMetalFreezePointC(parentId)
                        if (temp <= freezeTemp) {
                            val pInt = parentId.toInt() and 0x7F
                            val isFlammableMetal = matBurnRate[pInt] > 0f && matHasFlash[pInt]
                            val isPowder = matPhaseOrd[pInt] == powOrd
                            types[idx] = parentId
                            burning[idx] = false
                            life[idx] = if (isFlammableMetal || isPowder) 100 else 0
                            fuelRemainder[idx] = if (isFlammableMetal || isPowder) 100f else 0f
                            flameStyle[idx] = matFlameStyle[pInt]
                            vx[idx] = if (isPowder) vx[idx] * 0.25f else 0f
                            vy[idx] = if (isPowder) vy[idx] * 0.25f else 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                        }
                    }
                    MaterialType.SMOKE.id, MaterialType.CRYO_MIST.id -> {
                        val rem = life[idx].toInt() - 1
                        if (rem <= 0) clearCell(idx) else life[idx] = rem.toByte()
                    }
                    MaterialType.WATER.id -> {
                        if (temp >= 100f) {
                            types[idx] = MaterialType.STEAM.id
                            temps[idx] = min(temp, 165f)
                            life[idx] = rng.nextInt(60, 100).toByte()
                            flameStyle[idx] = 0
                            burning[idx] = false
                            vx[idx] = upDx * 0.5f
                            vy[idx] = upDy * 0.7f
                        } else if (temp <= 0f) {
                            types[idx] = MaterialType.ICE.id
                            temps[idx] = -2f
                            life[idx] = 0
                            vx[idx] = 0f
                            vy[idx] = 0f
                        } else if (temp >= 15f && hasGrav && ((x * 7 + y * 13 + tickCounter) and 3) == 0 && rng.nextFloat() < 0.008f) {
                            // Subtle surface evaporation mist wisp (emitted only from multi-cell pools, never creates Water mass)
                            val ux = x + upDx
                            val uy = y + upDy
                            val ux2 = x + upDx * 2
                            val uy2 = y + upDy * 2
                            val sx1 = x + perpX
                            val sy1 = y + perpY
                            val sx2 = x - perpX
                            val sy2 = y - perpY
                            val hasPoolPeer = (sx1 in 0 until w && sy1 in 0 until h && types[sy1 * w + sx1] == MaterialType.WATER.id) ||
                                (sx2 in 0 until w && sy2 in 0 until h && types[sy2 * w + sx2] == MaterialType.WATER.id)
                            if (hasPoolPeer && ux in 0 until w && uy in 0 until h && ux2 in 0 until w && uy2 in 0 until h &&
                                types[uy * w + ux] == emptyId && types[uy2 * w + ux2] == emptyId
                            ) {
                                val vIdx = uy2 * w + ux2
                                types[vIdx] = MaterialType.STEAM.id
                                temps[vIdx] = 104f
                                life[vIdx] = rng.nextInt(26, 38).toByte()
                                flameStyle[vIdx] = 9
                                vx[vIdx] = upDx * 0.25f + (rng.nextFloat() - 0.5f) * 0.25f
                                vy[vIdx] = upDy * 0.35f
                            }
                        }
                    }
                    MaterialType.HEAVY_BRINE.id -> {
                        if (temp >= 109f) {
                            types[idx] = MaterialType.STEAM.id
                            temps[idx] = min(temp, 165f)
                            life[idx] = rng.nextInt(60, 100).toByte()
                            flameStyle[idx] = 0
                            burning[idx] = false
                            vx[idx] = upDx * 0.5f
                            vy[idx] = upDy * 0.7f
                        } else if (temp <= -21f) {
                            types[idx] = MaterialType.ICE.id
                            temps[idx] = -23f
                            life[idx] = 0
                            vx[idx] = 0f
                            vy[idx] = 0f
                        }
                    }
                    MaterialType.ICE.id -> {
                        var hasSaltDepressant = false
                        for (dir in 0..3) {
                            val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                            val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                            if (nx in 0 until w && ny in 0 until h) {
                                val nId = types[ny * w + nx]
                                if (nId == MaterialType.SALT.id || nId == MaterialType.HEAVY_BRINE.id) {
                                    hasSaltDepressant = true
                                    break
                                }
                            }
                        }
                        val meltPt = if (hasSaltDepressant) -12f else 2f
                        if (temp >= meltPt) {
                            types[idx] = if (hasSaltDepressant && rng.nextFloat() < 0.25f) MaterialType.HEAVY_BRINE.id else MaterialType.WATER.id
                            temps[idx] = if (hasSaltDepressant) max(-10f, temp) else 4f
                            life[idx] = 100
                        }
                    }
                    MaterialType.DRY_ICE.id -> {
                        val sublimateChance = if (temp > 0f) 0.055f else 0.022f
                        if (temp > -62f && hasAirOrGasContact && rng.nextFloat() < sublimateChance) {
                            types[idx] = MaterialType.CRYO_MIST.id
                            temps[idx] = -78f
                            life[idx] = rng.nextInt(36, 56).toByte()
                            vx[idx] = (rng.nextFloat() - 0.5f) * 0.45f
                            vy[idx] = downDy * 0.35f
                        }
                    }
                    MaterialType.LIQUID_GALLIUM.id -> {
                        if (temp <= 28f) {
                            types[idx] = MaterialType.SOLID_GALLIUM.id
                            temps[idx] = min(temp, 27f)
                            life[idx] = 0
                            vx[idx] = 0f
                            vy[idx] = 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                        }
                    }
                    MaterialType.SOLID_GALLIUM.id -> {
                        if (temp >= 30f) {
                            types[idx] = MaterialType.LIQUID_GALLIUM.id
                            temps[idx] = max(temp, 32f)
                            life[idx] = 100
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.LAVA.id -> {
                        val parentId = resolveLavaParentId(idx)
                        val freezeId = lavaFreezeTargetId(parentId)
                        val freezeTemp = lavaFreezeTempC(parentId)
                        if (temp <= freezeTemp) {
                            types[idx] = freezeId
                            life[idx] = 0
                            flameStyle[idx] = matFlameStyle[freezeId.toInt() and 0x7F]
                            vx[idx] = 0f
                            vy[idx] = 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                        }
                    }
                    MaterialType.BASALT.id -> {
                        if (temp >= 1280f) {
                            types[idx] = MaterialType.LAVA.id
                            life[idx] = MaterialType.BASALT.id
                            flameStyle[idx] = MaterialType.BASALT.id
                        }
                    }
                    MaterialType.STEEL.id -> {
                        if (temp >= 1370f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1390f)
                            life[idx] = MaterialType.STEEL.id
                            flameStyle[idx] = MaterialType.STEEL.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.SOLID_ALUMINUM.id -> {
                        if (temp >= 660f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 678f)
                            life[idx] = MaterialType.SOLID_ALUMINUM.id
                            flameStyle[idx] = MaterialType.SOLID_ALUMINUM.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.SOLID_TITANIUM.id -> {
                        if (temp >= 1668f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1685f)
                            life[idx] = MaterialType.SOLID_TITANIUM.id
                            flameStyle[idx] = MaterialType.SOLID_TITANIUM.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.SOLID_GOLD.id -> {
                        if (temp >= 1064f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1085f)
                            life[idx] = MaterialType.SOLID_GOLD.id
                            flameStyle[idx] = MaterialType.SOLID_GOLD.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.SOLID_SODIUM.id -> {
                        if (hasAdjacentAlkaliTrigger || burning[idx]) {
                            burning[idx] = false
                            fuelRemainder[idx] = 0f
                            triggerShockwave(x, y, idx, radius = 5, force = 3.2f, isFlash = false)
                            emitRadiationSpark(x, y, style = 6, tempC = 1750f)
                            continue
                        }
                        if (!hasAdjacentFlame && temp >= 98f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 110f)
                            life[idx] = MaterialType.SOLID_SODIUM.id
                            flameStyle[idx] = MaterialType.SOLID_SODIUM.id
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.SOLID_POTASSIUM.id -> {
                        if (hasAdjacentAlkaliTrigger || burning[idx]) {
                            burning[idx] = false
                            fuelRemainder[idx] = 0f
                            triggerShockwave(x, y, idx, radius = 6, force = 3.5f, isFlash = true)
                            emitRadiationSpark(x, y, style = 2, tempC = 1780f)
                            continue
                        }
                        if (!hasAdjacentFlame && temp >= 63f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 72f)
                            life[idx] = MaterialType.SOLID_POTASSIUM.id
                            flameStyle[idx] = MaterialType.SOLID_POTASSIUM.id
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.LEAD.id -> {
                        if (temp >= 328f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 342f)
                            life[idx] = MaterialType.LEAD.id
                            flameStyle[idx] = MaterialType.LEAD.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.CONCRETE.id -> {
                        if (temp >= 1650f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 1660f)
                            life[idx] = MaterialType.CONCRETE.id
                            flameStyle[idx] = MaterialType.CONCRETE.id
                        }
                    }
                    MaterialType.BRICK.id -> {
                        if (temp >= 1520f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 1535f)
                            life[idx] = MaterialType.BRICK.id
                            flameStyle[idx] = MaterialType.BRICK.id
                        }
                    }
                    MaterialType.COPPER_WALL.id -> {
                        if (temp >= 1085f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1110f)
                            life[idx] = MaterialType.COPPER_WALL.id
                            flameStyle[idx] = MaterialType.COPPER_WALL.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.CERAMIC.id -> {
                        if (temp >= 2500f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 2515f)
                            life[idx] = MaterialType.CERAMIC.id
                            flameStyle[idx] = MaterialType.CERAMIC.id
                        }
                    }
                    MaterialType.OBSIDIAN.id -> {
                        if (temp >= 1650f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 1665f)
                            life[idx] = MaterialType.OBSIDIAN.id
                            flameStyle[idx] = MaterialType.OBSIDIAN.id
                        }
                    }
                    MaterialType.INDESTRUCTIBLE.id, MaterialType.TAP.id -> {
                        burning[idx] = false
                    }
                    MaterialType.EXPLODER.id -> {
                        val sens = BlockConfigRegistry.exploderSensitivity
                        val triggerTemp = BlockConfigRegistry.exploderTriggerTempC(sens)
                        if (hasAdjacentFlame || hasAdjacentSpark) {
                            val heatRamp = 28f + sens * 38f
                            temp = min(3200f, temp + heatRamp)
                            temps[idx] = temp
                        }
                        if (temp >= triggerTemp || burning[idx]) {
                            burning[idx] = false
                            fuelRemainder[idx] = 0f
                            triggerExploderBlast(x, y, idx)
                            continue
                        }
                    }
                    MaterialType.SAND.id -> {
                        if (temp >= 1450f) {
                            types[idx] = MaterialType.GLASS.id
                            temps[idx] = temp.coerceAtMost(1650f)
                            vx[idx] = 0f
                            vy[idx] = 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                        }
                    }
                    MaterialType.GLASS.id -> {
                        if (temp >= 1850f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 1865f)
                            life[idx] = MaterialType.GLASS.id
                            flameStyle[idx] = MaterialType.GLASS.id
                        }
                    }
                    MaterialType.TIN.id -> {
                        if (temp >= 232f) {
                            types[idx] = MaterialType.MOLTEN_TIN.id
                            temps[idx] = max(temp, 245f)
                            life[idx] = 100
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.MOLTEN_TIN.id -> {
                        if (temp <= 228f) {
                            types[idx] = MaterialType.TIN.id
                            life[idx] = 100
                            vx[idx] *= 0.25f
                            vy[idx] *= 0.25f
                        }
                    }
                    MaterialType.URANIUM.id -> {
                        val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                        val fissionBoost = if (radioNeighbors >= 2) radioNeighbors * 16f else 0f
                        temp = min(2200f, temp + (1.4f + fissionBoost) * shieldFactor)
                        temps[idx] = temp
                        if (!hasAdjacentLead) {
                            if ((radioNeighbors >= 2 && rng.nextFloat() < 0.024f) || rng.nextFloat() < 0.0025f) {
                                emitRadiationSpark(x, y, style = 8, tempC = 1450f)
                            }
                            if (rng.nextFloat() < (if (radioNeighbors >= 2) 0.055f else 0.014f)) {
                                emitRadiationParticle(x, y, style = 8, tempC = 680f)
                            }
                        }
                        if (temp >= 1132f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1148f)
                            life[idx] = MaterialType.URANIUM.id
                            flameStyle[idx] = MaterialType.URANIUM.id
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.PLUTONIUM.id -> {
                        val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                        val fissionBoost = if (radioNeighbors >= 1) (radioNeighbors + 1) * 26f else 0f
                        temp = min(2850f, temp + (3.8f + fissionBoost) * shieldFactor)
                        temps[idx] = temp
                        if (!hasAdjacentLead) {
                            if ((radioNeighbors >= 1 && rng.nextFloat() < 0.036f) || rng.nextFloat() < 0.006f) {
                                emitRadiationSpark(x, y, style = 3, tempC = 1850f)
                            }
                            if (rng.nextFloat() < (if (radioNeighbors >= 1) 0.090f else 0.024f)) {
                                emitRadiationParticle(x, y, style = 3, tempC = 920f)
                            }
                        }
                        if (temp >= 640f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 658f)
                            life[idx] = MaterialType.PLUTONIUM.id
                            flameStyle[idx] = MaterialType.PLUTONIUM.id
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.RADIUM.id -> {
                        val shieldFactor = if (hasAdjacentLead) 0.25f else 1.0f
                        if (temp < 320f) {
                            temp = min(320f, temp + 2.6f * shieldFactor)
                            temps[idx] = temp
                        }
                        if (!hasAdjacentLead) {
                            if (rng.nextFloat() < 0.006f) {
                                emitRadiationSpark(x, y, style = 8, tempC = 920f)
                            }
                            if (rng.nextFloat() < 0.032f) {
                                emitRadiationParticle(x, y, style = 8, tempC = 420f)
                            }
                        }
                        if (temp >= 700f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 718f)
                            life[idx] = MaterialType.RADIUM.id
                            flameStyle[idx] = MaterialType.RADIUM.id
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.PEROXIDE.id -> {
                        val hasAcidPartner = (x > 0 && (types[idx - 1] == MaterialType.SULFURIC_ACID.id || types[idx - 1] == MaterialType.NITRIC_ACID.id)) ||
                            (x + 1 < w && (types[idx + 1] == MaterialType.SULFURIC_ACID.id || types[idx + 1] == MaterialType.NITRIC_ACID.id)) ||
                            (y > 0 && (types[idx - w] == MaterialType.SULFURIC_ACID.id || types[idx - w] == MaterialType.NITRIC_ACID.id)) ||
                            (y + 1 < h && (types[idx + w] == MaterialType.SULFURIC_ACID.id || types[idx + w] == MaterialType.NITRIC_ACID.id))
                        if (hasAcidPartner && temp >= 65f && rng.nextFloat() < 0.08f) {
                            emitFizzParticle(x, y, upDx, upDy, 0xFF99F6E4.toInt())
                        }
                        val boilThreshold = if (hasAcidPartner) 205f else 140f
                        if (temp >= boilThreshold || (hasAdjacentCatalyst && rng.nextFloat() < 0.07f)) {
                            types[idx] = MaterialType.STEAM.id
                            temps[idx] = if (hasAcidPartner) 215f else 220f
                            life[idx] = rng.nextInt(50, 85).toByte()
                            flameStyle[idx] = 0
                        }
                    }
                    MaterialType.LIQUID_NITROGEN.id, MaterialType.SUPERFLUID_HE.id, MaterialType.LOX.id -> {
                        val boil = if (matHasBoilPt[matIdInt]) matBoilPt[matIdInt] else -190f
                        if (temp >= boil + 15f && rng.nextFloat() < 0.035f) {
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == emptyId && matId == MaterialType.LOX.id) {
                                val upIdx = uy * w + ux
                                types[upIdx] = MaterialType.CRYO_MIST.id
                                temps[upIdx] = -145f
                                life[upIdx] = rng.nextInt(28, 48).toByte()
                                vx[upIdx] = upDx * 0.4f
                                vy[upIdx] = upDy * 0.4f
                            } else if (matId != MaterialType.LOX.id) {
                                types[idx] = MaterialType.CRYO_MIST.id
                                temps[idx] = -140f
                                life[idx] = rng.nextInt(28, 50).toByte()
                            }
                        }
                    }
                    MaterialType.HYDROCHLORIC_ACID.id, MaterialType.CITRIC_ACID.id, MaterialType.NITRIC_ACID.id, MaterialType.SULFURIC_ACID.id -> {
                        val boilPt = if (matHasBoilPt[matIdInt]) matBoilPt[matIdInt] else 110f
                        if (temp >= boilPt && rng.nextFloat() < 0.12f) {
                            types[idx] = MaterialType.SMOKE.id
                            temps[idx] = boilPt + 8f
                            life[idx] = rng.nextInt(18, 32).toByte()
                            vx[idx] = upDx * 0.5f + (rng.nextFloat() - 0.5f) * 0.35f
                            vy[idx] = upDy * 0.6f
                        }
                    }
                    MaterialType.CLAY.id -> {
                        if (temp >= 950f) {
                            types[idx] = MaterialType.BRICK.id
                            temps[idx] = min(1450f, temp)
                            life[idx] = 0
                            vx[idx] = 0f
                            vy[idx] = 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                            spawnFxParticle(
                                gx = x + 0.5f,
                                gy = y + 0.5f,
                                vfx = (rng.nextFloat() - 0.5f) * 0.3f,
                                vfy = upDy * 0.25f,
                                maxLifeTicks = 12f,
                                colorArgb = 0xFFFDBA74.toInt(),
                                kind = FX_KIND_EMBER
                            )
                        }
                    }
                    MaterialType.SALT.id -> {
                        var dissolved = false
                        for (dir in 0..3) {
                            val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                            val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                            if (nx !in 0 until w || ny !in 0 until h) continue
                            val nIdx = ny * w + nx
                            if (types[nIdx] == MaterialType.WATER.id && temps[nIdx] < 95f && rng.nextFloat() < 0.14f) {
                                types[nIdx] = MaterialType.HEAVY_BRINE.id
                                temps[nIdx] = (temps[nIdx] - 1.5f).coerceAtLeast(-18f)
                                life[nIdx] = 100
                                fuelRemainder[nIdx] = 0f
                                clearCell(idx)
                                spawnFxParticle(
                                    gx = nx + 0.5f,
                                    gy = ny + 0.5f,
                                    vfx = (rng.nextFloat() - 0.5f) * 0.25f,
                                    vfy = upDy * 0.18f,
                                    maxLifeTicks = 10f,
                                    colorArgb = 0xFFFFFFFF.toInt(),
                                    kind = FX_KIND_SPARKLE
                                )
                                dissolved = true
                                break
                            }
                        }
                        if (dissolved) continue
                        if (temp >= 1465f && rng.nextFloat() < 0.08f) {
                            types[idx] = MaterialType.SMOKE.id
                            temps[idx] = 1200f
                            life[idx] = rng.nextInt(18, 30).toByte()
                        }
                    }
                    MaterialType.CHALK.id -> {
                        if (temp >= 1350f && hasAirOrGasContact && rng.nextFloat() < 0.04f) {
                            types[idx] = MaterialType.ASH.id
                            temps[idx] = 950f
                            life[idx] = 100
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == emptyId) {
                                val uIdx = uy * w + ux
                                types[uIdx] = MaterialType.SMOKE.id
                                temps[uIdx] = 420f
                                life[uIdx] = 22
                            }
                        }
                    }
                    MaterialType.SOIL.id -> {
                        // Natural topsoil absorbs adjacent Water to form cohesive Mud
                        var hydrated = false
                        for (dir in 0..3) {
                            val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                            val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                            if (nx !in 0 until w || ny !in 0 until h) continue
                            val nIdx = ny * w + nx
                            if (types[nIdx] == MaterialType.WATER.id && rng.nextFloat() < 0.12f) {
                                types[idx] = MaterialType.MUD.id
                                types[nIdx] = emptyId
                                temps[idx] = ((temp + temps[nIdx]) * 0.5f).coerceIn(-273f, 100f)
                                life[idx] = 100
                                fuelRemainder[idx] = 0f
                                hydrated = true
                                break
                            }
                        }
                        if (hydrated) continue
                        // High heat scorches organic humus into Ash + Smoke
                        if (temp >= 750f && rng.nextFloat() < 0.06f) {
                            types[idx] = MaterialType.ASH.id
                            temps[idx] = 550f
                            life[idx] = 100
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == emptyId) {
                                val uIdx = uy * w + ux
                                types[uIdx] = MaterialType.SMOKE.id
                                temps[uIdx] = 320f
                                life[uIdx] = rng.nextInt(14, 26).toByte()
                            }
                        }
                    }
                    MaterialType.MUD.id -> {
                        // Kiln baking at >=950°C turns Mud into permanent Brick Wall
                        if (temp >= 950f) {
                            types[idx] = MaterialType.BRICK.id
                            temps[idx] = min(1450f, temp)
                            life[idx] = 0
                            vx[idx] = 0f
                            vy[idx] = 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                            spawnFxParticle(
                                gx = x + 0.5f,
                                gy = y + 0.5f,
                                vfx = (rng.nextFloat() - 0.5f) * 0.3f,
                                vfy = upDy * 0.25f,
                                maxLifeTicks = 12f,
                                colorArgb = 0xFFFDBA74.toInt(),
                                kind = FX_KIND_EMBER
                            )
                        } else if (temp >= 108f && hasAirOrGasContact && rng.nextFloat() < 0.045f) {
                            // Mud dries out in hot air, steaming into dry Soil
                            types[idx] = MaterialType.SOIL.id
                            temps[idx] = 98f
                            life[idx] = 100
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == emptyId) {
                                val uIdx = uy * w + ux
                                types[uIdx] = MaterialType.STEAM.id
                                temps[uIdx] = 104f
                                life[uIdx] = rng.nextInt(20, 36).toByte()
                            }
                        }
                    }
                    MaterialType.SNOW.id -> {
                        if (hasOpenFlame || hasAdjacentSpark) {
                            temp += 28f
                            temps[idx] = temp
                        }
                        var hasSaltDepressant = false
                        for (dir in 0..3) {
                            val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                            val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                            if (nx in 0 until w && ny in 0 until h) {
                                val nId = types[ny * w + nx]
                                if (nId == MaterialType.SALT.id || nId == MaterialType.HEAVY_BRINE.id) {
                                    hasSaltDepressant = true
                                    break
                                }
                            }
                        }
                        val meltPt = if (hasSaltDepressant) -12f else 2f
                        if (temp >= meltPt) {
                            types[idx] = if (hasSaltDepressant && rng.nextFloat() < 0.25f) MaterialType.HEAVY_BRINE.id else MaterialType.WATER.id
                            temps[idx] = if (hasSaltDepressant) max(-10f, temp) else 3f
                            life[idx] = 100
                            fuelRemainder[idx] = 100f
                        }
                    }
                    MaterialType.HONEY.id -> {
                        // High heat caramelization / charring into carbon
                        if (temp >= 210f && hasAirOrGasContact && rng.nextFloat() < 0.05f) {
                            types[idx] = MaterialType.CHARCOAL_DUST.id
                            temps[idx] = 180f
                            life[idx] = 35
                            fuelRemainder[idx] = 35f
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == emptyId) {
                                val uIdx = uy * w + ux
                                types[uIdx] = MaterialType.SMOKE.id
                                temps[uIdx] = 160f
                                life[uIdx] = rng.nextInt(18, 30).toByte()
                            }
                        }
                    }
                    MaterialType.POLYACRYLIC.id -> {
                        var absorbed = false
                        for (dir in 0..3) {
                            val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                            val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                            if (nx !in 0 until w || ny !in 0 until h) continue
                            val nIdx = ny * w + nx
                            val nId = types[nIdx]
                            if (isAbsorbableLiquid(nId, temps[nIdx])) {
                                val avgTemp = ((temp + temps[nIdx]) * 0.5f).coerceIn(-273f, 140f)
                                types[idx] = MaterialType.POLYACRYLIC_GEL.id
                                temps[idx] = avgTemp
                                life[idx] = 2
                                flameStyle[idx] = nId
                                burning[idx] = false
                                fuelRemainder[idx] = 0f
                                vx[idx] = 0f
                                vy[idx] = 0f
                                fracX[idx] = 0f
                                fracY[idx] = 0f

                                types[nIdx] = MaterialType.POLYACRYLIC_GEL.id
                                temps[nIdx] = avgTemp
                                life[nIdx] = 1
                                flameStyle[nIdx] = nId
                                burning[nIdx] = false
                                fuelRemainder[nIdx] = 0f
                                vx[nIdx] = 0f
                                vy[nIdx] = 0f
                                fracX[nIdx] = 0f
                                fracY[nIdx] = 0f
                                absorbed = true
                                break
                            }
                        }
                        if (absorbed) continue
                        // Dry Polyacrylic powder burns briskly under sustained flame >= 260C
                        if (hasAdjacentFlame) {
                            temp = min(1400f, temp + if (hasAdjacentSpark) 48f else 22f)
                            temps[idx] = temp
                        }
                        if (hasAirOrGasContact && !hasAdjacentWater) {
                            if (!burning[idx] && (temp >= 340f || (hasAdjacentFlame && temp >= 260f))) {
                                burning[idx] = true
                                if (fuelRemainder[idx] <= 0f) fuelRemainder[idx] = 100f
                            }
                            if (burning[idx]) {
                                val rem = (if (fuelRemainder[idx] > 0f) fuelRemainder[idx] else 100f) - max(0.14f * 8.0f, 2.25f)
                                fuelRemainder[idx] = rem
                                life[idx] = rem.toInt().coerceIn(0, 100).toByte()
                                temps[idx] = min(860f, temp + (860f - temp) * 0.12f)
                                if (rng.nextFloat() < 0.25f) emitPowderSmoke(x, y, upDx, upDy, perpX, perpY, 185f)
                                if (rem <= 0f) {
                                    burning[idx] = false
                                    fuelRemainder[idx] = 0f
                                    types[idx] = if (rng.nextFloat() < 0.45f) MaterialType.ASH.id else MaterialType.SMOKE.id
                                    temps[idx] = 210f
                                    life[idx] = 28
                                }
                            }
                        }
                    }
                    MaterialType.POLYACRYLIC_GEL.id -> {
                        burning[idx] = false
                        val cap = life[idx].toInt()
                        if (cap > 0 && temp < 115f) {
                            for (dir in 0..3) {
                                val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                                val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                                if (nx !in 0 until w || ny !in 0 until h) continue
                                val nIdx = ny * w + nx
                                val nId = types[nIdx]
                                if (isAbsorbableLiquid(nId, temps[nIdx])) {
                                    val avgTemp = ((temp + temps[nIdx]) * 0.5f).coerceIn(-273f, 140f)
                                    life[idx] = (cap - 1).coerceAtLeast(0).toByte()
                                    if (flameStyle[idx].toInt() == 0) flameStyle[idx] = nId
                                    types[nIdx] = MaterialType.POLYACRYLIC_GEL.id
                                    temps[nIdx] = avgTemp
                                    life[nIdx] = 0
                                    flameStyle[nIdx] = nId
                                    burning[nIdx] = false
                                    fuelRemainder[nIdx] = 0f
                                    vx[nIdx] = 0f
                                    vy[nIdx] = 0f
                                    fracX[nIdx] = 0f
                                    fracY[nIdx] = 0f
                                    break
                                }
                            }
                        }
                        if (temp >= 235f && hasAirOrGasContact && rng.nextFloat() < 0.08f) {
                            types[idx] = if (rng.nextFloat() < 0.45f) MaterialType.ASH.id else MaterialType.SMOKE.id
                            temps[idx] = 205f
                            life[idx] = 28
                            fuelRemainder[idx] = 0f
                        } else if (temp >= 115f && hasAirOrGasContact) {
                            val soakedId = flameStyle[idx]
                            val soakedInt = soakedId.toInt() and 0x7F
                            val ux = x + upDx
                            val uy = y + upDy
                            if (soakedId != 0.toByte() && matHasFlash[soakedInt]) {
                                val baseRem = if (fuelRemainder[idx] > 0f) fuelRemainder[idx] else 100f
                                val rem = baseRem - 2.4f
                                fuelRemainder[idx] = rem
                                life[idx] = rem.toInt().coerceIn(0, 100).toByte()
                                if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == emptyId && rng.nextFloat() < 0.18f) {
                                    val uIdx = uy * w + ux
                                    types[uIdx] = MaterialType.FIRE.id
                                    temps[uIdx] = 680f
                                    life[uIdx] = rng.nextInt(12, 22).toByte()
                                    flameStyle[uIdx] = matFlameStyle[soakedInt]
                                }
                                if (rem <= 0f) {
                                    burning[idx] = false
                                    fuelRemainder[idx] = 0f
                                    if (rng.nextFloat() < 0.42f) {
                                        types[idx] = MaterialType.ASH.id
                                        temps[idx] = 185f
                                        life[idx] = 100
                                    } else {
                                        types[idx] = MaterialType.CHARCOAL_DUST.id
                                        temps[idx] = 210f
                                        life[idx] = 28
                                        fuelRemainder[idx] = 28f
                                    }
                                }
                            } else if (rng.nextFloat() < 0.045f) {
                                if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == emptyId) {
                                    val uIdx = uy * w + ux
                                    types[uIdx] = MaterialType.STEAM.id
                                    temps[uIdx] = 106f
                                    life[uIdx] = rng.nextInt(32, 52).toByte()
                                    flameStyle[uIdx] = 0
                                }
                                types[idx] = MaterialType.POLYACRYLIC.id
                                temps[idx] = 102f
                                life[idx] = 100
                                fuelRemainder[idx] = 100f
                                flameStyle[idx] = 0
                            }
                        }
                    }
                    else -> {
                        // Violent Alkali Metal + Water / Acid reactions & Calcium Carbide acetylene ignition!
                        if (matId == MaterialType.SODIUM.id && hasAdjacentAlkaliTrigger) {
                            burning[idx] = false
                            fuelRemainder[idx] = 0f
                            triggerShockwave(x, y, idx, radius = 5, force = 3.0f, isFlash = false)
                            continue
                        }
                        if (matId == MaterialType.CALCIUM_CARBIDE.id && hasAdjacentAlkaliTrigger) {
                            burning[idx] = true
                            val baseRem = if (fuelRemainder[idx] > 0f) fuelRemainder[idx] else 100f
                            val rem = baseRem - 4.5f
                            fuelRemainder[idx] = rem
                            life[idx] = rem.toInt().coerceIn(0, 100).toByte()
                            temps[idx] = max(temp, 1650f)
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == emptyId) {
                                val uIdx = uy * w + ux
                                if (rng.nextFloat() < 0.45f) {
                                    spawnSparkCell(uIdx, upDx * 1.4f + (rng.nextFloat() - 0.5f) * 1.8f, upDy * 1.4f + (rng.nextFloat() - 0.5f) * 1.8f, 6, 2100f)
                                } else {
                                    types[uIdx] = MaterialType.FIRE.id
                                    temps[uIdx] = 1950f
                                    life[uIdx] = rng.nextInt(16, 26).toByte()
                                    flameStyle[uIdx] = 6
                                }
                            }
                            if (rem <= 0f) {
                                burning[idx] = false
                                fuelRemainder[idx] = 0f
                                if (rng.nextFloat() < 0.45f) {
                                    types[idx] = MaterialType.ASH.id
                                    temps[idx] = 320f
                                    life[idx] = 100
                                } else {
                                    types[idx] = MaterialType.FIRE.id
                                    temps[idx] = 1850f
                                    life[idx] = rng.nextInt(12, 22).toByte()
                                    flameStyle[idx] = 6
                                }
                                continue
                            }
                        }
                        if (matId == MaterialType.LITHIUM.id && hasAdjacentAlkaliTrigger) {
                            burning[idx] = false
                            fuelRemainder[idx] = 0f
                            types[idx] = MaterialType.FIRE.id
                            temps[idx] = 1620f
                            life[idx] = rng.nextInt(16, 28).toByte()
                            flameStyle[idx] = 2
                            emitRadiationSpark(x, y, style = 2, tempC = 1580f)
                            continue
                        }

                        // Solids & Metal Powders melt smoothly when heated past melting point without burning
                        if (matId == MaterialType.PARAFFIN_WAX.id && !burning[idx] && !hasAdjacentFlame && temp >= 58f) {
                            types[idx] = MaterialType.MINERAL_OIL.id
                            temps[idx] = max(temp, 62f)
                            life[idx] = 100
                            fuelRemainder[idx] = 100f
                            vy[idx] = downDy * 0.2f
                            continue
                        }
                        if (matId == MaterialType.SODIUM.id && !burning[idx] && temp >= 98f && !hasAdjacentAlkaliTrigger) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 110f)
                            life[idx] = MaterialType.SODIUM.id
                            flameStyle[idx] = MaterialType.SODIUM.id
                            vy[idx] = downDy * 0.25f
                            continue
                        }
                        if (matId == MaterialType.LITHIUM.id && !burning[idx] && temp >= 180f && !hasAdjacentAlkaliTrigger) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 192f)
                            life[idx] = MaterialType.LITHIUM.id
                            flameStyle[idx] = MaterialType.LITHIUM.id
                            vy[idx] = downDy * 0.25f
                            continue
                        }
                        if (matId == MaterialType.ALUMINUM_DUST.id && !burning[idx] && temp >= 660f && !hasAdjacentFlame && !hasAdjacentSpark) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 678f)
                            life[idx] = MaterialType.ALUMINUM_DUST.id
                            flameStyle[idx] = MaterialType.ALUMINUM_DUST.id
                            vy[idx] = downDy * 0.25f
                            continue
                        }
                        if (matId == MaterialType.MAGNESIUM_GRAIN.id && !burning[idx] && temp >= 650f && !hasAirOrGasContact) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 668f)
                            life[idx] = MaterialType.MAGNESIUM_GRAIN.id
                            flameStyle[idx] = MaterialType.MAGNESIUM_GRAIN.id
                            vy[idx] = downDy * 0.25f
                            continue
                        }
                        if (matId == MaterialType.TITANIUM_POWDER.id && !burning[idx] && temp >= 1668f && !hasAirOrGasContact) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1685f)
                            life[idx] = MaterialType.TITANIUM_POWDER.id
                            flameStyle[idx] = MaterialType.TITANIUM_POWDER.id
                            vy[idx] = downDy * 0.25f
                            continue
                        }

                        val burnRate = matBurnRate[matIdInt]
                        if (matHasFlash[matIdInt] && burnRate > 0f) {
                            val flash = matFlashPt[matIdInt]
                            val autoIgn = matAutoIgn[matIdInt]
                            val isMatOxidizer = matIsOxidizer[matIdInt]
                            if (hasAdjacentWater && !isMatOxidizer) {
                                burning[idx] = false
                                continue
                            }

                            // Water makes Blast Powder / Flash Powder / Sparkler Dust wet and inert!
                            if (hasAdjacentWater && (matId == MaterialType.BLAST_POWDER.id || matId == MaterialType.FLASH_POWDER.id || matId == MaterialType.SPARKLER_DUST.id)) {
                                burning[idx] = false
                                continue
                            }

                            if (hasAdjacentFlame) {
                                val heatBoost = when {
                                    hasAdjacentSpark -> 78f
                                    hasOpenFlame -> if (matPhaseO == liqOrd && !isMatOxidizer) 24f else 42f
                                    else -> when (matId) {
                                        MaterialType.BLAST_POWDER.id, MaterialType.FLASH_POWDER.id, MaterialType.THERMITE.id -> 36f
                                        else -> 16f
                                    }
                                }
                                temp = min(3200f, temp + heatBoost)
                                temps[idx] = temp
                            }

                            val hasOxygen = hasAirOrGasContact || isMatOxidizer || hasAdjacentOxidizer
                            if (!hasOxygen) {
                                burning[idx] = false
                                continue
                            }

                            if (!burning[idx]) {
                                val sparkIgnitesMetal = hasAdjacentSpark && (matId == MaterialType.ALUMINUM_DUST.id || matId == MaterialType.MAGNESIUM_GRAIN.id) && temp >= flash * 0.65f
                                val shouldCatchFire = temp >= autoIgn || (hasAdjacentFlame && temp >= flash) || sparkIgnitesMetal
                                if (shouldCatchFire) {
                                    burning[idx] = true
                                    if (fuelRemainder[idx] <= 0f) {
                                        fuelRemainder[idx] = 100f
                                    }
                                }
                            }

                            if (burning[idx]) {
                                val isRocketCombustion = matId == MaterialType.HYDROX.id || (hasAdjacentOxidizer && matIsRocketProp[matIdInt])
                                val oxidizerBoost = if (hasAdjacentOxidizer && matPhaseO == powOrd) 1.5f else 1.0f
                                // Realistic burn rates: single drops & grains burn out cleanly in seconds while preserving top-down burning
                                val phaseBurnScale = when {
                                    matPhaseO == liqOrd && !isRocketCombustion && !isMatOxidizer -> 6.5f
                                    matPhaseO == liqOrd && isMatOxidizer && !isRocketCombustion -> 4.0f
                                    matId == MaterialType.BLAST_POWDER.id || matId == MaterialType.FLASH_POWDER.id -> 2.4f
                                    matId == MaterialType.CHARCOAL_DUST.id || matId == MaterialType.COAL_DUST.id ||
                                        matId == MaterialType.WOOD_DUST.id || matId == MaterialType.SULFUR_POWDER.id ||
                                        matId == MaterialType.SMOKE_FLARE.id || matId == MaterialType.SOLID_COAL.id -> 9.0f
                                    matId == MaterialType.PARAFFIN_WAX.id || matId == MaterialType.VULCANIZED_RUBBER.id ||
                                        matId == MaterialType.PLANK.id -> 5.5f
                                    matPhaseO == powOrd -> 3.4f
                                    else -> 2.0f
                                }
                                val rateMultiplier = (if (isRocketCombustion) 3.0f else 1.0f) * oxidizerBoost * phaseBurnScale
                                val baseConsumed = burnRate * rateMultiplier
                                val consumed = when {
                                    matPhaseO == liqOrd && !isRocketCombustion && !isMatOxidizer ->
                                        if (baseConsumed < 2.12f) 1.65f + (baseConsumed / 2.12f) * 0.45f else baseConsumed
                                    matPhaseO == liqOrd && isMatOxidizer && !isRocketCombustion ->
                                        max(baseConsumed, 1.85f)
                                    matId == MaterialType.COAL_DUST.id ->
                                        max(baseConsumed, 1.95f)
                                    matId == MaterialType.CHARCOAL_DUST.id || matId == MaterialType.SMOKE_FLARE.id ->
                                        max(baseConsumed, 2.08f)
                                    matPhaseO == powOrd ->
                                        max(baseConsumed, 2.20f)
                                    matPhaseO == solidOrd ->
                                        max(baseConsumed, 2.25f)
                                    else -> baseConsumed
                                }
                                val rem = (if (fuelRemainder[idx] > 0f) fuelRemainder[idx] else 100f) - consumed
                                fuelRemainder[idx] = rem
                                life[idx] = rem.toInt().coerceIn(0, 100).toByte()

                                val peak = matCombTemp[matIdInt]
                                val fStyle = if (hasAdjacentCopper) 8 else matFlameStyle[matIdInt]
                                val tempRamp = if (matPhaseO == liqOrd && !isRocketCombustion) 0.08f else 0.16f
                                temps[idx] = min(peak, temp + (peak - temp) * tempRamp)

                                // Reactive Powder & Oil Combustion Emitters (aligned opposite 2D gravity!)
                                when (matId) {
                                    MaterialType.SPARKLER_DUST.id -> {
                                        emitSparklerFountain(x, y, hasAdjacentCopper, upDx, upDy, perpX, perpY)
                                        if (rng.nextFloat() < 0.22f) {
                                            emitPowderSmoke(x, y, upDx, upDy, perpX, perpY, 175f)
                                        }
                                    }
                                    MaterialType.IRON_FILINGS.id, MaterialType.DRAGON_BREATH_DUST.id -> {
                                        if (rng.nextFloat() < (if (matId == MaterialType.DRAGON_BREATH_DUST.id) 0.62f else 0.40f)) {
                                            val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == emptyId) {
                                                spawnSparkCell(sIdx, upDx * (1.1f + rng.nextFloat() * 1.9f) + (rng.nextFloat() - 0.5f) * 2.5f, upDy * (1.1f + rng.nextFloat() * 1.9f) + (rng.nextFloat() - 0.5f) * 2.5f, 6, peak)
                                            }
                                        }
                                        if (rng.nextFloat() < 0.20f) emitPowderSmoke(x, y, upDx, upDy, perpX, perpY, 185f)
                                    }
                                    MaterialType.TITANIUM_POWDER.id, MaterialType.WHITE_FOUNTAIN_DUST.id -> {
                                        if (rng.nextFloat() < (if (matId == MaterialType.WHITE_FOUNTAIN_DUST.id) 0.70f else 0.48f)) {
                                            val sx = (x + upDx * rng.nextInt(1, 3) + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy * rng.nextInt(1, 3) + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == emptyId) {
                                                spawnSparkCell(sIdx, upDx * (1.5f + rng.nextFloat() * 2.1f) + (rng.nextFloat() - 0.5f) * 2.2f, upDy * (1.5f + rng.nextFloat() * 2.1f) + (rng.nextFloat() - 0.5f) * 2.2f, 7, peak)
                                            }
                                        }
                                        if (rng.nextFloat() < 0.20f) emitPowderSmoke(x, y, upDx, upDy, perpX, perpY, 195f)
                                    }
                                    MaterialType.STRONTIUM_SALT.id, MaterialType.CRIMSON_FLARE_DUST.id -> {
                                        if (rng.nextFloat() < (if (matId == MaterialType.CRIMSON_FLARE_DUST.id) 0.65f else 0.40f)) {
                                            val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == emptyId) {
                                                if (rng.nextFloat() < 0.35f) {
                                                    spawnSparkCell(sIdx, upDx * 1.4f + (rng.nextFloat() - 0.5f) * 2.0f, upDy * 1.4f + (rng.nextFloat() - 0.5f) * 2.0f, 6, peak)
                                                } else {
                                                    types[sIdx] = MaterialType.FIRE.id
                                                    temps[sIdx] = peak * 0.85f
                                                    life[sIdx] = rng.nextInt(16, 26).toByte()
                                                    flameStyle[sIdx] = 4
                                                    vx[sIdx] = upDx * 0.9f + (rng.nextFloat() - 0.5f) * 0.6f
                                                    vy[sIdx] = upDy * 0.9f + (rng.nextFloat() - 0.5f) * 0.6f
                                                }
                                            }
                                        }
                                        if (rng.nextFloat() < 0.24f) emitPowderSmoke(x, y, upDx, upDy, perpX, perpY, 195f)
                                    }
                                    MaterialType.MAGNESIUM_GRAIN.id -> {
                                        if (rng.nextFloat() < 0.55f) {
                                            val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == emptyId) {
                                                if (rng.nextFloat() < 0.45f) {
                                                    spawnSparkCell(sIdx, upDx * (0.9f + rng.nextFloat() * 1.8f) + (rng.nextFloat() - 0.5f) * 2.0f, upDy * (0.9f + rng.nextFloat() * 1.8f) + (rng.nextFloat() - 0.5f) * 2.0f, 7, 2400f)
                                                } else {
                                                    types[sIdx] = MaterialType.FIRE.id
                                                    temps[sIdx] = 2400f
                                                    life[sIdx] = rng.nextInt(14, 24).toByte()
                                                    flameStyle[sIdx] = 7
                                                }
                                            }
                                        }
                                        if (rng.nextFloat() < 0.22f) {
                                            emitPowderSmoke(x, y, upDx, upDy, perpX, perpY, 195f)
                                        }
                                    }
                                    MaterialType.ALUMINUM_DUST.id -> {
                                        if (rng.nextFloat() < 0.48f) {
                                            val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == emptyId) {
                                                spawnSparkCell(sIdx, upDx * (1.0f + rng.nextFloat() * 1.9f) + (rng.nextFloat() - 0.5f) * 2.4f, upDy * (1.0f + rng.nextFloat() * 1.9f) + (rng.nextFloat() - 0.5f) * 2.4f, 3, 1950f)
                                            }
                                        }
                                        if (rng.nextFloat() < 0.20f) {
                                            emitPowderSmoke(x, y, upDx, upDy, perpX, perpY, 185f)
                                        }
                                    }
                                    MaterialType.THERMITE.id -> {
                                        if (rng.nextFloat() < 0.65f) {
                                            val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == emptyId) {
                                                spawnSparkCell(sIdx, upDx * (1.2f + rng.nextFloat() * 2.2f) + (rng.nextFloat() - 0.5f) * 2.5f, upDy * (1.2f + rng.nextFloat() * 2.2f) + (rng.nextFloat() - 0.5f) * 2.5f, 6, 2450f)
                                            }
                                        }
                                        if (rng.nextFloat() < 0.24f) {
                                            emitPowderSmoke(x, y, upDx, upDy, perpX, perpY, 220f)
                                        }
                                    }
                                    MaterialType.SMOKE_FLARE.id -> {
                                        val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                        val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                        val up = sy * w + sx
                                        if (types[up] == emptyId && rng.nextFloat() < 0.68f) {
                                            types[up] = MaterialType.SMOKE.id
                                            temps[up] = 195f
                                            life[up] = rng.nextInt(30, 52).toByte()
                                            vx[up] = upDx * 0.9f + (rng.nextFloat() - 0.5f) * 0.6f
                                            vy[up] = upDy * 0.9f + (rng.nextFloat() - 0.5f) * 0.6f
                                        }
                                    }
                                    else -> {
                                        // Clean Flame Emission aligned against 2D gravity (never emit oil vapor or soot gas from liquids!)
                                        val ux = x + upDx
                                        val uy = y + upDy
                                        if (ux in 0 until w && uy in 0 until h) {
                                            val aboveIdx = uy * w + ux
                                            val aboveId = types[aboveIdx]
                                            val isSlowCoalOrChar = matId == MaterialType.CHARCOAL_DUST.id || matId == MaterialType.COAL_DUST.id || matId == MaterialType.SOLID_COAL.id
                                            if (aboveId == emptyId || (aboveId == MaterialType.FIRE.id && rng.nextFloat() < 0.22f)) {
                                                if (isRocketCombustion) {
                                                    igniteToPlume(aboveIdx, peak)
                                                } else if (matPhaseO != liqOrd && matProducesSmoke[matIdInt] && isSlowCoalOrChar && rng.nextFloat() < 0.30f) {
                                                    types[aboveIdx] = MaterialType.SMOKE.id
                                                    temps[aboveIdx] = 170f
                                                    life[aboveIdx] = rng.nextInt(14, 24).toByte()
                                                    vx[aboveIdx] = upDx * 0.72f + (rng.nextFloat() - 0.5f) * 0.35f
                                                    vy[aboveIdx] = upDy * 0.72f + (rng.nextFloat() - 0.5f) * 0.35f
                                                } else if (rng.nextFloat() < (if (matPhaseO == liqOrd) 0.44f else if (isSlowCoalOrChar) 0.26f else 0.50f)) {
                                                    types[aboveIdx] = MaterialType.FIRE.id
                                                    temps[aboveIdx] = peak * 0.80f
                                                    life[aboveIdx] = rng.nextInt(12, 22).toByte()
                                                    flameStyle[aboveIdx] = fStyle
                                                    vx[aboveIdx] = upDx * 0.8f + (rng.nextFloat() - 0.5f) * 0.55f
                                                    vy[aboveIdx] = upDy * 0.8f + (rng.nextFloat() - 0.5f) * 0.55f
                                                } else if (matPhaseO != liqOrd && matProducesSmoke[matIdInt] && rng.nextFloat() < 0.26f) {
                                                    types[aboveIdx] = MaterialType.SMOKE.id
                                                    temps[aboveIdx] = 185f
                                                    life[aboveIdx] = rng.nextInt(12, 22).toByte()
                                                    vx[aboveIdx] = upDx * 0.75f
                                                    vy[aboveIdx] = upDy * 0.75f
                                                }
                                            } else if (!isRocketCombustion && rng.nextFloat() < 0.16f) {
                                                val side = if (rng.nextBoolean()) 1 else -1
                                                val diagX = (x + upDx + perpX * side).coerceIn(0, w - 1)
                                                val diagY = (y + upDy + perpY * side).coerceIn(0, h - 1)
                                                val diagIdx = diagY * w + diagX
                                                if (types[diagIdx] == emptyId) {
                                                    if (matPhaseO != liqOrd && matProducesSmoke[matIdInt] && rng.nextFloat() < 0.38f) {
                                                        types[diagIdx] = MaterialType.SMOKE.id
                                                        temps[diagIdx] = 175f
                                                        life[diagIdx] = rng.nextInt(12, 22).toByte()
                                                        vx[diagIdx] = upDx * 0.65f + (rng.nextFloat() - 0.5f) * 0.4f
                                                        vy[diagIdx] = upDy * 0.65f + (rng.nextFloat() - 0.5f) * 0.4f
                                                    } else {
                                                        types[diagIdx] = MaterialType.FIRE.id
                                                        temps[diagIdx] = peak * 0.74f
                                                        life[diagIdx] = rng.nextInt(12, 22).toByte()
                                                        flameStyle[diagIdx] = fStyle
                                                     vx[diagIdx] = upDx * 0.7f + (rng.nextFloat() - 0.5f) * 0.65f
                                                        vy[diagIdx] = upDy * 0.7f + (rng.nextFloat() - 0.5f) * 0.65f
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (rng.nextFloat() < 0.12f) {
                                    val emberCol = if (matPhaseO == liqOrd) 0xFFFDE047.toInt() else burningPowderEmberColor(matId)
                                    spawnFxParticle(
                                        gx = x + 0.5f + (rng.nextFloat() - 0.5f) * 0.4f,
                                        gy = y + 0.5f + upDy * 0.35f,
                                        vfx = upDx * 0.35f + (rng.nextFloat() - 0.5f) * 0.35f,
                                        vfy = upDy * 0.35f + (rng.nextFloat() - 0.5f) * 0.35f,
                                        maxLifeTicks = rng.nextInt(10, 20).toFloat(),
                                        colorArgb = emberCol,
                                        kind = FX_KIND_EMBER
                                    )
                                }

                                if (rem <= 0f) {
                                    burning[idx] = false
                                    fuelRemainder[idx] = 0f
                                    when {
                                        matId == MaterialType.BLAST_POWDER.id -> {
                                            triggerShockwave(x, y, idx, radius = 5, force = 2.6f, isFlash = false)
                                        }
                                        matId == MaterialType.FLASH_POWDER.id -> {
                                            triggerShockwave(x, y, idx, radius = 6, force = 3.2f, isFlash = true)
                                        }
                                        matId == MaterialType.THERMITE.id -> {
                                            types[idx] = MaterialType.MOLTEN_METAL.id
                                            temps[idx] = 1750f
                                            life[idx] = MaterialType.STEEL.id
                                            flameStyle[idx] = MaterialType.STEEL.id
                                        }
                                        matId == MaterialType.PLANK.id -> {
                                            val roll = rng.nextFloat()
                                            when {
                                                roll < 0.36f -> {
                                                    types[idx] = MaterialType.ASH.id
                                                    temps[idx] = 180f
                                                    life[idx] = 100
                                                }
                                                roll < 0.58f -> {
                                                    types[idx] = MaterialType.CHARCOAL_DUST.id
                                                    temps[idx] = 240f
                                                    life[idx] = 26
                                                    fuelRemainder[idx] = 26f
                                                }
                                                else -> {
                                                    types[idx] = MaterialType.FIRE.id
                                                    temps[idx] = 920f
                                                    life[idx] = rng.nextInt(14, 24).toByte()
                                                    flameStyle[idx] = 0
                                                }
                                            }
                                        }
                                        matId == MaterialType.SOLID_COAL.id -> {
                                            val roll = rng.nextFloat()
                                            when {
                                                roll < 0.45f -> {
                                                    types[idx] = MaterialType.ASH.id
                                                    temps[idx] = 190f
                                                    life[idx] = 100
                                                }
                                                roll < 0.72f -> {
                                                    types[idx] = MaterialType.COAL_DUST.id
                                                    temps[idx] = 280f
                                                    life[idx] = 26
                                                    fuelRemainder[idx] = 26f
                                                }
                                                else -> {
                                                    types[idx] = MaterialType.SMOKE.id
                                                    temps[idx] = 220f
                                                    life[idx] = rng.nextInt(20, 32).toByte()
                                                }
                                            }
                                        }
                                        matId == MaterialType.VULCANIZED_RUBBER.id -> {
                                            if (rng.nextFloat() < 0.65f) {
                                                types[idx] = MaterialType.SMOKE.id
                                                temps[idx] = 260f
                                                life[idx] = rng.nextInt(24, 38).toByte()
                                            } else {
                                                types[idx] = MaterialType.CHARCOAL_DUST.id
                                                temps[idx] = 280f
                                                life[idx] = 26
                                                fuelRemainder[idx] = 26f
                                            }
                                        }
                                        isRocketCombustion -> {
                                            igniteToPlume(idx, peak)
                                        }
                                        (matId == MaterialType.WOOD_DUST.id || matId == MaterialType.CHARCOAL_DUST.id || matId == MaterialType.COAL_DUST.id) && rng.nextFloat() < 0.42f -> {
                                            types[idx] = MaterialType.ASH.id
                                            temps[idx] = 160f
                                            life[idx] = 100
                                        }
                                        matPhaseO != liqOrd && matProducesSmoke[matIdInt] && rng.nextFloat() < 0.35f -> {
                                            types[idx] = MaterialType.SMOKE.id
                                            temps[idx] = 195f
                                            life[idx] = rng.nextInt(18, 30).toByte()
                                        }
                                        else -> {
                                            types[idx] = MaterialType.FIRE.id
                                            temps[idx] = peak * 0.72f
                                            life[idx] = rng.nextInt(12, 22).toByte()
                                            flameStyle[idx] = fStyle
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (rowAnyNonEmpty) {
                markRowNeighborhoodDirty(y)
                anyThermoRow = true
            } else if (rowAnyNonAmbTemp) {
                rowHasThermo[y] = true
                anyThermoRow = true
            } else {
                rowHasThermo[y] = false
            }
        }
        hasAnyActiveThermoRow = anyThermoRow
    }

    private fun isAbsorbableLiquid(id: Byte, cellTemp: Float): Boolean {
        if (id == MaterialType.LAVA.id || id == MaterialType.MOLTEN_METAL.id || id == MaterialType.MOLTEN_TIN.id) return false
        if (matPhaseOrd[id.toInt() and 0x7F] != PhaseState.LIQUID.ordinal) return false
        return cellTemp < 140f
    }

    private fun xEdgeCool(x: Int, w: Int): Boolean = x < w / 4 || x > 3 * w / 4

    /**
     * Checks 3x3 neighborhood around (x, y) to craft sandbox powder combinations naturally when base powders blend.
     */
    private fun tryCraftPowderAt(x: Int, y: Int, idx: Int, matId: Byte): Boolean {
        var hasOx = matId == MaterialType.OXIDISER_SALT.id
        var hasCharcoal = matId == MaterialType.CHARCOAL_DUST.id
        var hasSulfur = matId == MaterialType.SULFUR_POWDER.id
        var hasAl = matId == MaterialType.ALUMINUM_DUST.id
        var hasMg = matId == MaterialType.MAGNESIUM_GRAIN.id
        var hasFeOx = matId == MaterialType.IRON_OXIDE.id
        var hasSand = matId == MaterialType.SAND.id
        var hasCopper = matId == MaterialType.COPPER_SALT.id
        var hasStrontium = matId == MaterialType.STRONTIUM_SALT.id
        var hasTi = matId == MaterialType.TITANIUM_POWDER.id
        var hasFe = matId == MaterialType.IRON_FILINGS.id

        val w = width
        val h = height
        for (dy in -1..1) {
            val ny = y + dy
            if (ny !in 0 until h) continue
            val row = ny * w
            for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = x + dx
                if (nx !in 0 until w) continue
                val nIdx = row + nx
                if (noCraftMask[nIdx]) continue
                when (types[nIdx]) {
                    MaterialType.OXIDISER_SALT.id -> hasOx = true
                    MaterialType.CHARCOAL_DUST.id -> hasCharcoal = true
                    MaterialType.SULFUR_POWDER.id -> hasSulfur = true
                    MaterialType.ALUMINUM_DUST.id -> hasAl = true
                    MaterialType.MAGNESIUM_GRAIN.id -> hasMg = true
                    MaterialType.IRON_OXIDE.id -> hasFeOx = true
                    MaterialType.SAND.id -> hasSand = true
                    MaterialType.COPPER_SALT.id -> hasCopper = true
                    MaterialType.STRONTIUM_SALT.id -> hasStrontium = true
                    MaterialType.TITANIUM_POWDER.id -> hasTi = true
                    MaterialType.IRON_FILINGS.id -> hasFe = true
                    else -> Unit
                }
            }
        }

        val crafted: MaterialType? = when {
            hasOx && hasStrontium && hasMg && (matId == MaterialType.OXIDISER_SALT.id || matId == MaterialType.STRONTIUM_SALT.id || matId == MaterialType.MAGNESIUM_GRAIN.id) ->
                MaterialType.CRIMSON_FLARE_DUST
            hasOx && hasTi && hasAl && (matId == MaterialType.OXIDISER_SALT.id || matId == MaterialType.TITANIUM_POWDER.id || matId == MaterialType.ALUMINUM_DUST.id) ->
                MaterialType.WHITE_FOUNTAIN_DUST
            hasOx && hasFe && hasCharcoal && (matId == MaterialType.OXIDISER_SALT.id || matId == MaterialType.IRON_FILINGS.id || matId == MaterialType.CHARCOAL_DUST.id) ->
                MaterialType.DRAGON_BREATH_DUST
            hasOx && hasAl && hasMg && (matId == MaterialType.OXIDISER_SALT.id || matId == MaterialType.ALUMINUM_DUST.id || matId == MaterialType.MAGNESIUM_GRAIN.id || (hasCopper && matId == MaterialType.COPPER_SALT.id)) ->
                MaterialType.SPARKLER_DUST
            hasOx && hasSulfur && hasCharcoal && hasSand && (matId == MaterialType.OXIDISER_SALT.id || matId == MaterialType.SULFUR_POWDER.id || matId == MaterialType.CHARCOAL_DUST.id || matId == MaterialType.SAND.id) ->
                MaterialType.SMOKE_FLARE
            hasOx && hasSulfur && hasCharcoal && (matId == MaterialType.OXIDISER_SALT.id || matId == MaterialType.SULFUR_POWDER.id || matId == MaterialType.CHARCOAL_DUST.id) ->
                MaterialType.BLAST_POWDER
            hasFeOx && (hasAl || hasTi) && (matId == MaterialType.IRON_OXIDE.id || matId == MaterialType.ALUMINUM_DUST.id || matId == MaterialType.TITANIUM_POWDER.id) ->
                MaterialType.THERMITE
            hasOx && hasMg && !hasAl && !hasStrontium && (matId == MaterialType.OXIDISER_SALT.id || matId == MaterialType.MAGNESIUM_GRAIN.id) ->
                MaterialType.FLASH_POWDER
            else -> null
        }

        if (crafted != null) {
            types[idx] = crafted.id
            life[idx] = 100
            fuelRemainder[idx] = 100f
            flameStyle[idx] = crafted.effectiveFlameColorStyle()
            return true
        }
        return false
    }

    private fun stepAcidNeighborReaction(
        acidX: Int,
        acidY: Int,
        acidIdx: Int,
        acidId: Byte,
        acidTemp: Float,
        nx: Int,
        ny: Int,
        nIdx: Int,
        nId: Byte,
        upDx: Int,
        upDy: Int
    ): Float {
        if (nId == MaterialType.EMPTY.id || nId == acidId ||
            nId == MaterialType.INDESTRUCTIBLE.id || nId == MaterialType.SOLID_GOLD.id ||
            nId == MaterialType.GLASS.id || nId == MaterialType.CERAMIC.id ||
            nId == MaterialType.OBSIDIAN.id || nId == MaterialType.LEAD.id ||
            nId == MaterialType.VULCANIZED_RUBBER.id || nId == MaterialType.SOLID_TITANIUM.id ||
            nId == MaterialType.TITANIUM_POWDER.id || nId == MaterialType.TAP.id
        ) {
            return acidTemp
        }

        val w = width
        val h = height
        var updatedTemp = acidTemp

        // 1. Sulfuric acid exothermic dilution with Water / Heavy Brine
        if (acidId == MaterialType.SULFURIC_ACID.id && (nId == MaterialType.WATER.id || nId == MaterialType.HEAVY_BRINE.id)) {
            if (updatedTemp < 120f) {
                updatedTemp = min(135f, updatedTemp + 4.5f)
                temps[nIdx] = min(135f, temps[nIdx] + 4.5f)
                if (rng.nextFloat() < 0.08f) {
                    emitFizzParticle(nx, ny, upDx, upDy, 0xFFECFCCB.toInt())
                }
            }
            return updatedTemp
        }

        // 1b. Reactive Oxidising Acid Bath (Sulfuric or Nitric Acid + H2O2 Propellant)
        if ((acidId == MaterialType.SULFURIC_ACID.id || acidId == MaterialType.NITRIC_ACID.id) &&
            nId == MaterialType.PEROXIDE.id
        ) {
            val inAcidSafeVessel = isAdjacentToAcidSafeWall(acidX, acidY) || isAdjacentToAcidSafeWall(nx, ny)
            val targetCap = if (inAcidSafeVessel) 215f else 175f
            val heatStep = if (inAcidSafeVessel) 8.5f else 5.5f
            if (updatedTemp < targetCap) {
                updatedTemp = min(targetCap, updatedTemp + heatStep)
            }
            temps[nIdx] = max(temps[nIdx], min(targetCap, temps[nIdx] + heatStep))
            val fizzChance = if (inAcidSafeVessel) 0.24f else 0.14f
            if (rng.nextFloat() < fizzChance) {
                emitFizzParticle(nx, ny, upDx, upDy, 0xFF99F6E4.toInt())
                emitFizzParticle(acidX, acidY, upDx, upDy, 0xFFFFFFFF.toInt())
            }
            val ux = nx + upDx
            val uy = ny + upDy
            if (inAcidSafeVessel && updatedTemp >= 115f && ux in 0 until w && uy in 0 until h &&
                types[uy * w + ux] == MaterialType.EMPTY.id && rng.nextFloat() < 0.035f
            ) {
                val upIdx = uy * w + ux
                types[upIdx] = MaterialType.STEAM.id
                temps[upIdx] = min(195f, updatedTemp)
                life[upIdx] = rng.nextInt(14, 24).toByte()
                flameStyle[upIdx] = 9
            }
            return updatedTemp
        }

        // 2. Vigorous Chalk (CaCO3) effervescent fizzing across all 4 acids
        if (nId == MaterialType.CHALK.id) {
            val chalkRate = when (acidId) {
                MaterialType.HYDROCHLORIC_ACID.id -> 0.055f
                MaterialType.SULFURIC_ACID.id -> 0.036f
                MaterialType.NITRIC_ACID.id -> 0.032f
                else -> 0.028f // CITRIC_ACID
            }
            if (rng.nextFloat() < chalkRate) {
                val fizzColor = when (acidId) {
                    MaterialType.HYDROCHLORIC_ACID.id -> 0xFF99F6E4.toInt()
                    MaterialType.CITRIC_ACID.id -> 0xFFFEF08A.toInt()
                    MaterialType.NITRIC_ACID.id -> 0xFFFEF08A.toInt()
                    else -> 0xFFECFCCB.toInt()
                }
                emitFizzParticle(nx, ny, upDx, upDy, fizzColor)
                emitFizzParticle(acidX, acidY, upDx, upDy, 0xFFFFFFFF.toInt())
                types[nIdx] = if (rng.nextFloat() < 0.55f) MaterialType.SMOKE.id else MaterialType.EMPTY.id
                if (types[nIdx] == MaterialType.SMOKE.id) {
                    temps[nIdx] = updatedTemp + 18f
                    life[nIdx] = rng.nextInt(10, 18).toByte()
                    vx[nIdx] = upDx * 0.4f + (rng.nextFloat() - 0.5f) * 0.35f
                    vy[nIdx] = upDy * 0.45f
                } else {
                    temps[nIdx] = ambientTempC
                    life[nIdx] = 0
                }
                burning[nIdx] = false
                fuelRemainder[nIdx] = 0f
                updatedTemp = min(180f, updatedTemp + 14f)
                if (rng.nextFloat() < 0.32f) {
                    types[acidIdx] = MaterialType.STEAM.id
                    temps[acidIdx] = updatedTemp + 8f
                    life[acidIdx] = rng.nextInt(10, 18).toByte()
                    flameStyle[acidIdx] = 9
                }
            }
            return updatedTemp
        }

        // 3. Organic dehydration charring & Reactive Oxidising Acid Bath breakdown
        val hasPeroxideBoost = isAdjacentToMaterial(acidX, acidY, MaterialType.PEROXIDE.id) ||
            isAdjacentToMaterial(nx, ny, MaterialType.PEROXIDE.id)
        val isReactiveBath = hasPeroxideBoost || updatedTemp >= 85f
        val isPrimaryOrganic = nId == MaterialType.PLANK.id || nId == MaterialType.PARAFFIN_WAX.id ||
            nId == MaterialType.WOOD_DUST.id || nId == MaterialType.TREE_SAP.id ||
            nId == MaterialType.SOLID_COAL.id || nId == MaterialType.HONEY.id ||
            nId == MaterialType.SOIL.id
        val isCarbonResidue = nId == MaterialType.CHARCOAL_DUST.id || nId == MaterialType.COAL_DUST.id
        val canChar = (acidId == MaterialType.SULFURIC_ACID.id && (isPrimaryOrganic || (isReactiveBath && isCarbonResidue))) ||
            (acidId == MaterialType.NITRIC_ACID.id && hasPeroxideBoost && (isPrimaryOrganic || isCarbonResidue))
        if (canChar) {
            val charRate = when {
                isReactiveBath && isPrimaryOrganic -> 0.24f
                isReactiveBath && isCarbonResidue -> 0.16f
                else -> 0.055f
            }
            if (rng.nextFloat() < charRate) {
                if (isReactiveBath && (isCarbonResidue || rng.nextFloat() < 0.35f)) {
                    types[nIdx] = if (rng.nextFloat() < 0.65f) MaterialType.SMOKE.id else MaterialType.EMPTY.id
                    temps[nIdx] = if (types[nIdx] == MaterialType.SMOKE.id) 165f else ambientTempC
                    life[nIdx] = if (types[nIdx] == MaterialType.SMOKE.id) rng.nextInt(14, 24).toByte() else 0
                } else {
                    types[nIdx] = MaterialType.CHARCOAL_DUST.id
                    temps[nIdx] = if (isReactiveBath) 175f else 145f
                    life[nIdx] = 100
                    fuelRemainder[nIdx] = 100f
                }
                burning[nIdx] = false
                updatedTemp = min(240f, updatedTemp + if (isReactiveBath) 38f else 28f)
                emitFizzParticle(nx, ny, upDx, upDy, if (isReactiveBath) 0xFF99F6E4.toInt() else 0xFFFDBA74.toInt())
                val sx = nx + upDx
                val sy = ny + upDy
                if (sx in 0 until w && sy in 0 until h && types[sy * w + sx] == MaterialType.EMPTY.id) {
                    val sIdx = sy * w + sx
                    types[sIdx] = MaterialType.SMOKE.id
                    temps[sIdx] = if (isReactiveBath) 155f else 135f
                    life[sIdx] = 18
                }
            }
            return updatedTemp
        }

        // 4. Differentiated Metal & Stone corrosion rates
        val isReactiveMetal = nId == MaterialType.STEEL.id || nId == MaterialType.SOLID_ALUMINUM.id ||
            nId == MaterialType.SOLID_GALLIUM.id || nId == MaterialType.LIQUID_GALLIUM.id ||
            nId == MaterialType.TIN.id || nId == MaterialType.MOLTEN_TIN.id ||
            nId == MaterialType.IRON_FILINGS.id || nId == MaterialType.ALUMINUM_DUST.id ||
            nId == MaterialType.MAGNESIUM_GRAIN.id
        val isCopper = nId == MaterialType.COPPER_WALL.id || nId == MaterialType.COPPER_SALT.id
        val isStone = nId == MaterialType.BASALT.id || nId == MaterialType.CONCRETE.id || nId == MaterialType.BRICK.id

        val rate = when (acidId) {
            MaterialType.HYDROCHLORIC_ACID.id -> when {
                nId == MaterialType.SOLID_ALUMINUM.id || nId == MaterialType.ALUMINUM_DUST.id || nId == MaterialType.MAGNESIUM_GRAIN.id -> 0.058f
                isReactiveMetal -> 0.028f
                isCopper || nId == MaterialType.CONCRETE.id -> 0.004f
                else -> 0f
            }
            MaterialType.NITRIC_ACID.id -> when {
                isCopper -> 0.014f
                isReactiveMetal -> 0.007f
                nId == MaterialType.BASALT.id || nId == MaterialType.BRICK.id -> 0.005f
                nId == MaterialType.CONCRETE.id -> 0.0025f
                else -> 0f
            }
            MaterialType.SULFURIC_ACID.id -> when {
                isReactiveMetal || isStone -> 0.0085f
                isCopper -> 0.003f
                else -> 0f
            }
            MaterialType.CITRIC_ACID.id -> when {
                nId == MaterialType.MAGNESIUM_GRAIN.id || nId == MaterialType.ALUMINUM_DUST.id || nId == MaterialType.SOLID_ALUMINUM.id -> 0.0010f
                isReactiveMetal -> 0.0007f
                else -> 0f
            }
            else -> 0f
        }

        if (rate > 0f && rng.nextFloat() < rate) {
            val heatGain = when (acidId) {
                MaterialType.HYDROCHLORIC_ACID.id -> 32f
                MaterialType.CITRIC_ACID.id -> 10f
                else -> 36f
            }
            val fizzColor = when (acidId) {
                MaterialType.HYDROCHLORIC_ACID.id -> 0xFF99F6E4.toInt()
                MaterialType.CITRIC_ACID.id -> 0xFFFEF08A.toInt()
                MaterialType.NITRIC_ACID.id -> 0xFFFB923C.toInt()
                else -> 0xFFA3E635.toInt()
            }
            emitFizzParticle(nx, ny, upDx, upDy, fizzColor)
            types[nIdx] = MaterialType.SMOKE.id
            temps[nIdx] = min(220f, updatedTemp + heatGain)
            life[nIdx] = if (acidId == MaterialType.CITRIC_ACID.id) 14 else 22
            burning[nIdx] = false
            fuelRemainder[nIdx] = 0f
            updatedTemp = min(240f, updatedTemp + heatGain)
            if (acidId == MaterialType.HYDROCHLORIC_ACID.id && rng.nextFloat() < 0.28f) {
                emitFizzParticle(acidX, acidY, upDx, upDy, 0xFFFFFFFF.toInt())
            }
        }
        return updatedTemp
    }

    private fun isAdjacentToAcidSafeWall(x: Int, y: Int): Boolean {
        val w = width
        val h = height
        for (dir in 0..3) {
            val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
            val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
            if (nx !in 0 until w || ny !in 0 until h) continue
            val t = types[ny * w + nx]
            if (t == MaterialType.GLASS.id || t == MaterialType.CERAMIC.id ||
                t == MaterialType.SOLID_GOLD.id || t == MaterialType.SOLID_TITANIUM.id ||
                t == MaterialType.OBSIDIAN.id || t == MaterialType.INDESTRUCTIBLE.id
            ) {
                return true
            }
        }
        return false
    }

    private fun isAdjacentToMaterial(x: Int, y: Int, targetId: Byte): Boolean {
        val w = width
        val h = height
        if (x > 0 && types[y * w + (x - 1)] == targetId) return true
        if (x + 1 < w && types[y * w + (x + 1)] == targetId) return true
        if (y > 0 && types[(y - 1) * w + x] == targetId) return true
        if (y + 1 < h && types[(y + 1) * w + x] == targetId) return true
        return false
    }

    private fun emitFizzParticle(gx: Int, gy: Int, upDx: Int, upDy: Int, colorArgb: Int) {
        val count = if (rng.nextFloat() < 0.45f) 2 else 1
        for (k in 0 until count) {
            spawnFxParticle(
                gx = gx + 0.5f + (rng.nextFloat() - 0.5f) * 0.5f,
                gy = gy + 0.5f + (rng.nextFloat() - 0.5f) * 0.5f,
                vfx = upDx * (0.28f + rng.nextFloat() * 0.22f) + (rng.nextFloat() - 0.5f) * 0.36f,
                vfy = upDy * (0.28f + rng.nextFloat() * 0.22f) + (rng.nextFloat() - 0.5f) * 0.36f,
                maxLifeTicks = rng.nextInt(10, 20).toFloat(),
                colorArgb = colorArgb,
                kind = FX_KIND_FIZZ
            )
        }
    }

    private fun spawnFxParticle(
        gx: Float,
        gy: Float,
        vfx: Float,
        vfy: Float,
        maxLifeTicks: Float,
        colorArgb: Int,
        kind: Byte
    ) {
        val slot = fxCursor
        fxCursor = (slot + 1) % MAX_FX_PARTICLES
        fxX[slot] = gx
        fxY[slot] = gy
        fxVx[slot] = vfx
        fxVy[slot] = vfy
        fxLife[slot] = maxLifeTicks
        fxMaxLife[slot] = maxLifeTicks.coerceAtLeast(1f)
        fxColor[slot] = colorArgb
        fxKind[slot] = kind
    }

    private fun stepFxParticles() {
        val gMag = sqrt(gravityX * gravityX + gravityY * gravityY)
        val gNx = if (gMag >= 0.08f) gravityX / gMag else 0f
        val gNy = if (gMag >= 0.08f) gravityY / gMag else 1f
        val maxW = width - 0.2f
        val maxH = height - 0.2f
        var alive = 0
        for (i in 0 until MAX_FX_PARTICLES) {
            val l = fxLife[i]
            if (l <= 0f) continue
            val nextL = l - 1f
            fxLife[i] = nextL
            if (nextL <= 0f) continue
            alive++
            when (fxKind[i]) {
                FX_KIND_FIZZ -> {
                    val wobble = (((tickCounter + i) and 3) - 1.5f) * 0.025f
                    fxVx[i] = (fxVx[i] * 0.92f - gNx * 0.06f + (-gNy) * wobble).coerceIn(-1.5f, 1.5f)
                    fxVy[i] = (fxVy[i] * 0.92f - gNy * 0.06f + gNx * wobble).coerceIn(-1.5f, 1.5f)
                }
                FX_KIND_EMBER -> {
                    fxVx[i] = (fxVx[i] * 0.93f - gNx * 0.03f).coerceIn(-2.0f, 2.0f)
                    fxVy[i] = (fxVy[i] * 0.93f - gNy * 0.03f).coerceIn(-2.0f, 2.0f)
                }
                FX_KIND_SPLASH -> {
                    fxVx[i] = (fxVx[i] * 0.96f + gNx * 0.12f * gravityScale).coerceIn(-2.5f, 2.5f)
                    fxVy[i] = (fxVy[i] * 0.96f + gNy * 0.12f * gravityScale).coerceIn(-2.5f, 2.5f)
                }
                else -> {
                    fxVx[i] *= 0.90f
                    fxVy[i] *= 0.90f
                }
            }
            val nx = fxX[i] + fxVx[i]
            val ny = fxY[i] + fxVy[i]
            if (nx < 0.2f || nx > maxW) fxVx[i] = -fxVx[i] * 0.4f
            if (ny < 0.2f || ny > maxH) fxVy[i] = -fxVy[i] * 0.4f
            fxX[i] = nx.coerceIn(0.2f, maxW)
            fxY[i] = ny.coerceIn(0.2f, maxH)
        }
        activeFxParticleCount = alive
    }

    private fun emitPowderSmoke(
        x: Int,
        y: Int,
        upDx: Int,
        upDy: Int,
        perpX: Int,
        perpY: Int,
        smokeTemp: Float
    ) {
        val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, width - 1)
        val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, height - 1)
        val sIdx = sy * width + sx
        if (types[sIdx] == MaterialType.EMPTY.id) {
            types[sIdx] = MaterialType.SMOKE.id
            temps[sIdx] = smokeTemp
            life[sIdx] = rng.nextInt(14, 24).toByte()
            vx[sIdx] = upDx * 0.78f + perpX * (rng.nextFloat() - 0.5f) * 0.45f
            vy[sIdx] = upDy * 0.78f + perpY * (rng.nextFloat() - 0.5f) * 0.45f
        }
    }

    private fun emitRadiationParticle(x: Int, y: Int, style: Byte, tempC: Float) {
        val start = rng.nextInt(8)
        for (k in 0 until 8) {
            val dir = (start + k) and 7
            val dx = when (dir) {
                0, 6, 7 -> -1
                2, 3, 4 -> 1
                else -> 0
            }
            val dy = when (dir) {
                0, 1, 2 -> -1
                4, 5, 6 -> 1
                else -> 0
            }
            val sx = x + dx
            val sy = y + dy
            if (sx in 0 until width && sy in 0 until height) {
                val sIdx = sy * width + sx
                val sId = types[sIdx]
                if (sId == MaterialType.EMPTY.id || sId == MaterialType.SMOKE.id || sId == MaterialType.STEAM.id) {
                    types[sIdx] = MaterialType.RAD_PARTICLE.id
                    temps[sIdx] = tempC
                    life[sIdx] = rng.nextInt(28, 52).toByte()
                    flameStyle[sIdx] = style
                    burning[sIdx] = false
                    noCraftMask[sIdx] = false
                    fuelRemainder[sIdx] = 0f
                    val speed = 2.0f + rng.nextFloat() * 1.1f
                    val norm = if (dx != 0 && dy != 0) 0.7071f else 1f
                    vx[sIdx] = (dx * norm * speed + (rng.nextFloat() - 0.5f) * 0.35f).coerceIn(-3.4f, 3.4f)
                    vy[sIdx] = (dy * norm * speed + (rng.nextFloat() - 0.5f) * 0.35f).coerceIn(-3.4f, 3.4f)
                    fracX[sIdx] = 0f
                    fracY[sIdx] = 0f
                    stampedTick[sIdx] = tickCounter
                    return
                }
            }
        }
    }

    private fun emitRadiationSpark(x: Int, y: Int, style: Byte, tempC: Float) {
        val start = rng.nextInt(8)
        for (k in 0 until 8) {
            val dir = (start + k) and 7
            val dx = when (dir) {
                0, 6, 7 -> -1
                2, 3, 4 -> 1
                else -> 0
            }
            val dy = when (dir) {
                0, 1, 2 -> -1
                4, 5, 6 -> 1
                else -> 0
            }
            val sx = x + dx
            val sy = y + dy
            if (sx in 0 until width && sy in 0 until height) {
                val sIdx = sy * width + sx
                if (types[sIdx] == MaterialType.EMPTY.id) {
                    spawnSparkCell(
                        idx = sIdx,
                        initVx = (rng.nextFloat() - 0.5f) * 3.0f,
                        initVy = (rng.nextFloat() - 0.65f) * 2.6f,
                        style = style,
                        tempC = tempC
                    )
                    return
                }
            }
        }
    }

    private fun emitSparklerFountain(
        x: Int,
        y: Int,
        copperTint: Boolean,
        upDx: Int,
        upDy: Int,
        perpX: Int,
        perpY: Int
    ) {
        val w = width
        val h = height
        val bursts = if (rng.nextFloat() < 0.7f) 2 else 1
        for (b in 0 until bursts) {
            val stepOut = rng.nextInt(1, 3)
            val sideStep = rng.nextInt(-1, 2)
            val sx = (x + upDx * stepOut + perpX * sideStep).coerceIn(0, w - 1)
            val sy = (y + upDy * stepOut + perpY * sideStep).coerceIn(0, h - 1)
            val sIdx = sy * w + sx
            if (types[sIdx] == MaterialType.EMPTY.id || types[sIdx] == MaterialType.SMOKE.id) {
                val style = if (copperTint) {
                    if (rng.nextBoolean()) 8.toByte() else 1.toByte()
                } else {
                    when (rng.nextInt(6)) {
                        0 -> 0.toByte() // Gold
                        1 -> 1.toByte() // Cyan
                        2 -> 2.toByte() // Magenta
                        3 -> 3.toByte() // White-blue
                        4 -> 5.toByte() // Emerald
                        else -> 6.toByte() // Ruby/Yellow
                    }
                }
                val thrust = 1.6f + rng.nextFloat() * 1.9f
                val spread = (rng.nextFloat() - 0.5f) * 3.2f
                val fountainVx = upDx * thrust + perpX * spread
                val fountainVy = upDy * thrust + perpY * spread
                spawnSparkCell(sIdx, fountainVx, fountainVy, style, 1750f)
            }
        }
    }

    private fun triggerShockwave(cx: Int, cy: Int, centerIdx: Int, radius: Int, force: Float, isFlash: Boolean) {
        val w = width
        val h = height
        val peakTemp = if (isFlash) 2550f else 2150f

        // Replace detonating grain with Fire or Spark
        if (rng.nextFloat() < 0.55f) {
            spawnSparkCell(
                idx = centerIdx,
                initVx = (rng.nextFloat() - 0.5f) * force * 1.4f,
                initVy = -1.0f - rng.nextFloat() * force,
                style = if (isFlash) 7 else 6,
                tempC = peakTemp
            )
        } else {
            types[centerIdx] = MaterialType.FIRE.id
            temps[centerIdx] = peakTemp * 0.85f
            life[centerIdx] = rng.nextInt(12, 22).toByte()
            flameStyle[centerIdx] = if (isFlash) 7 else 6
            vx[centerIdx] = (rng.nextFloat() - 0.5f) * 1.8f
            vy[centerIdx] = -1.4f
        }

        if (shockwavesThisTick >= 24) return
        shockwavesThisTick++

        val rSq = radius * radius
        val emptyId = MaterialType.EMPTY.id
        val solidOrd = PhaseState.SOLID.ordinal
        for (dy in -radius..radius) {
            val ny = cy + dy
            if (ny !in 0 until h) continue
            markRowNeighborhoodDirty(ny)
            val row = ny * w
            for (dx in -radius..radius) {
                if (dx == 0 && dy == 0) continue
                val dSq = dx * dx + dy * dy
                if (dSq > rSq) continue
                val nx = cx + dx
                if (nx !in 0 until w) continue
                val nIdx = row + nx

                val nId = types[nIdx]
                val nPhaseO = matPhaseOrd[nId.toInt() and 0x7F]
                val dist = sqrt(dSq.toFloat()).coerceAtLeast(1f)
                val falloff = (1f - (dist / (radius + 1f))).coerceIn(0.15f, 1f)

                if (nId == emptyId && dist <= 2.4f && rng.nextFloat() < 0.48f) {
                    if (rng.nextFloat() < 0.55f) {
                        spawnSparkCell(
                            idx = nIdx,
                            initVx = (dx / dist) * force * 1.3f,
                            initVy = (dy / dist) * force * 1.3f - 0.6f,
                            style = if (isFlash) 7 else (if (rng.nextBoolean()) 0 else 6),
                            tempC = peakTemp * 0.9f
                        )
                    } else {
                        types[nIdx] = MaterialType.FIRE.id
                        temps[nIdx] = peakTemp * 0.72f
                        life[nIdx] = rng.nextInt(10, 18).toByte()
                        flameStyle[nIdx] = if (isFlash) 7 else 6
                    }
                    continue
                } else if (nId == emptyId && dist > 2.4f && rng.nextFloat() < 0.22f) {
                    types[nIdx] = MaterialType.SMOKE.id
                    temps[nIdx] = 210f
                    life[nIdx] = rng.nextInt(16, 26).toByte()
                    vx[nIdx] = (dx / dist) * force * 0.45f
                    vy[nIdx] = (dy / dist) * force * 0.45f - 0.4f
                    continue
                }

                if (nId != emptyId && nPhaseO != solidOrd) {
                    val pushX = (dx / dist) * force * falloff
                    val pushY = (dy / dist) * force * falloff - 0.55f * falloff
                    vx[nIdx] = (vx[nIdx] + pushX).coerceIn(-3.6f, 3.6f)
                    vy[nIdx] = (vy[nIdx] + pushY).coerceIn(-3.6f, 3.6f)
                    temps[nIdx] = min(3000f, temps[nIdx] + 240f * falloff)

                    // Chain-propagate ignition to adjacent Alkali metals and dry reactive powders
                    val isNaKMelt = nId == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(nIdx).let {
                        it == MaterialType.SOLID_SODIUM.id || it == MaterialType.SOLID_POTASSIUM.id || it == MaterialType.SODIUM.id
                    }
                    if (!burning[nIdx] && (nId == MaterialType.BLAST_POWDER.id || nId == MaterialType.FLASH_POWDER.id ||
                            nId == MaterialType.SPARKLER_DUST.id || (dist <= 2.8f && (nId == MaterialType.SODIUM.id || isNaKMelt)))
                    ) {
                        burning[nIdx] = true
                        if (fuelRemainder[nIdx] <= 0f) fuelRemainder[nIdx] = 100f
                    }
                } else if (dist <= 2.8f && (nId == MaterialType.SOLID_SODIUM.id || nId == MaterialType.SOLID_POTASSIUM.id)) {
                    temps[nIdx] = min(3000f, temps[nIdx] + 280f * falloff)
                    burning[nIdx] = true
                    if (fuelRemainder[nIdx] <= 0f) fuelRemainder[nIdx] = 100f
                } else if (nId == MaterialType.EXPLODER.id && BlockConfigRegistry.exploderSensitivity >= 4) {
                    temps[nIdx] = min(3000f, temps[nIdx] + 220f * falloff)
                    if (dist <= 3.2f) burning[nIdx] = true
                }
            }
        }
    }

    private fun triggerExploderBlast(cx: Int, cy: Int, centerIdx: Int) {
        val power = BlockConfigRegistry.exploderPower
        val sens = BlockConfigRegistry.exploderSensitivity
        val radius = BlockConfigRegistry.exploderRadiusCells(power)
        val force = BlockConfigRegistry.exploderForce(power)
        val peakTemp = BlockConfigRegistry.exploderPeakTempC(power)
        val triggerTemp = BlockConfigRegistry.exploderTriggerTempC(sens)

        val w = width
        val h = height

        if (rng.nextFloat() < 0.45f) {
            spawnSparkCell(
                idx = centerIdx,
                initVx = (rng.nextFloat() - 0.5f) * force * 1.4f,
                initVy = -1.2f - rng.nextFloat() * min(force, 2.4f),
                style = 6,
                tempC = peakTemp
            )
        } else {
            types[centerIdx] = MaterialType.FIRE.id
            temps[centerIdx] = peakTemp * 0.90f
            life[centerIdx] = rng.nextInt(16, 30).toByte()
            flameStyle[centerIdx] = if (power >= 8) 7 else 6
            vx[centerIdx] = (rng.nextFloat() - 0.5f) * 2.2f
            vy[centerIdx] = -1.6f
        }

        if (shockwavesThisTick >= 28) return
        shockwavesThisTick++

        val rSq = radius * radius
        val emptyId = MaterialType.EMPTY.id
        val solidOrd = PhaseState.SOLID.ordinal
        for (dy in -radius..radius) {
            val ny = cy + dy
            if (ny !in 0 until h) continue
            markRowNeighborhoodDirty(ny)
            val row = ny * w
            for (dx in -radius..radius) {
                if (dx == 0 && dy == 0) continue
                val dSq = dx * dx + dy * dy
                if (dSq > rSq) continue
                val nx = cx + dx
                if (nx !in 0 until w) continue
                val nIdx = row + nx

                val nId = types[nIdx]
                if (nId == MaterialType.INDESTRUCTIBLE.id || nId == MaterialType.TAP.id) continue

                val nIdInt = nId.toInt() and 0x7F
                val nPhaseO = matPhaseOrd[nIdInt]
                val dist = sqrt(dSq.toFloat()).coerceAtLeast(1f)
                val falloff = (1f - (dist / (radius + 1f))).coerceIn(0.15f, 1f)

                if (nId == MaterialType.EXPLODER.id) {
                    temps[nIdx] = max(temps[nIdx] + 280f * falloff, triggerTemp + 35f)
                    burning[nIdx] = true
                    continue
                }

                if (nId == emptyId && dist <= max(2.5f, radius * 0.58f) && rng.nextFloat() < (0.35f + power * 0.04f)) {
                    if (rng.nextFloat() < 0.50f) {
                        spawnSparkCell(
                            idx = nIdx,
                            initVx = (dx / dist) * min(3.4f, force * 0.95f),
                            initVy = (dy / dist) * min(3.4f, force * 0.95f) - 0.5f,
                            style = if (power >= 8) 7 else 6,
                            tempC = peakTemp * 0.85f
                        )
                    } else {
                        types[nIdx] = MaterialType.FIRE.id
                        temps[nIdx] = peakTemp * 0.72f
                        life[nIdx] = rng.nextInt(12, 24).toByte()
                        flameStyle[nIdx] = 6
                    }
                    continue
                }

                if (nPhaseO == solidOrd) {
                    val shattered = when (nId) {
                        MaterialType.ICE.id, MaterialType.DRY_ICE.id, MaterialType.GLASS.id,
                        MaterialType.PLANK.id, MaterialType.PARAFFIN_WAX.id, MaterialType.SOLID_GALLIUM.id ->
                            power >= 2 && dist <= radius * 0.85f
                        MaterialType.SOLID_SODIUM.id, MaterialType.SOLID_POTASSIUM.id, MaterialType.SOLID_COAL.id ->
                            power >= 3 && dist <= radius * 0.65f
                        MaterialType.BRICK.id, MaterialType.CONCRETE.id, MaterialType.BASALT.id, MaterialType.VULCANIZED_RUBBER.id ->
                            power >= 5 && dist <= radius * (0.30f + (power - 4) * 0.08f)
                        MaterialType.SOLID_ALUMINUM.id ->
                            power >= 6 && dist <= radius * (0.28f + (power - 5) * 0.08f)
                        MaterialType.STEEL.id, MaterialType.COPPER_WALL.id, MaterialType.CERAMIC.id,
                        MaterialType.OBSIDIAN.id, MaterialType.LEAD.id, MaterialType.TORCH.id,
                        MaterialType.SOLID_GOLD.id, MaterialType.SOLID_TITANIUM.id ->
                            power >= 8 && dist <= radius * (0.22f + (power - 7) * 0.08f)
                        else -> false
                    }
                    if (shattered) {
                        burning[nIdx] = false
                        fuelRemainder[nIdx] = 0f
                        when (nId) {
                            MaterialType.ICE.id -> {
                                types[nIdx] = MaterialType.WATER.id
                                temps[nIdx] = 28f
                                life[nIdx] = 100
                            }
                            MaterialType.DRY_ICE.id -> {
                                types[nIdx] = MaterialType.CRYO_MIST.id
                                temps[nIdx] = -78f
                                life[nIdx] = rng.nextInt(30, 50).toByte()
                            }
                            MaterialType.SOLID_GALLIUM.id -> {
                                types[nIdx] = MaterialType.LIQUID_GALLIUM.id
                                temps[nIdx] = 36f
                                life[nIdx] = 100
                            }
                            MaterialType.PLANK.id, MaterialType.PARAFFIN_WAX.id -> {
                                types[nIdx] = if (rng.nextFloat() < 0.6f) MaterialType.FIRE.id else MaterialType.SMOKE.id
                                temps[nIdx] = 650f
                                life[nIdx] = rng.nextInt(14, 24).toByte()
                                flameStyle[nIdx] = 0
                            }
                            MaterialType.SOLID_COAL.id -> {
                                types[nIdx] = if (rng.nextFloat() < 0.5f) MaterialType.COAL_DUST.id else MaterialType.SMOKE.id
                                temps[nIdx] = 520f
                                life[nIdx] = rng.nextInt(18, 30).toByte()
                            }
                            MaterialType.SOLID_SODIUM.id, MaterialType.SOLID_POTASSIUM.id -> {
                                types[nIdx] = MaterialType.FIRE.id
                                temps[nIdx] = 1150f
                                life[nIdx] = rng.nextInt(14, 22).toByte()
                                flameStyle[nIdx] = if (nId == MaterialType.SOLID_POTASSIUM.id) 2 else 6
                            }
                            MaterialType.BRICK.id, MaterialType.CONCRETE.id, MaterialType.GLASS.id -> {
                                types[nIdx] = if (rng.nextFloat() < 0.45f) MaterialType.SAND.id else MaterialType.SMOKE.id
                                temps[nIdx] = 420f
                                life[nIdx] = rng.nextInt(18, 32).toByte()
                            }
                            else -> {
                                types[nIdx] = MaterialType.FIRE.id
                                temps[nIdx] = 950f
                                life[nIdx] = rng.nextInt(12, 22).toByte()
                                flameStyle[nIdx] = 6
                            }
                        }
                        vx[nIdx] = ((dx / dist) * min(3.4f, force * 0.85f)).coerceIn(-3.6f, 3.6f)
                        vy[nIdx] = ((dy / dist) * min(3.4f, force * 0.85f) - 0.6f).coerceIn(-3.6f, 3.6f)
                    } else {
                        temps[nIdx] = min(3000f, temps[nIdx] + (160f + power * 35f) * falloff)
                    }
                } else if (nId != emptyId) {
                    val pushX = (dx / dist) * force * falloff
                    val pushY = (dy / dist) * force * falloff - 0.65f * falloff
                    vx[nIdx] = (vx[nIdx] + pushX).coerceIn(-3.6f, 3.6f)
                    vy[nIdx] = (vy[nIdx] + pushY).coerceIn(-3.6f, 3.6f)
                    temps[nIdx] = min(3000f, temps[nIdx] + (200f + power * 45f) * falloff)
                    if (!burning[nIdx] && matHasFlash[nIdInt] && matBurnRate[nIdInt] > 0f) {
                        burning[nIdx] = true
                        if (fuelRemainder[nIdx] <= 0f) fuelRemainder[nIdx] = 100f
                    }
                }
            }
        }
    }

    private fun igniteToPlume(idx: Int, peakTemp: Float) {
        types[idx] = MaterialType.ROCKET_PLUME.id
        temps[idx] = peakTemp
        life[idx] = rng.nextInt(12, 24).toByte()
        burning[idx] = false
        flameStyle[idx] = 3
        fuelRemainder[idx] = 0f
    }

    private fun stepFluidKinematics() {
        val gx = gravityX * abs(gravityScale)
        val gy = gravityY * abs(gravityScale)
        val gravMag = abs(gx) + abs(gy)

        if (gravMag < 0.08f) {
            stepZeroG()
            return
        }

        val w = width
        val h = height
        val emptyId = MaterialType.EMPTY.id
        val solidOrd = PhaseState.SOLID.ordinal
        val liqOrd = PhaseState.LIQUID.ordinal
        val powOrd = PhaseState.POWDER.ordinal
        val gasOrd = PhaseState.GAS.ordinal

        val scanVerticalDown = gy >= 0f
        val scanHorizontalRight = gx >= 0f

        val calmDown = abs(gx) <= 0.05f && gy >= 0.85f
        val yRange = if (scanVerticalDown) (h - 1 downTo 0) else (0 until h)
        var sawLiquid = false
        rowHasLiquid.fill(false)
        for (y in yRange) {
            if (!rowHasMover[y]) continue
            val alternate = ((y + tickCounter) and 1) == 0
            val xRange = if (abs(gx) > 0.35f) {
                if (scanHorizontalRight) (w - 1 downTo 0) else (0 until w)
            } else {
                if (alternate) (0 until w) else (w - 1 downTo 0)
            }

            for (x in xRange) {
                val idx = y * w + x
                if (stampedTick[idx] == tickCounter) continue
                val matId = types[idx]
                if (matId == emptyId) continue
                val phaseO = matPhaseOrd[matId.toInt() and 0x7F]
                if (phaseO == solidOrd) continue

                when (phaseO) {
                    liqOrd -> {
                        sawLiquid = true
                        rowHasLiquid[y] = true
                        if (calmDown && x in 1 until w - 1 && y >= 1 &&
                            abs(vx[idx]) < 0.06f && abs(vy[idx]) < 0.06f && !burning[idx]
                        ) {
                            val upIdx = idx - w
                            val ltIdx = idx - 1
                            val rtIdx = idx + 1
                            val uId = types[upIdx]
                            val lId = types[ltIdx]
                            val rId = types[rtIdx]
                            val uPhase = matPhaseOrd[uId.toInt() and 0x7F]
                            val lPhase = matPhaseOrd[lId.toInt() and 0x7F]
                            val rPhase = matPhaseOrd[rId.toInt() and 0x7F]

                            val bottomSupported: Boolean
                            val diagSupported: Boolean
                            if (y == h - 1) {
                                bottomSupported = true
                                diagSupported = true
                            } else {
                                val belowIdx = idx + w
                                val bId = types[belowIdx]
                                val bPhase = matPhaseOrd[bId.toInt() and 0x7F]
                                val dlPhase = matPhaseOrd[types[belowIdx - 1].toInt() and 0x7F]
                                val drPhase = matPhaseOrd[types[belowIdx + 1].toInt() and 0x7F]
                                bottomSupported = (bPhase == solidOrd || (bPhase == liqOrd && !burning[belowIdx] &&
                                    bId != MaterialType.MOLTEN_METAL.id && matId != MaterialType.MOLTEN_METAL.id &&
                                    matDensity[bId.toInt() and 0x7F] >= matDensity[matId.toInt() and 0x7F] - 0.03f))
                                diagSupported = (dlPhase == solidOrd || dlPhase == powOrd || dlPhase == liqOrd) &&
                                    (drPhase == solidOrd || drPhase == powOrd || drPhase == liqOrd)
                            }

                            val surrounded = bottomSupported && diagSupported &&
                                (uPhase == liqOrd && !burning[upIdx]) &&
                                (lPhase == solidOrd || (lPhase == liqOrd && !burning[ltIdx])) &&
                                (rPhase == solidOrd || (rPhase == liqOrd && !burning[rtIdx]))

                            if (surrounded) {
                                vx[idx] = 0f
                                vy[idx] = 0f
                                fracX[idx] = 0f
                                fracY[idx] = 0f
                                continue
                            }
                        }
                        moveLiquid2DGravity(x, y, idx, matId, gx, gy)
                    }
                    powOrd -> {
                        if (calmDown && abs(vx[idx]) < 0.06f && abs(vy[idx]) < 0.06f && !burning[idx]) {
                            val isSupported = if (y == h - 1) true else {
                                val bIdx = idx + w
                                val bPhase = matPhaseOrd[types[bIdx].toInt() and 0x7F]
                                (bPhase == solidOrd || bPhase == powOrd) &&
                                    (x == 0 || let { val dl = matPhaseOrd[types[bIdx - 1].toInt() and 0x7F]; dl == solidOrd || dl == powOrd }) &&
                                    (x == w - 1 || let { val dr = matPhaseOrd[types[bIdx + 1].toInt() and 0x7F]; dr == solidOrd || dr == powOrd })
                            }
                            if (isSupported) {
                                vx[idx] = 0f
                                vy[idx] = 0f
                                fracX[idx] = 0f
                                fracY[idx] = 0f
                                continue
                            }
                        }
                        movePowder2DGravity(x, y, idx, matId, gx, gy)
                    }
                    gasOrd -> {
                        when (matId) {
                            MaterialType.RAD_PARTICLE.id -> moveRadParticle2D(x, y, idx)
                            MaterialType.SPARK.id -> moveSpark2D(x, y, idx, gx, gy)
                            MaterialType.FIRE.id, MaterialType.BLUE_FLAME.id, MaterialType.CHEMICAL_FLAME.id, MaterialType.ROCKET_PLUME.id ->
                                moveFlame2D(x, y, idx, matId, gx, gy)
                            else -> moveGas2D(x, y, idx, matId, gx, gy)
                        }
                    }
                    else -> Unit
                }
            }
        }
        sawLiquidThisTick = sawLiquid
    }

    /**
     * Straight-line ionizing radiation particle (alpha/beta/gamma ray): unaffected by gravity,
     * penetrates air/gases, absorbed completely by Lead, and deposits ionizing heat on non-Lead matter.
     */
    private fun moveRadParticle2D(x: Int, y: Int, idx: Int) {
        fracX[idx] += vx[idx]
        fracY[idx] += vy[idx]
        val moveX = fracX[idx].toInt().coerceIn(-3, 3)
        val moveY = fracY[idx].toInt().coerceIn(-3, 3)
        fracX[idx] -= moveX
        fracY[idx] -= moveY

        var curX = x
        var curY = y
        var curIdx = idx
        var remX = moveX
        var remY = moveY
        val steps = max(abs(remX), abs(remY))

        for (s in 0 until steps) {
            val sx = if (remX > 0) 1 else if (remX < 0) -1 else 0
            val sy = if (remY > 0) 1 else if (remY < 0) -1 else 0
            if (remX != 0) remX -= sx
            if (remY != 0) remY -= sy

            val nx = curX + sx
            val ny = curY + sy
            if (nx !in 0 until width || ny !in 0 until height) {
                clearCell(curIdx)
                return
            }
            if (sx != 0 && sy != 0) {
                val adj1 = types[curY * width + nx]
                val adj2 = types[ny * width + curX]
                if (adj1 == MaterialType.LEAD.id || adj2 == MaterialType.LEAD.id ||
                    (adj1 == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(curY * width + nx) == MaterialType.LEAD.id) ||
                    (adj2 == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(ny * width + curX) == MaterialType.LEAD.id)
                ) {
                    clearCell(curIdx)
                    return
                }
            }
            val nextIdx = ny * width + nx
            val targetId = types[nextIdx]
            if (targetId == MaterialType.EMPTY.id || targetId == MaterialType.SMOKE.id || targetId == MaterialType.STEAM.id ||
                targetId == MaterialType.CRYO_MIST.id || targetId == MaterialType.FIRE.id ||
                targetId == MaterialType.BLUE_FLAME.id || targetId == MaterialType.CHEMICAL_FLAME.id ||
                targetId == MaterialType.RAD_PARTICLE.id
            ) {
                swapCells(curIdx, nextIdx)
                curX = nx
                curY = ny
                curIdx = nextIdx
            } else if (targetId == MaterialType.LEAD.id ||
                (targetId == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(nextIdx) == MaterialType.LEAD.id)
            ) {
                temps[nextIdx] = min(900f, temps[nextIdx] + 6f)
                clearCell(curIdx)
                return
            } else if (targetId == MaterialType.URANIUM.id || targetId == MaterialType.PLUTONIUM.id || targetId == MaterialType.RADIUM.id) {
                // Passes/scatters inside fissile core while transferring tiny nuclear heat
                temps[nextIdx] = min(3000f, temps[nextIdx] + 4f)
                if (rng.nextFloat() < 0.35f) {
                    clearCell(curIdx)
                    return
                }
                vx[curIdx] = -vx[curIdx] * 0.7f
                vy[curIdx] = -vy[curIdx] * 0.7f
                break
            } else {
                temps[nextIdx] = min(3000f, temps[nextIdx] + 24f)
                clearCell(curIdx)
                return
            }
        }
    }

    /**
     * Ballistic spark particle: obeys gravity + drag, arcs through empty/gas space, bounces off walls!
     */
    private fun moveSpark2D(x: Int, y: Int, idx: Int, gx: Float, gy: Float) {
        vx[idx] = (vx[idx] * 0.96f + gx * 0.16f).coerceIn(-3.6f, 3.6f)
        vy[idx] = (vy[idx] * 0.96f + gy * 0.16f).coerceIn(-3.6f, 3.6f)

        fracX[idx] += vx[idx]
        fracY[idx] += vy[idx]
        val moveX = fracX[idx].toInt().coerceIn(-3, 3)
        val moveY = fracY[idx].toInt().coerceIn(-3, 3)
        fracX[idx] -= moveX
        fracY[idx] -= moveY

        var curX = x
        var curY = y
        var curIdx = idx
        var remX = moveX
        var remY = moveY
        val steps = max(abs(remX), abs(remY))

        for (s in 0 until steps) {
            val sx = if (remX > 0) 1 else if (remX < 0) -1 else 0
            val sy = if (remY > 0) 1 else if (remY < 0) -1 else 0
            if (remX != 0) remX -= sx
            if (remY != 0) remY -= sy

            val nx = curX + sx
            val ny = curY + sy
            if (nx !in 0 until width || ny !in 0 until height) {
                if (nx !in 0 until width) vx[curIdx] = -vx[curIdx] * 0.55f
                if (ny !in 0 until height) vy[curIdx] = -vy[curIdx] * 0.55f
                break
            }
            if (sx != 0 && sy != 0) {
                val adj1 = types[curY * width + nx]
                val adj2 = types[ny * width + curX]
                if (adj1 == MaterialType.LEAD.id || adj2 == MaterialType.LEAD.id ||
                    (adj1 == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(curY * width + nx) == MaterialType.LEAD.id) ||
                    (adj2 == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(ny * width + curX) == MaterialType.LEAD.id)
                ) {
                    clearCell(curIdx)
                    break
                }
            }
            val nextIdx = ny * width + nx
            val targetId = types[nextIdx]
            if (targetId == MaterialType.EMPTY.id || targetId == MaterialType.SMOKE.id || targetId == MaterialType.FIRE.id ||
                targetId == MaterialType.BLUE_FLAME.id || targetId == MaterialType.CHEMICAL_FLAME.id || targetId == MaterialType.RAD_PARTICLE.id
            ) {
                swapCells(curIdx, nextIdx)
                curX = nx
                curY = ny
                curIdx = nextIdx
            } else if (targetId == MaterialType.LEAD.id ||
                (targetId == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(nextIdx) == MaterialType.LEAD.id)
            ) {
                temps[nextIdx] = min(900f, temps[nextIdx] + 8f)
                clearCell(curIdx)
                break
            } else {
                temps[nextIdx] = min(3000f, temps[nextIdx] + 180f)
                if (sx != 0 && curX + sx in 0 until width && types[curY * width + (curX + sx)] != MaterialType.EMPTY.id) {
                    vx[curIdx] = -vx[curIdx] * 0.55f
                }
                if (sy != 0 && curY + sy in 0 until height && types[(curY + sy) * width + curX] != MaterialType.EMPTY.id) {
                    vy[curIdx] = -vy[curIdx] * 0.55f
                }
                break
            }
        }
    }

    /**
     * Granular powder motion with sub-pixel fractional accumulators, axis-separated collision resolution,
     * and viscous sinking through lighter fluids (while lighter powders float via buoyancy).
     */
    private fun movePowder2DGravity(
        x: Int,
        y: Int,
        idx: Int,
        matId: Byte,
        gx: Float,
        gy: Float
    ) {
        vx[idx] = (vx[idx] * 0.94f + gx * 0.32f).coerceIn(-2.8f, 2.8f)
        vy[idx] = (vy[idx] * 0.94f + gy * 0.32f).coerceIn(-2.8f, 2.8f)

        fracX[idx] += vx[idx]
        fracY[idx] += vy[idx]
        val moveX = fracX[idx].toInt().coerceIn(-3, 3)
        val moveY = fracY[idx].toInt().coerceIn(-3, 3)
        fracX[idx] -= moveX
        fracY[idx] -= moveY

        var curX = x
        var curY = y
        var curIdx = idx
        var moved = false

        var remX = moveX
        var remY = moveY
        val steps = max(abs(remX), abs(remY))

        for (s in 0 until steps) {
            val sx = if (remX > 0) 1 else if (remX < 0) -1 else 0
            val sy = if (remY > 0) 1 else if (remY < 0) -1 else 0
            if (remX != 0) remX -= sx
            if (remY != 0) remY -= sy
            if (sx == 0 && sy == 0) break

            val nx = curX + sx
            val ny = curY + sy

            if (nx in 0 until width && ny in 0 until height) {
                val nextIdx = ny * width + nx
                if (canDisplacePowder(matId, nextIdx)) {
                    val intoLiquid = matPhaseOrd[types[nextIdx].toInt() and 0x7F] == PhaseState.LIQUID.ordinal
                    swapCells(curIdx, nextIdx)
                    curX = nx
                    curY = ny
                    curIdx = nextIdx
                    moved = true
                    if (intoLiquid) {
                        vx[curIdx] *= 0.65f
                        vy[curIdx] *= 0.65f
                        break
                    }
                    continue
                }
            }

            var slid = false
            if (sy != 0 && sx != 0) {
                val yOnlyY = curY + sy
                if (yOnlyY in 0 until height) {
                    val yOnlyIdx = yOnlyY * width + curX
                    if (canDisplacePowder(matId, yOnlyIdx)) {
                        swapCells(curIdx, yOnlyIdx)
                        curY = yOnlyY
                        curIdx = yOnlyIdx
                        vx[curIdx] *= 0.35f
                        fracX[curIdx] = 0f
                        moved = true
                        slid = true
                    }
                }
                if (!slid) {
                    val xOnlyX = curX + sx
                    if (xOnlyX in 0 until width) {
                        val xOnlyIdx = curY * width + xOnlyX
                        if (canDisplacePowder(matId, xOnlyIdx)) {
                            swapCells(curIdx, xOnlyIdx)
                            curX = xOnlyX
                            curIdx = xOnlyIdx
                            vy[curIdx] *= 0.35f
                            fracY[curIdx] = 0f
                            moved = true
                            slid = true
                        }
                    }
                }
            }

            if (!slid) {
                if (abs(vx[curIdx]) < 0.08f) vx[curIdx] = 0f else vx[curIdx] *= 0.3f
                if (abs(vy[curIdx]) < 0.08f) vy[curIdx] = 0f else vy[curIdx] *= 0.25f
                fracX[curIdx] = 0f
                fracY[curIdx] = 0f
                break
            }
        }
        if (moved) return

        val primaryDx = if (abs(gx) > 0.3f) (if (gx > 0f) 1 else -1) else (if (rng.nextBoolean()) 1 else -1)
        val primaryDy = if (abs(gy) > 0.3f) (if (gy > 0f) 1 else -1) else (if (rng.nextBoolean()) 1 else -1)
        val d1x: Int
        val d1y: Int
        val d2x: Int
        val d2y: Int
        if (abs(gy) >= abs(gx)) {
            d1x = primaryDx; d1y = primaryDy
            d2x = -primaryDx; d2y = primaryDy
        } else {
            d1x = primaryDx; d1y = primaryDy
            d2x = primaryDx; d2y = -primaryDy
        }

        // Half-solid Polyacrylic Gel cohesively holds its rounded cushion when laterally supported
        if (matId == MaterialType.POLYACRYLIC_GEL.id) {
            val solidOrd = PhaseState.SOLID.ordinal
            val leftSupport = curX > 0 && types[curIdx - 1].let {
                it == matId || matPhaseOrd[it.toInt() and 0x7F] == solidOrd
            }
            val rightSupport = curX + 1 < width && types[curIdx + 1].let {
                it == matId || matPhaseOrd[it.toInt() and 0x7F] == solidOrd
            }
            if (leftSupport || rightSupport) {
                return
            }
        }

        val slideProb = when (matId) {
            MaterialType.POLYACRYLIC_GEL.id -> 0.14f
            MaterialType.MUD.id -> 0.18f
            MaterialType.CLAY.id -> 0.26f
            MaterialType.SNOW.id -> 0.34f
            MaterialType.SOIL.id -> 0.52f
            MaterialType.CHALK.id -> 0.56f
            MaterialType.ALUMINUM_DUST.id, MaterialType.CHARCOAL_DUST.id, MaterialType.ASH.id, MaterialType.WOOD_DUST.id -> 0.62f
            MaterialType.SAND.id, MaterialType.MAGNESIUM_GRAIN.id, MaterialType.OXIDISER_SALT.id, MaterialType.SALT.id -> 0.78f
            else -> 0.72f
        }

        val nx1 = curX + d1x
        val ny1 = curY + d1y
        if (nx1 in 0 until width && ny1 in 0 until height) {
            val diag1 = ny1 * width + nx1
            if (canDisplacePowder(matId, diag1) && rng.nextFloat() < slideProb) {
                swapCells(curIdx, diag1)
                return
            }
        }
        val nx2 = curX + d2x
        val ny2 = curY + d2y
        if (nx2 in 0 until width && ny2 in 0 until height) {
            val diag2 = ny2 * width + nx2
            if (canDisplacePowder(matId, diag2) && rng.nextFloat() < slideProb) {
                swapCells(curIdx, diag2)
            }
        }
    }

    private fun canDisplacePowder(moverId: Byte, targetIdx: Int): Boolean {
        val targetId = types[targetIdx]
        if (targetId == MaterialType.EMPTY.id) return true
        if (stampedTick[targetIdx] == tickCounter) return false
        val targetPhaseO = matPhaseOrd[targetId.toInt() and 0x7F]
        if (targetPhaseO == PhaseState.GAS.ordinal) return true
        if (targetPhaseO == PhaseState.LIQUID.ordinal) {
            val moverDens = matDensity[moverId.toInt() and 0x7F]
            val targetDens = effectiveCellDensity(targetIdx, targetId)
            if (moverDens > targetDens + 0.08f) {
                val densDiff = moverDens - targetDens
                val maxProb = if (moverId == MaterialType.POLYACRYLIC_GEL.id) 0.25f else 0.85f
                val baseProb = if (moverId == MaterialType.POLYACRYLIC_GEL.id) 0.14f else 0.45f
                val prob = (baseProb + densDiff * 0.18f).coerceIn(baseProb, maxProb)
                return rng.nextFloat() < prob
            }
        }
        return false
    }

    private fun moveLiquid2DGravity(
        x: Int,
        y: Int,
        idx: Int,
        matId: Byte,
        gx: Float,
        gy: Float
    ) {
        val matIdInt = matId.toInt() and 0x7F
        val baseVisc = matViscosity[matIdInt]
        val magmaChill = if (matId == MaterialType.LAVA.id && temps[idx] < 810f) ((810f - temps[idx]) / 35f).toInt().coerceIn(1, 4) else 0
        val chillBoost = if (matHasFreezePt[matIdInt] && temps[idx] < matFreezePt[matIdInt] + 8f && matId != MaterialType.WATER.id) 2 else magmaChill
        val visc = (baseVisc + chillBoost).coerceIn(1, 10)
        val viscDamp = (1.0f - (visc - 1) * 0.07f).coerceIn(0.25f, 1.0f)

        vx[idx] = (vx[idx] + gx * 0.42f * viscDamp).coerceIn(-3.6f, 3.6f)
        vy[idx] = (vy[idx] + gy * 0.42f * viscDamp).coerceIn(-3.6f, 3.6f)

        fracX[idx] += vx[idx]
        fracY[idx] += vy[idx]
        val moveX = fracX[idx].toInt().coerceIn(-3, 3)
        val moveY = fracY[idx].toInt().coerceIn(-3, 3)
        fracX[idx] -= moveX
        fracY[idx] -= moveY

        var curX = x
        var curY = y
        var curIdx = idx
        var moved = false

        var remX = moveX
        var remY = moveY
        val totalSteps = max(abs(remX), abs(remY))

        for (s in 0 until totalSteps) {
            val sx = if (remX > 0) 1 else if (remX < 0) -1 else 0
            val sy = if (remY > 0) 1 else if (remY < 0) -1 else 0
            if (remX != 0) remX -= sx
            if (remY != 0) remY -= sy
            if (sx == 0 && sy == 0) break

            val nx = curX + sx
            val ny = curY + sy
            if (nx !in 0 until width || ny !in 0 until height) {
                val impactSpeed = abs(vx[curIdx]) + abs(vy[curIdx])
                if (ny !in 0 until height) {
                    if (impactSpeed > 0.85f) {
                        val push = if (((curX + curY + tickCounter) and 1) == 0) 1 else -1
                        vx[curIdx] = (vx[curIdx] + push * impactSpeed * 0.45f * viscDamp).coerceIn(-3.6f, 3.6f)
                        if (impactSpeed > 2.4f && (tickCounter and 1) == 0) {
                            spawnFxParticle(
                                gx = curX + 0.5f,
                                gy = curY + 0.5f,
                                vfx = push * 0.45f,
                                vfy = -0.55f,
                                maxLifeTicks = 9f,
                                colorArgb = matAccentColor[matIdInt],
                                kind = FX_KIND_SPLASH
                            )
                        }
                    } else if (abs(vx[curIdx]) < 0.08f) {
                        vx[curIdx] = 0f
                    }
                    vy[curIdx] = if (impactSpeed > 2.2f) -impactSpeed * 0.12f else 0f
                    fracY[curIdx] = 0f
                } else {
                    if (impactSpeed > 0.85f) {
                        val push = if (((curX + curY + tickCounter) and 1) == 0) 1 else -1
                        vy[curIdx] = (vy[curIdx] + push * impactSpeed * 0.45f * viscDamp).coerceIn(-3.6f, 3.6f)
                    }
                    vx[curIdx] = -vx[curIdx] * 0.25f
                    fracX[curIdx] = 0f
                }
                break
            }

            val nextIdx = ny * width + nx
            if (canDisplaceLiquid(curIdx, matId, nextIdx)) {
                swapCells(curIdx, nextIdx)
                curX = nx
                curY = ny
                curIdx = nextIdx
                moved = true
            } else {
                var slid = false
                if (sx != 0 && sy != 0) {
                    val yIdx = (curY + sy) * width + curX
                    if (canDisplaceLiquid(curIdx, matId, yIdx)) {
                        swapCells(curIdx, yIdx)
                        curY += sy
                        curIdx = yIdx
                        vx[curIdx] *= 0.4f
                        fracX[curIdx] = 0f
                        moved = true
                        slid = true
                    } else {
                        val xIdx = curY * width + (curX + sx)
                        if (canDisplaceLiquid(curIdx, matId, xIdx)) {
                            swapCells(curIdx, xIdx)
                            curX += sx
                            curIdx = xIdx
                            vy[curIdx] *= 0.4f
                            fracY[curIdx] = 0f
                            moved = true
                            slid = true
                        }
                    }
                }
                if (slid) continue

                val liqOrd = PhaseState.LIQUID.ordinal
                val nextPhaseO = matPhaseOrd[types[nextIdx].toInt() and 0x7F]
                val peerDownIdx = if (abs(gy) >= abs(gx)) {
                    val py = ny + (if (gy >= 0f) 1 else -1)
                    if (py in 0 until height) py * width + nx else -1
                } else {
                    val px = nx + (if (gx >= 0f) 1 else -1)
                    if (px in 0 until width) ny * width + px else -1
                }
                val peerHasVoidBelow = peerDownIdx >= 0 && types[peerDownIdx].let {
                    it == MaterialType.EMPTY.id || matPhaseOrd[it.toInt() and 0x7F] == PhaseState.GAS.ordinal
                }
                val isFreeFallingPeer = nextPhaseO == liqOrd && (
                    peerHasVoidBelow ||
                    (abs(gy) >= abs(gx) && abs(vy[nextIdx]) > 1.25f) ||
                    (abs(gx) > abs(gy) && abs(vx[nextIdx]) > 1.25f)
                )
                if (!isFreeFallingPeer) {
                    val impactSpeed = abs(vx[curIdx]) + abs(vy[curIdx])
                    if (abs(gy) >= abs(gx)) {
                        if (impactSpeed > 0.95f) {
                            val push = if (((curX + curY + tickCounter) and 1) == 0) 1 else -1
                            vx[curIdx] = (vx[curIdx] + push * impactSpeed * 0.42f * viscDamp).coerceIn(-3.6f, 3.6f)
                        } else if (abs(vx[curIdx]) < 0.08f) {
                            vx[curIdx] = 0f
                        }
                        vy[curIdx] *= 0.18f
                        fracY[curIdx] = 0f
                    } else {
                        if (impactSpeed > 0.95f) {
                            val push = if (((curX + curY + tickCounter) and 1) == 0) 1 else -1
                            vy[curIdx] = (vy[curIdx] + push * impactSpeed * 0.42f * viscDamp).coerceIn(-3.6f, 3.6f)
                        }
                        vx[curIdx] *= 0.18f
                        fracX[curIdx] = 0f
                    }
                } else {
                    vy[curIdx] = (vy[curIdx] * 0.7f + vy[nextIdx] * 0.3f).coerceIn(-3.6f, 3.6f)
                    vx[curIdx] *= 0.85f
                }
                break
            }
        }

        if (moved) return

        val solidOrd = PhaseState.SOLID.ordinal
        val powOrd = PhaseState.POWDER.ordinal
        val liqOrd = PhaseState.LIQUID.ordinal
        val gasOrd = PhaseState.GAS.ordinal
        val isSupported = if (abs(gy) >= abs(gx)) {
            val downY = curY + if (gy >= 0f) 1 else -1
            if (downY !in 0 until height) {
                true
            } else {
                val belowIdx = downY * width + curX
                val belowPhaseO = matPhaseOrd[types[belowIdx].toInt() and 0x7F]
                belowPhaseO == solidOrd || belowPhaseO == powOrd ||
                    (belowPhaseO == liqOrd && abs(vy[belowIdx]) < 1.35f)
            }
        } else {
            val sideX = curX + if (gx >= 0f) 1 else -1
            if (sideX !in 0 until width) {
                true
            } else {
                val sideIdx = curY * width + sideX
                val sidePhaseO = matPhaseOrd[types[sideIdx].toInt() and 0x7F]
                sidePhaseO == solidOrd || sidePhaseO == powOrd ||
                    (sidePhaseO == liqOrd && abs(vx[sideIdx]) < 1.35f)
            }
        }

        if (!isSupported) return

        val primaryDx = when {
            abs(gx) > 0.3f -> if (gx > 0f) 1 else -1
            abs(vx[curIdx]) > 0.08f -> if (vx[curIdx] > 0f) 1 else -1
            ((curX + curY + tickCounter) and 1) == 0 -> 1
            else -> -1
        }
        val primaryDy = when {
            abs(gy) > 0.3f -> if (gy > 0f) 1 else -1
            abs(vy[curIdx]) > 0.08f -> if (vy[curIdx] > 0f) 1 else -1
            ((curX + curY + tickCounter) and 1) == 0 -> 1
            else -> -1
        }
        val d1x: Int
        val d1y: Int
        val d2x: Int
        val d2y: Int
        if (abs(gy) >= abs(gx)) {
            d1x = primaryDx; d1y = primaryDy
            d2x = -primaryDx; d2y = primaryDy
        } else {
            d1x = primaryDx; d1y = primaryDy
            d2x = primaryDx; d2y = -primaryDy
        }

        val diagKick = if (abs(gx) <= 0.05f && abs(vx[curIdx]) < 0.08f) 0.16f else 0.36f
        val diagX1 = curX + d1x
        val diagY1 = curY + d1y
        if (diagX1 in 0 until width && diagY1 in 0 until height) {
            val diagIdx = diagY1 * width + diagX1
            if (types[diagIdx] != matId && canDisplaceLiquid(curIdx, matId, diagIdx)) {
                vx[curIdx] = (vx[curIdx] + d1x * diagKick * viscDamp).coerceIn(-3.4f, 3.4f)
                vy[curIdx] = (vy[curIdx] + d1y * diagKick * viscDamp).coerceIn(-3.4f, 3.4f)
                swapCells(curIdx, diagIdx)
                return
            }
        }
        val diagX2 = curX + d2x
        val diagY2 = curY + d2y
        if (diagX2 in 0 until width && diagY2 in 0 until height) {
            val diagIdx = diagY2 * width + diagX2
            if (types[diagIdx] != matId && canDisplaceLiquid(curIdx, matId, diagIdx)) {
                vx[curIdx] = (vx[curIdx] + d2x * diagKick * viscDamp).coerceIn(-3.4f, 3.4f)
                vy[curIdx] = (vy[curIdx] + d2y * diagKick * viscDamp).coerceIn(-3.4f, 3.4f)
                swapCells(curIdx, diagIdx)
                return
            }
        }

        val baseScan = when (visc) {
            1 -> 8
            2 -> 6
            3 -> 5
            4, 5 -> 4
            else -> 3
        }

        val emptyId = MaterialType.EMPTY.id
        if (abs(gy) >= abs(gx)) {
            val downStep = if (gy >= 0f) 1 else -1
            val downY = curY + downStep
            val belowCurPhaseO = if (downY in 0 until height) {
                matPhaseOrd[types[downY * width + curX].toInt() and 0x7F]
            } else solidOrd
            val hasLiquidBelow = belowCurPhaseO == liqOrd
            val upY = curY - downStep
            val hasLiquidAbove = upY in 0 until height && matPhaseOrd[types[upY * width + curX].toInt() and 0x7F] == liqOrd
            if (hasLiquidAbove && hasLiquidBelow && curX in 1 until width - 1) {
                val ltPhaseO = matPhaseOrd[types[curIdx - 1].toInt() and 0x7F]
                val rtPhaseO = matPhaseOrd[types[curIdx + 1].toInt() and 0x7F]
                if (ltPhaseO != PhaseState.EMPTY.ordinal && ltPhaseO != gasOrd &&
                    rtPhaseO != PhaseState.EMPTY.ordinal && rtPhaseO != gasOrd
                ) {
                    return
                }
            }
            val firstDir = if (abs(vx[curIdx]) > 0.12f) {
                if (vx[curIdx] > 0f) 1 else -1
            } else {
                if (((curX + curY + tickCounter) and 1) == 0) 1 else -1
            }
            val effScan = if (hasLiquidAbove && hasLiquidBelow) min(baseScan, 2) else baseScan
            for (pass in 0..1) {
                val scanDir = if (pass == 0) firstDir else -firstDir
                for (d in 1..effScan) {
                    val tx = curX + scanDir * d
                    if (tx !in 0 until width) break
                    val checkIdx = curY * width + tx
                    val checkId = types[checkIdx]
                    val checkPhaseO = matPhaseOrd[checkId.toInt() and 0x7F]
                    if (checkId == emptyId || checkPhaseO == gasOrd) {
                        val dropOpen = downY in 0 until height &&
                            types[downY * width + tx] != matId &&
                            canDisplaceLiquid(curIdx, matId, downY * width + tx)
                        if (d == 1 || dropOpen || hasLiquidBelow || hasLiquidAbove) {
                            vx[curIdx] = (vx[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                            swapCells(curIdx, checkIdx)
                            return
                        }
                        break
                    } else if (checkPhaseO == solidOrd || checkPhaseO == powOrd) {
                        break
                    } else if (d > 1 && checkPhaseO == liqOrd && downY in 0 until height) {
                        val dropIdx = downY * width + tx
                        if (types[dropIdx] != matId && canDisplaceLiquid(curIdx, matId, dropIdx)) {
                            vx[curIdx] = (vx[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                            swapCells(curIdx, dropIdx)
                            return
                        }
                    }
                }
            }
        } else {
            val sideStep = if (gx >= 0f) 1 else -1
            val sideX = curX + sideStep
            val besideCurPhaseO = if (sideX in 0 until width) {
                matPhaseOrd[types[curY * width + sideX].toInt() and 0x7F]
            } else solidOrd
            val hasLiquidBelow = besideCurPhaseO == liqOrd
            val oppX = curX - sideStep
            val hasLiquidAbove = oppX in 0 until width && matPhaseOrd[types[curY * width + oppX].toInt() and 0x7F] == liqOrd
            if (hasLiquidAbove && hasLiquidBelow && sideX in 0 until width && curY in 1 until height - 1) {
                if (types[curIdx - width] == matId && types[curIdx + width] == matId &&
                    types[curY * width + sideX] == matId &&
                    types[(curY - 1) * width + sideX] == matId && types[(curY + 1) * width + sideX] == matId
                ) {
                    return
                }
            }
            val firstDir = if (abs(vy[curIdx]) > 0.12f) {
                if (vy[curIdx] > 0f) 1 else -1
            } else {
                if (((curX + curY + tickCounter) and 1) == 0) 1 else -1
            }
            val effScan = if (hasLiquidAbove && hasLiquidBelow) min(baseScan, 2) else baseScan
            for (pass in 0..1) {
                val scanDir = if (pass == 0) firstDir else -firstDir
                for (d in 1..effScan) {
                    val ty = curY + scanDir * d
                    if (ty !in 0 until height) break
                    val checkIdx = ty * width + curX
                    val checkId = types[checkIdx]
                    val checkPhaseO = matPhaseOrd[checkId.toInt() and 0x7F]
                    if (checkId == emptyId || checkPhaseO == gasOrd) {
                        val dropOpen = sideX in 0 until width &&
                            types[ty * width + sideX] != matId &&
                            canDisplaceLiquid(curIdx, matId, ty * width + sideX)
                        if (d == 1 || dropOpen || hasLiquidBelow || hasLiquidAbove) {
                            vy[curIdx] = (vy[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                            swapCells(curIdx, checkIdx)
                            return
                        }
                        break
                    } else if (checkPhaseO == solidOrd || checkPhaseO == powOrd) {
                        break
                    } else if (checkPhaseO == liqOrd && sideX in 0 until width) {
                        val dropIdx = ty * width + sideX
                        if (types[dropIdx] != matId && canDisplaceLiquid(curIdx, matId, dropIdx)) {
                            vy[curIdx] = (vy[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                            swapCells(curIdx, dropIdx)
                            return
                        }
                    }
                }
            }
        }
    }

    /**
     * Wave momentum propagation, thermal convection buoyancy, bidirectional density displacement
     * (including buoyant powders floating on denser liquids), and heavy miscible eddy mixing.
     */
    private fun stepWavePropagationAndHeavyMixing() {
        val w = width
        val h = height
        val gravVert = abs(gravityY) >= abs(gravityX)
        val downOff = if (gravVert) (if (gravityY >= 0f) w else -w) else (if (gravityX >= 0f) 1 else -1)
        val upOff = -downOff
        val sideOff = if (gravVert) 1 else w
        val emptyId = MaterialType.EMPTY.id
        val liqOrd = PhaseState.LIQUID.ordinal
        val powOrd = PhaseState.POWDER.ordinal
        val gasOrd = PhaseState.GAS.ordinal

        val noneMiscOrd = MiscibilityGroup.NONE.ordinal
        val skipEmptyLiquidRows = size > 4096
        for (y in 1 until h - 1) {
            if (skipEmptyLiquidRows && !rowHasLiquid[y]) continue
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val matId = types[idx]
                val matIdInt = matId.toInt() and 0x7F
                if (matPhaseOrd[matIdInt] != liqOrd) continue

                val belowIdx = idx + downOff
                val belowId = types[belowIdx]
                val upIdx = idx + upOff
                val upId = types[upIdx]
                val ltIdx = idx - sideOff
                val rtIdx = idx + sideOff
                val ltId = types[ltIdx]
                val rtId = types[rtIdx]

                // Ultra-fast skip / wave-only path for uniform interior pool cells
                if (belowId == matId && upId == matId && ltId == matId && rtId == matId && !burning[idx]) {
                    val tempDiff = temps[idx] - temps[upIdx]
                    if (abs(tempDiff) < 6f) {
                        if (abs(vx[idx]) < 0.06f && abs(vy[idx]) < 0.06f &&
                            abs(vx[ltIdx]) < 0.05f && abs(vx[rtIdx]) < 0.05f &&
                            abs(vy[ltIdx]) < 0.05f && abs(vy[rtIdx]) < 0.05f
                        ) {
                            vx[idx] = 0f
                            vy[idx] = 0f
                            continue
                        }
                        if (x in 2 until w - 2 && y in 2 until h - 2) {
                            if (gravVert) {
                                vx[idx] = (vx[idx] * 0.64f + (vx[ltIdx] + vx[rtIdx]) * 0.16f).coerceIn(-3.4f, 3.4f)
                            } else {
                                vy[idx] = (vy[idx] * 0.64f + (vy[ltIdx] + vy[rtIdx]) * 0.16f).coerceIn(-3.4f, 3.4f)
                            }
                            val damp = (0.90f - matViscosity[matIdInt] * 0.018f).coerceIn(0.62f, 0.90f)
                            vx[idx] *= damp
                            vy[idx] *= damp
                            if (abs(vx[idx]) < 0.055f) vx[idx] = 0f
                            if (abs(vy[idx]) < 0.055f) vy[idx] = 0f
                        }
                        continue
                    }
                }

                val moltenId = MaterialType.MOLTEN_METAL.id
                val mDens = if (matId == moltenId) effectiveCellDensity(idx, matId) else matDensity[matIdInt]
                val mVisc = matViscosity[matIdInt]
                val belowIdInt = belowId.toInt() and 0x7F
                val belowPhaseO = matPhaseOrd[belowIdInt]

                if (stampedTick[idx] != tickCounter && stampedTick[belowIdx] != tickCounter && !burning[idx]) {
                    // 1. Light powders (Wood Sawdust, Charcoal Dust, Ash) float upward through denser liquids (never Polyacrylic Gel)!
                    if (belowPhaseO == powOrd && belowId != MaterialType.POLYACRYLIC_GEL.id && mDens > matDensity[belowIdInt] + 0.12f) {
                        val floatChance = ((mDens - matDensity[belowIdInt]) * 0.35f).coerceIn(0.20f, 0.72f)
                        if (rng.nextFloat() < floatChance) {
                            swapCells(idx, belowIdx)
                            continue
                        }
                    }
                    // 2. Settled heavy liquid sinks beneath lighter liquid reliably even at rest
                    if (belowPhaseO == liqOrd && !burning[belowIdx]) {
                        val bDens = if (belowId == moltenId) effectiveCellDensity(belowIdx, belowId) else matDensity[belowIdInt]
                        if (mDens > bDens + 0.02f) {
                            val miscible = fastAreMiscible(matId, belowId)
                            val thresh = if (miscible) 0.06f else 0.02f
                            if (mDens > bDens + thresh) {
                                val sinkChance = ((mDens - bDens) * 0.55f / mVisc).coerceIn(0.22f, 0.85f)
                                if (rng.nextFloat() < sinkChance) {
                                    swapCells(idx, belowIdx)
                                    continue
                                }
                            }
                        }
                    }
                }

                if (x < 2 || x >= w - 2 || y < 2 || y >= h - 2) continue

                // Thermal convection buoyancy inside heated liquids along anti-gravity (keep burning surface cells on top)
                if (!burning[upIdx] && stampedTick[upIdx] != tickCounter) {
                    val tempDiff = temps[idx] - temps[upIdx]
                    if (tempDiff >= 6f && (upId == matId || fastAreMiscible(matId, upId))) {
                        val convectChance = ((tempDiff - 4f) * 0.02f).coerceIn(0.12f, 0.65f)
                        if (rng.nextFloat() < convectChance) {
                            if (gravVert) {
                                vy[idx] = (vy[idx] + (if (upOff < 0) -0.5f else 0.5f)).coerceIn(-2.5f, 2.5f)
                            } else {
                                vx[idx] = (vx[idx] + (if (upOff < 0) -0.5f else 0.5f)).coerceIn(-2.5f, 2.5f)
                            }
                            swapCells(idx, upIdx)
                            continue
                        }
                    }
                }

                val isAirborneDroplet = belowId == emptyId || belowPhaseO == gasOrd ||
                    (belowPhaseO == liqOrd && (abs(vx[belowIdx]) + abs(vy[belowIdx])) > 0.85f)
                if (isAirborneDroplet) {
                    if (gravVert) vx[idx] *= 0.85f else vy[idx] *= 0.85f
                    continue
                }

                // Coherent wave velocity coupling perpendicular to gravity
                if (matPhaseOrd[ltId.toInt() and 0x7F] == liqOrd &&
                    matPhaseOrd[rtId.toInt() and 0x7F] == liqOrd
                ) {
                    if (gravVert) {
                        vx[idx] = (vx[idx] * 0.66f + (vx[ltIdx] + vx[rtIdx]) * 0.17f).coerceIn(-3.4f, 3.4f)
                    } else {
                        vy[idx] = (vy[idx] * 0.66f + (vy[ltIdx] + vy[rtIdx]) * 0.17f).coerceIn(-3.4f, 3.4f)
                    }
                }

                // Heavy eddy mixing between non-burning miscible liquids (only if adjacent differs as a liquid)
                if (!burning[idx] && matMiscOrd[matIdInt] != noneMiscOrd) {
                    val hasDiffLiquidNeighbor =
                        (ltId != matId && matPhaseOrd[ltId.toInt() and 0x7F] == liqOrd) ||
                        (rtId != matId && matPhaseOrd[rtId.toInt() and 0x7F] == liqOrd) ||
                        (upId != matId && matPhaseOrd[upId.toInt() and 0x7F] == liqOrd) ||
                        (belowId != matId && belowPhaseO == liqOrd)
                    if (hasDiffLiquidNeighbor) {
                        val reach = if (abs(vx[idx]) + abs(vy[idx]) > 0.35f) 2 else 1
                        val dx = rng.nextInt(-reach, reach + 1)
                        val dy = rng.nextInt(-reach, reach + 1)
                        if (dx != 0 || dy != 0) {
                            val nIdx = (y + dy) * w + (x + dx)
                            val nId = types[nIdx]
                            if (!burning[nIdx] && fastAreMiscible(matId, nId)) {
                                val relVx = vx[idx] - vx[nIdx]
                                val relVy = vy[idx] - vy[nIdx]
                                val relSpeed = abs(relVx) + abs(relVy)
                                if (relSpeed > 0.28f) {
                                    val vPerpX = -relVy * 0.16f
                                    val vPerpY = relVx * 0.16f
                                    vx[idx] = (vx[idx] + vPerpX).coerceIn(-3.4f, 3.4f)
                                    vy[idx] = (vy[idx] + vPerpY).coerceIn(-3.4f, 3.4f)
                                }
                                val motion = abs(vx[idx]) + abs(vy[idx]) + abs(vx[nIdx]) + abs(vy[nIdx])
                                val viscFactor = ((mVisc + matViscosity[nId.toInt() and 0x7F]) * 0.5f).coerceAtLeast(1f)
                                var mixChance = (0.24f + motion * 0.40f) / viscFactor
                                if (matMiscOrd[matIdInt] == MiscibilityGroup.AMPHIPHILIC.ordinal) {
                                    mixChance *= 1.35f
                                    if (temps[idx] < 28f) temps[idx] += 0.05f
                                }
                                if (rng.nextFloat() < mixChance) {
                                    swapCells(idx, nIdx)
                                    val tmpVx = vx[idx]
                                    vx[idx] = vx[idx] * 0.7f + vx[nIdx] * 0.3f
                                    vx[nIdx] = vx[nIdx] * 0.7f + tmpVx * 0.3f
                                    continue
                                }
                            }
                        }
                    }
                }

                // Surface wave slosh aligned to perpendicular surface tangent
                if (upId == emptyId) {
                    val leftEmpty = ltId == emptyId
                    val rightEmpty = rtId == emptyId
                    val leftFull = !leftEmpty && types[ltIdx + upOff] != emptyId
                    val rightFull = !rightEmpty && types[rtIdx + upOff] != emptyId
                    if (leftFull && rightEmpty) {
                        if (gravVert) vx[idx] = (vx[idx] + 0.36f).coerceIn(-3.4f, 3.4f)
                        else vy[idx] = (vy[idx] + 0.36f).coerceIn(-3.4f, 3.4f)
                    } else if (rightFull && leftEmpty) {
                        if (gravVert) vx[idx] = (vx[idx] - 0.36f).coerceIn(-3.4f, 3.4f)
                        else vy[idx] = (vy[idx] - 0.36f).coerceIn(-3.4f, 3.4f)
                    }
                }

                val damp = (0.92f - mVisc * 0.016f).coerceIn(0.64f, 0.92f)
                vx[idx] *= damp
                vy[idx] *= damp
                if (abs(vx[idx]) < 0.055f) vx[idx] = 0f
                if (abs(vy[idx]) < 0.055f) vy[idx] = 0f
            }
        }
    }

    private fun stepZeroG() {
        val w = width
        val h = height
        val emptyId = MaterialType.EMPTY.id
        val solidOrd = PhaseState.SOLID.ordinal
        rowHasLiquid.fill(true)
        for (y in 0 until h) {
            if (!rowHasMover[y] && size > 4096) continue
            for (x in 0 until w) {
                val idx = y * w + x
                if (stampedTick[idx] == tickCounter) continue
                val matId = types[idx]
                if (matId == emptyId || matPhaseOrd[matId.toInt() and 0x7F] == solidOrd) continue
                if (matId == MaterialType.RAD_PARTICLE.id) {
                    moveRadParticle2D(x, y, idx)
                    continue
                }
                if (rng.nextFloat() > 0.42f) continue
                val nx = x + rng.nextInt(-1, 2)
                val ny = y + rng.nextInt(-1, 2)
                if (nx in 0 until w && ny in 0 until h) {
                    val nIdx = ny * w + nx
                    val nId = types[nIdx]
                    if (nId == emptyId || fastAreMiscible(matId, nId)) {
                        swapCells(idx, nIdx)
                    }
                }
            }
        }
    }

    private fun moveFlame2D(x: Int, y: Int, idx: Int, matId: Byte, gx: Float, gy: Float) {
        val gMag = sqrt(gx * gx + gy * gy).coerceAtLeast(0.001f)
        val riseFx = -gx / gMag
        val riseFy = -gy / gMag
        val riseX = riseFx.roundToInt().coerceIn(-1, 1)
        val riseY = riseFy.roundToInt().coerceIn(-1, 1)
        val stepX = if (riseX == 0 && riseY == 0) 0 else riseX
        val stepY = if (riseX == 0 && riseY == 0) -1 else riseY

        val perpX = -stepY
        val perpY = stepX
        val curl = (rng.nextFloat() - 0.5f) * 0.75f
        vx[idx] = (vx[idx] * 0.70f + riseFx * 0.35f + perpX * curl).coerceIn(-1.5f, 1.5f)
        vy[idx] = (vy[idx] * 0.70f + riseFy * 0.35f + perpY * curl).coerceIn(-1.5f, 1.5f)

        val sideJitter = rng.nextInt(-1, 2)
        val jump = if (matId == MaterialType.ROCKET_PLUME.id || (life[idx].toInt() > 24 && rng.nextFloat() < 0.35f)) 2 else 1
        val targetX = (x + stepX * jump + perpX * sideJitter).coerceIn(0, width - 1)
        val targetY = (y + stepY * jump + perpY * sideJitter).coerceIn(0, height - 1)

        val targetIdx = targetY * width + targetX
        val targetId = types[targetIdx]
        if (targetId == MaterialType.EMPTY.id || targetId == MaterialType.SMOKE.id) {
            swapCells(idx, targetIdx)
            return
        }

        val fbSide = if (rng.nextBoolean()) 1 else -1
        val fallbackX = (x + stepX + perpX * fbSide).coerceIn(0, width - 1)
        val fallbackY = (y + stepY + perpY * fbSide).coerceIn(0, height - 1)
        val fallbackIdx = fallbackY * width + fallbackX
        if (types[fallbackIdx] == MaterialType.EMPTY.id) {
            swapCells(idx, fallbackIdx)
        }
    }

    private fun gasBuoyancyRank(gasId: Byte): Int = when (gasId) {
        MaterialType.FIRE.id, MaterialType.BLUE_FLAME.id, MaterialType.CHEMICAL_FLAME.id, MaterialType.ROCKET_PLUME.id -> 4
        MaterialType.STEAM.id -> 3
        MaterialType.SMOKE.id -> 2
        MaterialType.CRYO_MIST.id -> 1
        else -> 0
    }

    private fun moveGas2D(x: Int, y: Int, idx: Int, gasId: Byte, gx: Float, gy: Float) {
        if (gasId == MaterialType.STEAM.id && (BlockConfigRegistry.alkaliVaporSensitivityEnabled || flameStyle[idx].toInt() != 9)) {
            if (x > 0) {
                val li = idx - 1
                val lt = types[li]
                if (lt == MaterialType.SOLID_SODIUM.id || lt == MaterialType.SOLID_POTASSIUM.id || lt == MaterialType.SODIUM.id) {
                    burning[li] = true
                }
            }
            if (x + 1 < width) {
                val ri = idx + 1
                val rt = types[ri]
                if (rt == MaterialType.SOLID_SODIUM.id || rt == MaterialType.SOLID_POTASSIUM.id || rt == MaterialType.SODIUM.id) {
                    burning[ri] = true
                }
            }
            if (y > 0) {
                val ui = idx - width
                val ut = types[ui]
                if (ut == MaterialType.SOLID_SODIUM.id || ut == MaterialType.SOLID_POTASSIUM.id || ut == MaterialType.SODIUM.id) {
                    burning[ui] = true
                }
            }
            if (y + 1 < height) {
                val di = idx + width
                val dt = types[di]
                if (dt == MaterialType.SOLID_SODIUM.id || dt == MaterialType.SOLID_POTASSIUM.id || dt == MaterialType.SODIUM.id) {
                    burning[di] = true
                }
            }
        }

        val sign = if (gasId == MaterialType.CRYO_MIST.id) 1 else -1
        val gMag = sqrt(gx * gx + gy * gy).coerceAtLeast(0.001f)
        val fx = (gx / gMag) * sign
        val fy = (gy / gMag) * sign
        val dirX = fx.roundToInt().coerceIn(-1, 1)
        val dirY = fy.roundToInt().coerceIn(-1, 1)
        val moveY = if (dirX == 0 && dirY == 0) sign else dirY
        val moveX = dirX

        // Vent & naturally dissipate SMOKE / CRYO_MIST when reaching the open anti-gravity border
        val atVentBorder = (moveX < 0 && x == 0) || (moveX > 0 && x == width - 1) ||
            (moveY < 0 && y == 0) || (moveY > 0 && y == height - 1)
        if (atVentBorder && (gasId == MaterialType.SMOKE.id || gasId == MaterialType.CRYO_MIST.id)) {
            if (rng.nextFloat() < 0.34f) {
                clearCell(idx)
                return
            }
            val rem = life[idx].toInt() - 3
            if (rem <= 0) {
                clearCell(idx)
                return
            }
            life[idx] = rem.toByte()
        }

        // Persistent horizontal/perpendicular drift so clouds disperse smoothly across ceilings instead of piling vertically
        val perpX = -moveY
        val perpY = moveX
        if (abs(vx[idx]) < 0.15f && abs(vy[idx]) < 0.15f) {
            val initDrift = if (rng.nextBoolean()) 0.65f else -0.65f
            vx[idx] = perpX * initDrift
            vy[idx] = perpY * initDrift
        }
        val swirl = (rng.nextFloat() - 0.5f) * 0.45f
        vx[idx] = (vx[idx] * 0.88f + perpX * swirl).coerceIn(-1.2f, 1.2f)
        vy[idx] = (vy[idx] * 0.88f + perpY * swirl).coerceIn(-1.2f, 1.2f)

        val perpSign = when {
            perpX != 0 -> if (vx[idx] >= 0f) 1 else -1
            perpY != 0 -> if (vy[idx] >= 0f) 1 else -1
            else -> if (rng.nextBoolean()) 1 else -1
        }

        val myRank = gasBuoyancyRank(gasId)

        // 1. Primary buoyant rise (or sink for CRYO_MIST) with slight turbulent swirl
        val lateralRoll = rng.nextFloat()
        val latStep = when {
            lateralRoll < 0.32f -> perpSign
            lateralRoll < 0.48f -> -perpSign
            else -> 0
        }
        val gasOrd = PhaseState.GAS.ordinal
        val liqOrd = PhaseState.LIQUID.ordinal
        val emptyId = MaterialType.EMPTY.id
        val nx = (x + moveX + perpX * latStep).coerceIn(0, width - 1)
        val ny = (y + moveY + perpY * latStep).coerceIn(0, height - 1)
        if (nx != x || ny != y) {
            val targetIdx = ny * width + nx
            val tId = types[targetIdx]
            val tPhaseO = matPhaseOrd[tId.toInt() and 0x7F]
            if (tId == emptyId ||
                (tPhaseO == gasOrd && tId != gasId && tId != MaterialType.SPARK.id && tId != MaterialType.RAD_PARTICLE.id && gasId != MaterialType.CRYO_MIST.id && myRank > gasBuoyancyRank(tId) && rng.nextFloat() < 0.65f) ||
                (tPhaseO == liqOrd && rng.nextFloat() < 0.25f)
            ) {
                swapCells(idx, targetIdx)
                return
            }
        }

        // 2. Direct anti-gravity step
        val directX = (x + moveX).coerceIn(0, width - 1)
        val directY = (y + moveY).coerceIn(0, height - 1)
        if (directX != x || directY != y) {
            val dIdx = directY * width + directX
            val dId = types[dIdx]
            val dPhaseO = matPhaseOrd[dId.toInt() and 0x7F]
            if (dId == emptyId ||
                (dPhaseO == gasOrd && dId != gasId && dId != MaterialType.SPARK.id && dId != MaterialType.RAD_PARTICLE.id && myRank > gasBuoyancyRank(dId))
            ) {
                swapCells(idx, dIdx)
                return
            }
        }

        // 3. Blocked above (roof/ceiling/lid) -> spread smoothly laterally perpendicular to gravity so vapor/smoke fans out & cools!
        val sx1 = x + perpX * perpSign
        val sy1 = y + perpY * perpSign
        if (sx1 in 0 until width && sy1 in 0 until height) {
            val sIdx1 = sy1 * width + sx1
            val sId1 = types[sIdx1]
            if (sId1 == emptyId || (matPhaseOrd[sId1.toInt() and 0x7F] == gasOrd && sId1 != gasId && sId1 != MaterialType.RAD_PARTICLE.id && myRank >= gasBuoyancyRank(sId1) && rng.nextFloat() < 0.45f)) {
                swapCells(idx, sIdx1)
                return
            }
        }
        val sx2 = x - perpX * perpSign
        val sy2 = y - perpY * perpSign
        if (sx2 in 0 until width && sy2 in 0 until height) {
            val sIdx2 = sy2 * width + sx2
            if (types[sIdx2] == emptyId) {
                vx[idx] = -vx[idx]
                vy[idx] = -vy[idx]
                swapCells(idx, sIdx2)
            }
        }
    }

    private fun canDisplaceLiquid(moverIdx: Int, moverId: Byte, targetIdx: Int): Boolean {
        val targetId = types[targetIdx]
        if (targetId == moverId) return false
        if (targetId == MaterialType.EMPTY.id) return true
        if (stampedTick[targetIdx] == tickCounter) return false
        val targetIdInt = targetId.toInt() and 0x7F
        val targetPhaseO = matPhaseOrd[targetIdInt]
        if (targetPhaseO == PhaseState.SOLID.ordinal) return false
        if (targetPhaseO == PhaseState.GAS.ordinal) return true
        if (targetPhaseO == PhaseState.LIQUID.ordinal) {
            if (burning[moverIdx] || burning[targetIdx]) return false
            val moltenId = MaterialType.MOLTEN_METAL.id
            val mDens = if (moverId == moltenId) effectiveCellDensity(moverIdx, moverId) else matDensity[moverId.toInt() and 0x7F]
            val tDens = if (targetId == moltenId) effectiveCellDensity(targetIdx, targetId) else matDensity[targetIdInt]
            if (mDens <= tDens + 0.02f) return false
            val miscible = fastAreMiscible(moverId, targetId)
            if (!miscible) {
                return rng.nextFloat() < 0.68f
            }
            if (mDens > tDens + 0.04f) {
                return rng.nextFloat() < 0.36f
            }
            return false
        }
        if (targetId == MaterialType.POLYACRYLIC_GEL.id) return false
        if (targetPhaseO == PhaseState.POWDER.ordinal) {
            val mDens = if (moverId == MaterialType.MOLTEN_METAL.id) effectiveCellDensity(moverIdx, moverId) else matDensity[moverId.toInt() and 0x7F]
            if (mDens > matDensity[targetIdInt] + 0.12f) {
                return rng.nextFloat() < 0.55f
            }
        }
        return false
    }

    private fun swapCells(a: Int, b: Int) {
        val tType = types[a]
        val tTemp = temps[a]
        val tLife = life[a]
        val tVx = vx[a]
        val tVy = vy[a]
        val tFracX = fracX[a]
        val tFracY = fracY[a]
        val tBurn = burning[a]
        val tFlame = flameStyle[a]
        val tRem = fuelRemainder[a]
        val tNoCraft = noCraftMask[a]

        types[a] = types[b]
        temps[a] = temps[b]
        life[a] = life[b]
        vx[a] = vx[b]
        vy[a] = vy[b]
        fracX[a] = fracX[b]
        fracY[a] = fracY[b]
        burning[a] = burning[b]
        flameStyle[a] = flameStyle[b]
        fuelRemainder[a] = fuelRemainder[b]
        noCraftMask[a] = noCraftMask[b]

        types[b] = tType
        temps[b] = tTemp
        life[b] = tLife
        vx[b] = tVx
        vy[b] = tVy
        fracX[b] = tFracX
        fracY[b] = tFracY
        burning[b] = tBurn
        flameStyle[b] = tFlame
        fuelRemainder[b] = tRem
        noCraftMask[b] = tNoCraft

        stampedTick[a] = if (types[a] != MaterialType.EMPTY.id) tickCounter else 0
        stampedTick[b] = if (types[b] != MaterialType.EMPTY.id) tickCounter else 0

        val rowA = a / width
        val rowB = b / width
        markRowNeighborhoodDirty(rowA)
        markRowNeighborhoodDirty(rowB)
        val liqOrd = PhaseState.LIQUID.ordinal
        if (matPhaseOrd[types[a].toInt() and 0x7F] == liqOrd) rowHasLiquid[rowA] = true
        if (matPhaseOrd[types[b].toInt() and 0x7F] == liqOrd) rowHasLiquid[rowB] = true
    }

    private fun recomputeStats() {
        ensureMaterialCache()
        if (size > 4096 && !hasAnyActiveThermoRow) {
            activeParticleCount = 0
            liquidParticleCount = 0
            averageTempC = ambientTempC
            maxTempC = ambientTempC
            return
        }
        var count = 0
        var liquidCount = 0
        var tempSum = 0f
        var highest = ambientTempC
        val emptyId = MaterialType.EMPTY.id
        val liqOrd = PhaseState.LIQUID.ordinal
        for (i in 0 until size) {
            val b = types[i]
            if (b != emptyId) {
                val t = temps[i]
                if (!t.isFinite()) {
                    temps[i] = ambientTempC
                    continue
                }
                count++
                if (matPhaseOrd[b.toInt() and 0x7F] == liqOrd) {
                    liquidCount++
                }
                tempSum += t
                if (t > highest) highest = t
            }
        }
        activeParticleCount = count
        liquidParticleCount = liquidCount
        averageTempC = if (count > 0 && tempSum.isFinite()) tempSum / count else ambientTempC
        maxTempC = if (highest.isFinite()) highest else ambientTempC
    }

    fun getRenderedCellArgb(x: Int, y: Int): Int {
        if (x !in 0 until width || y !in 0 until height) return 0xFF000000.toInt()
        val rx = x * RENDER_SCALE
        val ry = y * RENDER_SCALE
        return pixelBuffer[ry * renderWidth + rx]
    }

    /**
     * Crisp 2x sub-pixel rendering (324x528) with pure #000000 black background,
     * sharp liquid contours, smooth diagonal wave fillets, glinting metallic grains,
     * colorful sparks & radiation rays, translucent wispy vapors/smoke, and fuel-matched flame colors.
     */
    fun renderPixels() {
        ensureMaterialCache()
        val isThermal = thermalVision
        val w = width
        val h = height
        val rw = renderWidth
        val downDx = dominantDownDx()
        val downDy = dominantDownDy()
        val emptyId = MaterialType.EMPTY.id
        val liqOrd = PhaseState.LIQUID.ordinal
        val powOrd = PhaseState.POWDER.ordinal
        val gasOrd = PhaseState.GAS.ordinal
        val solidOrd = PhaseState.SOLID.ordinal

        val black = 0xFF000000.toInt()
        val canSkipEmptyRows = !isThermal && size > 4096
        for (y in 0 until h) {
            if (canSkipEmptyRows && !rowHasThermo[y] && (y == 0 || !rowHasThermo[y - 1]) && (y == h - 1 || !rowHasThermo[y + 1])) {
                rowHasContent[y] = false
                continue
            }
            val row = y * w
            val inY = y in 1 until h - 1
            var anyNonEmpty = false
            for (x in 0 until w) {
                val i = row + x
                val matId = types[i]
                if (matId != emptyId) anyNonEmpty = true
                if (isThermal) {
                    cellColorBuffer[i] = temperatureToThermalArgb(temps[i], matId != emptyId)
                } else if (matId == emptyId) {
                    cellColorBuffer[i] = if (inY && x in 1 until w - 1 &&
                        types[i - w] == emptyId && types[i + w] == emptyId &&
                        types[i - 1] == emptyId && types[i + 1] == emptyId
                    ) {
                        0
                    } else {
                        renderMaterialArgb(matId, x, y, i, downDx, downDy)
                    }
                } else {
                    val matIdInt = matId.toInt() and 0x7F
                    if (!burning[i] && inY && x in 1 until w - 1 &&
                        matPhaseOrd[matIdInt] == liqOrd &&
                        matId != MaterialType.LAVA.id && matId != MaterialType.MOLTEN_METAL.id &&
                        abs(vx[i]) < 0.05f && abs(vy[i]) < 0.05f &&
                        !(matId == MaterialType.WATER.id && temps[i] > 72f)
                    ) {
                        val ltId = types[i - 1]
                        val rtId = types[i + 1]
                        val upId = types[i - w]
                        val dnId = types[i + w]
                        if (ltId == matId && rtId == matId && upId == matId && dnId == matId) {
                            cellColorBuffer[i] = matInteriorLiquidColor[matIdInt]
                        } else if (dnId != emptyId && upId != emptyId &&
                            matPhaseOrd[upId.toInt() and 0x7F].let { it == liqOrd || it == solidOrd } &&
                            matId != MaterialType.TREE_SAP.id && matId != MaterialType.HONEY.id &&
                            matId != MaterialType.HYDROCHLORIC_ACID.id && matId != MaterialType.CITRIC_ACID.id &&
                            matId != MaterialType.SULFURIC_ACID.id && matId != MaterialType.NITRIC_ACID.id &&
                            (matMiscOrd[matIdInt] == MiscibilityGroup.NONE.ordinal ||
                                (!fastAreMiscible(matId, ltId) && !fastAreMiscible(matId, rtId) &&
                                    !fastAreMiscible(matId, upId) && !fastAreMiscible(matId, dnId)))
                        ) {
                            cellColorBuffer[i] = matInteriorLiquidColor[matIdInt]
                        } else {
                            cellColorBuffer[i] = renderMaterialArgb(matId, x, y, i, downDx, downDy)
                        }
                    } else {
                        cellColorBuffer[i] = renderMaterialArgb(matId, x, y, i, downDx, downDy)
                    }
                }
            }
            rowHasContent[y] = anyNonEmpty
        }

        val noneMiscOrd = MiscibilityGroup.NONE.ordinal
        for (y in 0 until h) {
            val row = y * w
            val outY = y * 2
            if (!isThermal && !rowHasContent[y] && (y == 0 || !rowHasContent[y - 1]) && (y == h - 1 || !rowHasContent[y + 1])) {
                Arrays.fill(pixelBuffer, outY * rw, (outY + 2) * rw, black)
                continue
            }
            for (x in 0 until w) {
                val i = row + x
                val matId = types[i]
                val baseColor = cellColorBuffer[i]
                val outX = x * 2
                val o0 = outY * rw + outX
                val o1 = o0 + rw

                if (isThermal) {
                    pixelBuffer[o0] = baseColor; pixelBuffer[o0 + 1] = baseColor
                    pixelBuffer[o1] = baseColor; pixelBuffer[o1 + 1] = baseColor
                    continue
                }

                if (baseColor == 0) {
                    pixelBuffer[o0] = black; pixelBuffer[o0 + 1] = black
                    pixelBuffer[o1] = black; pixelBuffer[o1 + 1] = black
                    continue
                }

                val matIdInt = matId.toInt() and 0x7F
                val matPhaseO = matPhaseOrd[matIdInt]

                val upIdx = if (y > 0) i - w else -1
                val downIdx = if (y + 1 < h) i + w else -1
                val leftIdx = if (x > 0) i - 1 else -1
                val rightIdx = if (x + 1 < w) i + 1 else -1

                if (matPhaseO == liqOrd && upIdx >= 0 && downIdx >= 0 && leftIdx >= 0 && rightIdx >= 0 &&
                    types[upIdx] == matId && types[downIdx] == matId &&
                    types[leftIdx] == matId && types[rightIdx] == matId
                ) {
                    pixelBuffer[o0] = baseColor; pixelBuffer[o0 + 1] = baseColor
                    pixelBuffer[o1] = baseColor; pixelBuffer[o1 + 1] = baseColor
                    continue
                }

                val upPhaseO = if (upIdx >= 0) matPhaseOrd[types[upIdx].toInt() and 0x7F] else gasOrd
                val downPhaseO = if (downIdx >= 0) matPhaseOrd[types[downIdx].toInt() and 0x7F] else solidOrd
                val leftPhaseO = if (leftIdx >= 0) matPhaseOrd[types[leftIdx].toInt() and 0x7F] else solidOrd
                val rightPhaseO = if (rightIdx >= 0) matPhaseOrd[types[rightIdx].toInt() and 0x7F] else solidOrd

                when {
                    matId == emptyId -> {
                        var c00 = baseColor
                        var c10 = baseColor
                        var c01 = baseColor
                        var c11 = baseColor

                        val upLiq = upPhaseO == liqOrd
                        val downLiq = downPhaseO == liqOrd
                        val leftLiq = leftPhaseO == liqOrd
                        val rightLiq = rightPhaseO == liqOrd

                        if (upLiq && leftLiq && upIdx >= 0 && leftIdx >= 0) {
                            c00 = lerpColor(cellColorBuffer[upIdx], cellColorBuffer[leftIdx], 0.5f)
                        }
                        if (upLiq && rightLiq && upIdx >= 0 && rightIdx >= 0) {
                            c10 = lerpColor(cellColorBuffer[upIdx], cellColorBuffer[rightIdx], 0.5f)
                        }
                        if (downLiq && leftLiq && downIdx >= 0 && leftIdx >= 0) {
                            c01 = lerpColor(cellColorBuffer[downIdx], cellColorBuffer[leftIdx], 0.5f)
                        }
                        if (downLiq && rightLiq && downIdx >= 0 && rightIdx >= 0) {
                            c11 = lerpColor(cellColorBuffer[downIdx], cellColorBuffer[rightIdx], 0.5f)
                        }

                        if (baseColor == black && !upLiq && !downLiq && !leftLiq && !rightLiq) {
                            pixelBuffer[o0] = black; pixelBuffer[o0 + 1] = black
                            pixelBuffer[o1] = black; pixelBuffer[o1 + 1] = black
                        } else {
                            pixelBuffer[o0] = c00; pixelBuffer[o0 + 1] = c10
                            pixelBuffer[o1] = c01; pixelBuffer[o1 + 1] = c11
                        }
                    }
                    matPhaseO == liqOrd -> {
                        val hasTop = upPhaseO == liqOrd || upPhaseO == solidOrd
                        val hasBottom = downPhaseO == liqOrd || downPhaseO == solidOrd
                        val hasLeft = leftPhaseO == liqOrd || leftPhaseO == solidOrd
                        val hasRight = rightPhaseO == liqOrd || rightPhaseO == solidOrd

                        if (hasTop && hasBottom && hasLeft && hasRight &&
                            (matMiscOrd[matIdInt] == noneMiscOrd ||
                                ((leftIdx < 0 || !fastAreMiscible(matId, types[leftIdx])) &&
                                    (rightIdx < 0 || !fastAreMiscible(matId, types[rightIdx])) &&
                                    (upIdx < 0 || !fastAreMiscible(matId, types[upIdx])) &&
                                    (downIdx < 0 || !fastAreMiscible(matId, types[downIdx]))))
                        ) {
                            pixelBuffer[o0] = baseColor; pixelBuffer[o0 + 1] = baseColor
                            pixelBuffer[o1] = baseColor; pixelBuffer[o1 + 1] = baseColor
                            continue
                        }

                        var c00 = baseColor; var c10 = baseColor
                        var c01 = baseColor; var c11 = baseColor

                        if (matMiscOrd[matIdInt] != noneMiscOrd) {
                            if (leftPhaseO == liqOrd && leftIdx >= 0 && types[leftIdx] != matId && fastAreMiscible(matId, types[leftIdx])) {
                                val b = lerpColor(baseColor, cellColorBuffer[leftIdx], 0.32f)
                                c00 = b; c01 = b
                            }
                            if (rightPhaseO == liqOrd && rightIdx >= 0 && types[rightIdx] != matId && fastAreMiscible(matId, types[rightIdx])) {
                                val b = lerpColor(baseColor, cellColorBuffer[rightIdx], 0.32f)
                                c10 = b; c11 = b
                            }
                            if (upPhaseO == liqOrd && upIdx >= 0 && types[upIdx] != matId && fastAreMiscible(matId, types[upIdx])) {
                                c00 = lerpColor(c00, cellColorBuffer[upIdx], 0.28f)
                                c10 = lerpColor(c10, cellColorBuffer[upIdx], 0.28f)
                            }
                            if (downPhaseO == liqOrd && downIdx >= 0 && types[downIdx] != matId && fastAreMiscible(matId, types[downIdx])) {
                                c01 = lerpColor(c01, cellColorBuffer[downIdx], 0.28f)
                                c11 = lerpColor(c11, cellColorBuffer[downIdx], 0.28f)
                            }
                        }

                        if (!hasTop) {
                            val shine = lerpColor(baseColor, matBrightAccentColor[matIdInt], 0.42f)
                            c00 = shine; c10 = shine
                        }

                        if (!hasTop && !hasLeft) c00 = black
                        if (!hasTop && !hasRight) c10 = black
                        if (!hasBottom && !hasLeft) c01 = black
                        if (!hasBottom && !hasRight) c11 = black

                        if (!hasTop && !hasBottom && !hasLeft && !hasRight) {
                            c00 = baseColor; c10 = lerpColor(baseColor, black, 0.35f)
                            c01 = lerpColor(baseColor, black, 0.35f); c11 = baseColor
                        }

                        pixelBuffer[o0] = c00; pixelBuffer[o0 + 1] = c10
                        pixelBuffer[o1] = c01; pixelBuffer[o1 + 1] = c11
                    }
                    matPhaseO == powOrd -> {
                        val bCol = baseColor
                        val aCol = when {
                            burning[i] -> lerpColor(bCol, burningPowderEmberColor(matId), 0.46f)
                            matId == MaterialType.POLYACRYLIC_GEL.id -> lerpColor(bCol, 0xFFF0F9FF.toInt(), 0.24f)
                            else -> matAccentColor[matIdInt]
                        }
                        val h0 = ((x * 17 + y * 31) and 3)
                        pixelBuffer[o0] = if (h0 == 0) aCol else bCol
                        pixelBuffer[o0 + 1] = if (h0 == 1) aCol else bCol
                        pixelBuffer[o1] = if (h0 == 2) aCol else bCol
                        pixelBuffer[o1 + 1] = if (h0 == 3) aCol else bCol
                    }
                    matId == MaterialType.GLASS.id || matId == MaterialType.CERAMIC.id -> {
                        val rimColor = if (matId == MaterialType.GLASS.id) 0xFFBAE6FD.toInt() else 0xFFF1F5F9.toInt()
                        val rimStrength = if (matId == MaterialType.GLASS.id) 0.56f else 0.42f
                        var c00 = baseColor; var c10 = baseColor
                        var c01 = baseColor; var c11 = baseColor
                        val edgeTop = upIdx >= 0 && types[upIdx] != matId
                        val edgeBottom = downIdx >= 0 && types[downIdx] != matId
                        val edgeLeft = leftIdx >= 0 && types[leftIdx] != matId
                        val edgeRight = rightIdx >= 0 && types[rightIdx] != matId
                        if (edgeTop) {
                            c00 = lerpColor(c00, rimColor, rimStrength)
                            c10 = lerpColor(c10, rimColor, rimStrength)
                        }
                        if (edgeLeft) {
                            c00 = lerpColor(c00, rimColor, rimStrength * 0.85f)
                            c01 = lerpColor(c01, rimColor, rimStrength * 0.85f)
                        }
                        if (edgeRight) {
                            c10 = lerpColor(c10, rimColor, rimStrength * 0.65f)
                            c11 = lerpColor(c11, rimColor, rimStrength * 0.65f)
                        }
                        if (edgeBottom) {
                            c01 = lerpColor(c01, rimColor, rimStrength * 0.55f)
                            c11 = lerpColor(c11, rimColor, rimStrength * 0.55f)
                        }
                        pixelBuffer[o0] = c00; pixelBuffer[o0 + 1] = c10
                        pixelBuffer[o1] = c01; pixelBuffer[o1 + 1] = c11
                    }
                    else -> {
                        pixelBuffer[o0] = baseColor; pixelBuffer[o0 + 1] = baseColor
                        pixelBuffer[o1] = baseColor; pixelBuffer[o1 + 1] = baseColor
                    }
                }
            }
        }
        if (!isThermal && activeFxParticleCount > 0) {
            renderFxParticles()
        }
    }

    private fun renderFxParticles() {
        val rw = renderWidth
        val rh = renderHeight
        for (i in 0 until MAX_FX_PARTICLES) {
            val l = fxLife[i]
            if (l <= 0f) continue
            val ratio = (l / fxMaxLife[i]).coerceIn(0.15f, 1f)
            val px = (fxX[i] * 2f).toInt()
            val py = (fxY[i] * 2f).toInt()
            if (px !in 0 until rw || py !in 0 until rh) continue
            val c = fxColor[i]
            val pIdx = py * rw + px
            pixelBuffer[pIdx] = addBlendArgb(pixelBuffer[pIdx], c, ratio * 0.92f)
            val haloAlpha = ratio * 0.38f
            if (px + 1 < rw) pixelBuffer[pIdx + 1] = addBlendArgb(pixelBuffer[pIdx + 1], c, haloAlpha)
            if (px > 0) pixelBuffer[pIdx - 1] = addBlendArgb(pixelBuffer[pIdx - 1], c, haloAlpha)
            if (py + 1 < rh) pixelBuffer[pIdx + rw] = addBlendArgb(pixelBuffer[pIdx + rw], c, haloAlpha)
            if (py > 0) pixelBuffer[pIdx - rw] = addBlendArgb(pixelBuffer[pIdx - rw], c, haloAlpha)
        }
    }

    private fun addBlendArgb(dst: Int, src: Int, alpha: Float): Int {
        val r = min(255, ((dst shr 16) and 0xFF) + (((src shr 16) and 0xFF) * alpha).toInt())
        val g = min(255, ((dst shr 8) and 0xFF) + (((src shr 8) and 0xFF) * alpha).toInt())
        val b = min(255, (dst and 0xFF) + ((src and 0xFF) * alpha).toInt())
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun burningPowderEmberColor(matId: Byte): Int = when (matId) {
        MaterialType.MAGNESIUM_GRAIN.id, MaterialType.TITANIUM_POWDER.id, MaterialType.WHITE_FOUNTAIN_DUST.id -> 0xFFF8FAFC.toInt()
        MaterialType.SPARKLER_DUST.id, MaterialType.FLASH_POWDER.id, MaterialType.CALCIUM_CARBIDE.id ->
            if ((tickCounter and 1) == 0) 0xFFFEF08A.toInt() else 0xFFFFFFFF.toInt()
        MaterialType.THERMITE.id -> 0xFFFDBA74.toInt()
        MaterialType.LITHIUM.id -> 0xFFE879F9.toInt()
        MaterialType.ALUMINUM_DUST.id -> 0xFFBAE6FD.toInt()
        MaterialType.SULFUR_POWDER.id -> 0xFF60A5FA.toInt()
        MaterialType.STRONTIUM_SALT.id, MaterialType.CRIMSON_FLARE_DUST.id -> 0xFFFB7185.toInt()
        MaterialType.IRON_FILINGS.id, MaterialType.DRAGON_BREATH_DUST.id -> 0xFFFACC15.toInt()
        else -> 0xFFEA580C.toInt()
    }

    private fun renderMaterialArgb(matId: Byte, x: Int, y: Int, idx: Int, downDx: Int, downDy: Int): Int {
        val emptyId = MaterialType.EMPTY.id
        if (matId == emptyId) {
            val dnId = if (y + 1 < height) types[idx + width] else emptyId
            val ltId = if (x > 0) types[idx - 1] else emptyId
            val rtId = if (x + 1 < width) types[idx + 1] else emptyId
            val upId = if (y > 0) types[idx - width] else emptyId
            if (dnId == emptyId && ltId == emptyId && rtId == emptyId && upId == emptyId) {
                return 0xFF000000.toInt()
            }
            for (dir in 0..3) {
                val nIdx = when (dir) {
                    0 -> if (y + 1 < height) idx + width else -1
                    1 -> if (x > 0) idx - 1 else -1
                    2 -> if (x + 1 < width) idx + 1 else -1
                    else -> if (y > 0) idx - width else -1
                }
                if (nIdx < 0) continue
                val nId = types[nIdx]
                if (nId == emptyId) continue
                val isDirectAbove = dir == 0
                if (nId == MaterialType.FIRE.id) {
                    return when (flameStyle[nIdx].toInt()) {
                        1 -> if (isDirectAbove) 0xFF061E34.toInt() else 0xFF03101D.toInt()
                        2 -> if (isDirectAbove) 0xFF210726.toInt() else 0xFF120315.toInt()
                        3 -> if (isDirectAbove) 0xFF062130.toInt() else 0xFF03121B.toInt()
                        5 -> if (isDirectAbove) 0xFF082032.toInt() else 0xFF04111D.toInt()
                        6 -> if (isDirectAbove) 0xFF241B03.toInt() else 0xFF140E02.toInt()
                        7 -> if (isDirectAbove) 0xFF263345.toInt() else 0xFF131B26.toInt()
                        8 -> if (isDirectAbove) 0xFF04261E.toInt() else 0xFF021410.toInt()
                        else -> if (isDirectAbove) 0xFF210A02.toInt() else 0xFF120501.toInt()
                    }
                } else if (nId == MaterialType.BLUE_FLAME.id) {
                    return if (isDirectAbove) 0xFF07233D.toInt() else 0xFF041322.toInt()
                } else if (nId == MaterialType.CHEMICAL_FLAME.id) {
                    return if (isDirectAbove) 0xFF042A1E.toInt() else 0xFF021610.toInt()
                } else if (nId == MaterialType.SPARK.id) {
                    return when (flameStyle[nIdx].toInt()) {
                        1 -> 0xFF062033.toInt()
                        2 -> 0xFF260829.toInt()
                        5, 8 -> 0xFF05241A.toInt()
                        7 -> 0xFF222D3D.toInt()
                        else -> 0xFF241A04.toInt()
                    }
                } else if (nId == MaterialType.RAD_PARTICLE.id) {
                    return if (flameStyle[nIdx].toInt() == 3) 0xFF062833.toInt() else 0xFF052A14.toInt()
                } else if (nId == MaterialType.MAGNESIUM_GRAIN.id && burning[nIdx]) {
                    return 0xFF334155.toInt()
                } else if (nId == MaterialType.RADIUM.id || nId == MaterialType.URANIUM.id) {
                    return 0xFF051F0F.toInt()
                } else if (nId == MaterialType.PLUTONIUM.id) {
                    return 0xFF041F24.toInt()
                } else if (nId == MaterialType.LAVA.id) {
                    return if (isDirectAbove) 0xFF1C0802.toInt() else 0xFF100401.toInt()
                } else if (nId == MaterialType.ROCKET_PLUME.id) {
                    return if (isDirectAbove) 0xFF061E2C.toInt() else 0xFF031019.toInt()
                }
            }
            return 0xFF000000.toInt()
        }

        val temp = temps[idx]
        val matIdInt = matId.toInt() and 0x7F

        if (matId == MaterialType.RAD_PARTICLE.id) {
            return if (flameStyle[idx].toInt() == 3) {
                if ((tickCounter and 1) == 0) 0xFF67E8F9.toInt() else 0xFF22D3EE.toInt()
            } else {
                if ((tickCounter and 1) == 0) 0xFFBEF264.toInt() else 0xFF4ADE80.toInt()
            }
        }

        if (matId == MaterialType.FIRE.id) {
            val ttl = life[idx].toInt().coerceIn(0, 40) / 40f
            return when (flameStyle[idx].toInt()) {
                1 -> renderThreeStopFlame(0xFF1E3A8A.toInt(), 0xFF38BDF8.toInt(), 0xFFF0F9FF.toInt(), ttl)
                2 -> renderThreeStopFlame(0xFF701A75.toInt(), 0xFFE879F9.toInt(), 0xFFFEF08A.toInt(), ttl)
                3 -> renderThreeStopFlame(0xFF0284C7.toInt(), 0xFF67E8F9.toInt(), 0xFFFFFFFF.toInt(), ttl)
                4 -> renderThreeStopFlame(0xFF7F1D1D.toInt(), 0xFFEA580C.toInt(), 0xFFFDBA74.toInt(), ttl)
                5 -> renderThreeStopFlame(0xFF1D4ED8.toInt(), 0xFF22D3EE.toInt(), 0xFFFDE047.toInt(), ttl)
                6 -> renderThreeStopFlame(0xFFD97706.toInt(), 0xFFFACC15.toInt(), 0xFFFFFFFF.toInt(), ttl)
                7 -> renderThreeStopFlame(0xFF93C5FD.toInt(), 0xFFE0F2FE.toInt(), 0xFFFFFFFF.toInt(), ttl)
                8 -> renderThreeStopFlame(0xFF047857.toInt(), 0xFF10B981.toInt(), 0xFF99F6E4.toInt(), ttl)
                else -> renderThreeStopFlame(0xFF991B1B.toInt(), 0xFFF97316.toInt(), 0xFFFEF9C3.toInt(), ttl)
            }
        }

        if (matId == MaterialType.BLUE_FLAME.id) {
            val ttl = life[idx].toInt().coerceIn(0, 42) / 42f
            return renderThreeStopFlame(0xFF1D4ED8.toInt(), 0xFF38BDF8.toInt(), 0xFFFFFFFF.toInt(), ttl)
        }

        if (matId == MaterialType.CHEMICAL_FLAME.id) {
            val ttl = life[idx].toInt().coerceIn(0, 42) / 42f
            return renderThreeStopFlame(0xFF047857.toInt(), 0xFF10B981.toInt(), 0xFFD9F99D.toInt(), ttl)
        }

        if (matId == MaterialType.SPARK.id) {
            val ttl = life[idx].toInt().coerceIn(0, 30) / 30f
            return when (flameStyle[idx].toInt()) {
                1 -> renderThreeStopFlame(0xFF0284C7.toInt(), 0xFF38BDF8.toInt(), 0xFFFFFFFF.toInt(), ttl)
                2 -> renderThreeStopFlame(0xFFC026D3.toInt(), 0xFFF472B6.toInt(), 0xFFFFFFFF.toInt(), ttl)
                3, 7 -> renderThreeStopFlame(0xFFBAE6FD.toInt(), 0xFFF0F9FF.toInt(), 0xFFFFFFFF.toInt(), ttl)
                5, 8 -> renderThreeStopFlame(0xFF059669.toInt(), 0xFF34D399.toInt(), 0xFFECFDF5.toInt(), ttl)
                6 -> renderThreeStopFlame(0xFFDC2626.toInt(), 0xFFFB7185.toInt(), 0xFFFEF08A.toInt(), ttl)
                else -> renderThreeStopFlame(0xFFEA580C.toInt(), 0xFFFACC15.toInt(), 0xFFFFFFFF.toInt(), ttl)
            }
        }

        if (matId == MaterialType.ROCKET_PLUME.id) {
            val ttl = life[idx].toInt().coerceIn(0, 22) / 22f
            return renderThreeStopFlame(0xFF0284C7.toInt(), 0xFF67E8F9.toInt(), 0xFFFFFFFF.toInt(), ttl)
        }

        // Translucent wispy gases blended over #000000 instead of flat solid bricks
        if (matId == MaterialType.SMOKE.id) {
            val ttl = (life[idx].toInt().coerceIn(0, 52) / 52f).coerceIn(0.12f, 1f)
            val wisp = if (((x * 5 + y * 11 + (tickCounter shr 2)) and 3) == 0) 0.44f else 0.28f
            return lerpColor(0xFF000000.toInt(), 0xFF64748B.toInt(), ttl * wisp)
        }

        if (matId == MaterialType.STEAM.id) {
            if (flameStyle[idx].toInt() == 9) {
                return lerpColor(0xFF000000.toInt(), 0xFF94A3B8.toInt(), 0.22f)
            }
            val wisp = if (((x * 7 + y * 13 + (tickCounter shr 2)) and 3) == 0) 0.65f else 0.45f
            return lerpColor(0xFF000000.toInt(), 0xFFE2E8F0.toInt(), wisp)
        }

        if (matId == MaterialType.CRYO_MIST.id) {
            val ttl = (life[idx].toInt().coerceIn(0, 50) / 50f).coerceIn(0.18f, 1f)
            val wisp = if (((x * 3 + y * 9 + (tickCounter shr 2)) and 3) == 0) 0.56f else 0.36f
            return lerpColor(0xFF000000.toInt(), 0xFF7DD3FC.toInt(), ttl * wisp)
        }

        val matPhaseO = matPhaseOrd[matIdInt]
        if (matPhaseO == PhaseState.LIQUID.ordinal) {
            if (matId == MaterialType.MOLTEN_METAL.id) {
                val parentId = resolveMoltenMetalParentId(idx)
                val parentBase = matBaseColor[parentId.toInt() and 0x7F]
                val freezePt = moltenMetalFreezePointC(parentId)
                val glow = ((temp - freezePt + 40f) / 480f).coerceIn(0.18f, 1f)
                val moltenTint = when (parentId) {
                    MaterialType.COPPER_WALL.id -> 0xFFEA580C.toInt()
                    MaterialType.SOLID_GOLD.id -> 0xFFFACC15.toInt()
                    MaterialType.SOLID_TITANIUM.id, MaterialType.TITANIUM_POWDER.id -> 0xFFE0F2FE.toInt()
                    MaterialType.URANIUM.id -> 0xFFA3E635.toInt()
                    MaterialType.PLUTONIUM.id -> 0xFF2DD4BF.toInt()
                    MaterialType.RADIUM.id -> 0xFF4ADE80.toInt()
                    else -> 0xFFF97316.toInt()
                }
                val hot = lerpColor(parentBase, moltenTint, 0.56f)
                return lerpColor(hot, 0xFFFEF08A.toInt(), glow * 0.52f)
            }

            if (matId == MaterialType.LAVA.id) {
                val parentId = resolveLavaParentId(idx)
                val freezePt = lavaFreezeTempC(parentId)
                val glow = ((temp - freezePt) / 520f).coerceIn(0f, 1f)
                return when (parentId) {
                    MaterialType.GLASS.id -> renderThreeStopFlame(0xFF7C2D12.toInt(), 0xFFEA580C.toInt(), 0xFFFEF9C3.toInt(), glow)
                    MaterialType.CONCRETE.id, MaterialType.CERAMIC.id -> renderThreeStopFlame(0xFF451A03.toInt(), 0xFF9A3412.toInt(), 0xFFFDBA74.toInt(), glow)
                    else -> renderThreeStopFlame(0xFF3B120C.toInt(), 0xFFB91C1C.toInt(), 0xFFFACC15.toInt(), glow)
                }
            }

            var color = matBaseColor[matIdInt]
            val accent = matAccentColor[matIdInt]

            val ltId = if (x > 0) types[idx - 1] else emptyId
            val rtId = if (x + 1 < width) types[idx + 1] else emptyId
            val upId = if (y > 0) types[idx - width] else emptyId
            val dnId = if (y + 1 < height) types[idx + width] else emptyId

            // Fast-path for calm interior cells of identical liquid
            if (!burning[idx] && ltId == matId && rtId == matId && upId == matId && dnId == matId &&
                abs(vx[idx]) < 0.05f && abs(vy[idx]) < 0.05f &&
                !(matId == MaterialType.WATER.id && temp > 72f)
            ) {
                return matInteriorLiquidColor[matIdInt]
            }

            val upX = x - downDx
            val upY = y - downDy
            val aboveEmpty = upX in 0 until width && upY in 0 until height &&
                (types[upY * width + upX] == emptyId || matPhaseOrd[types[upY * width + upX].toInt() and 0x7F] == PhaseState.GAS.ordinal)

            if (matMiscOrd[matIdInt] != MiscibilityGroup.NONE.ordinal &&
                (ltId != matId || rtId != matId || upId != matId || dnId != matId)
            ) {
                var blendCount = 0
                var sumR = ((color shr 16) and 0xFF) * 2
                var sumG = ((color shr 8) and 0xFF) * 2
                var sumB = (color and 0xFF) * 2

                if (x > 0 && fastAreMiscible(matId, ltId)) {
                    val nc = matBaseColor[ltId.toInt() and 0x7F]
                    sumR += (nc shr 16) and 0xFF; sumG += (nc shr 8) and 0xFF; sumB += nc and 0xFF; blendCount++
                }
                if (x + 1 < width && fastAreMiscible(matId, rtId)) {
                    val nc = matBaseColor[rtId.toInt() and 0x7F]
                    sumR += (nc shr 16) and 0xFF; sumG += (nc shr 8) and 0xFF; sumB += nc and 0xFF; blendCount++
                }
                if (y > 0 && fastAreMiscible(matId, upId)) {
                    val nc = matBaseColor[upId.toInt() and 0x7F]
                    sumR += (nc shr 16) and 0xFF; sumG += (nc shr 8) and 0xFF; sumB += nc and 0xFF; blendCount++
                }
                if (y + 1 < height && fastAreMiscible(matId, dnId)) {
                    val nc = matBaseColor[dnId.toInt() and 0x7F]
                    sumR += (nc shr 16) and 0xFF; sumG += (nc shr 8) and 0xFF; sumB += nc and 0xFF; blendCount++
                }
                if (blendCount > 0) {
                    val div = 2 + blendCount
                    color = (0xFF shl 24) or ((sumR / div) shl 16) or ((sumG / div) shl 8) or (sumB / div)
                }
            }

            val waveEnergy = (abs(vx[idx]) * 0.28f + abs(vy[idx]) * 0.18f).coerceIn(0f, 0.55f)
            if (waveEnergy > 0.04f) {
                color = lerpColor(color, accent, waveEnergy)
            }

            if (matId == MaterialType.WATER.id && temp > 72f) {
                val boilGlow = ((temp - 72f) / 30f).coerceIn(0f, 0.36f)
                if (((x + y + tickCounter) and 1) == 0) {
                    color = lerpColor(color, 0xFFE0F2FE.toInt(), boilGlow)
                }
            }

            if (aboveEmpty) {
                val caustic = ((x * 5 + y * 3 + (tickCounter shr 2)) and 7) == 0
                color = lerpColor(color, if (caustic) matBrightAccentColor[matIdInt] else accent, if (caustic) 0.78f else 0.62f)
            } else {
                val dnX = x + downDx
                val dnY = y + downDy
                if (dnX in 0 until width && dnY in 0 until height && types[dnY * width + dnX] != emptyId) {
                    color = if (color == matBaseColor[matIdInt]) matInteriorLiquidColor[matIdInt] else lerpColor(color, 0xFF000000.toInt(), 0.10f)
                }
            }

            if (matId == MaterialType.TREE_SAP.id) {
                val honeyFacet = ((x * 5 + y * 9) and 7) == 0
                if (honeyFacet) color = lerpColor(color, 0xFFFEF08A.toInt(), 0.30f)
            } else if (matId == MaterialType.HONEY.id) {
                val honeyFacet = ((x * 7 + y * 13 + (tickCounter shr 3)) and 7) == 0
                if (honeyFacet) color = lerpColor(color, 0xFFFEF08A.toInt(), 0.35f)
            } else if (matId == MaterialType.HYDROCHLORIC_ACID.id || matId == MaterialType.CITRIC_ACID.id ||
                matId == MaterialType.SULFURIC_ACID.id || matId == MaterialType.NITRIC_ACID.id
            ) {
                val microFume = ((x * 11 + y * 17 + (tickCounter shr 2)) and 15) == 0
                if (microFume) color = lerpColor(color, accent, 0.45f)
            }

            if (burning[idx]) {
                val glowColor = when (matFlameStyle[matIdInt].toInt()) {
                    1 -> 0xFFBAE6FD.toInt()
                    2 -> 0xFFF5D0FE.toInt()
                    3 -> 0xFFFFFFFF.toInt()
                    5 -> 0xFF67E8F9.toInt()
                    6 -> 0xFFFEF9C3.toInt()
                    8 -> 0xFF99F6E4.toInt()
                    else -> 0xFFFDE047.toInt()
                }
                color = lerpColor(color, glowColor, 0.62f)
            }
            return color
        }

        when (matId) {
            MaterialType.SOIL.id -> {
                val grain = ((x * 13 + y * 29) and 7) == 0
                val humus = ((x * 7 + y * 11) and 3) == 0
                val wet = (x > 0 && types[idx - 1] == MaterialType.WATER.id) ||
                    (x + 1 < width && types[idx + 1] == MaterialType.WATER.id) ||
                    (y > 0 && types[idx - width] == MaterialType.WATER.id)
                var base = when {
                    grain -> 0xFF3E2723.toInt()
                    humus -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
                if (wet) base = lerpColor(base, 0xFF1C130E.toInt(), 0.38f)
                if (burning[idx]) base = lerpColor(base, burningPowderEmberColor(matId), 0.50f)
                return base
            }
            MaterialType.MUD.id -> {
                val slump = ((x * 5 + y * 17) and 7) == 0
                val grit = ((x * 11 + y * 23) and 3) == 0
                return when {
                    slump -> 0xFF2D1E12.toInt()
                    grit -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
            }
            MaterialType.SNOW.id -> {
                val sparkle = ((x * 17 + y * 31 + (tickCounter shr 2)) and 15) == 0
                val flake = ((x * 7 + y * 13) and 3) == 0
                return when {
                    sparkle -> 0xFFFFFFFF.toInt()
                    flake -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
            }
            MaterialType.CLAY.id -> {
                val wet = (x > 0 && types[idx - 1].let { it == MaterialType.WATER.id || it == MaterialType.HEAVY_BRINE.id }) ||
                    (x + 1 < width && types[idx + 1].let { it == MaterialType.WATER.id || it == MaterialType.HEAVY_BRINE.id }) ||
                    (y > 0 && types[idx - width].let { it == MaterialType.WATER.id || it == MaterialType.HEAVY_BRINE.id })
                val layer = ((y * 3 + x) and 3) == 0
                var base = if (layer) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (wet) base = lerpColor(base, 0xFF451A03.toInt(), 0.34f)
                if (temp > 520f) {
                    val bakeGlow = ((temp - 520f) / 450f).coerceIn(0f, 0.65f)
                    base = lerpColor(base, 0xFFF97316.toInt(), bakeGlow)
                }
                return base
            }
            MaterialType.SALT.id -> {
                val sparkle = ((x * 13 + y * 23 + (tickCounter shr 3)) and 15) == 0
                val crystal = ((x * 5 + y * 11) and 3) == 0
                return when {
                    sparkle -> 0xFFFFFFFF.toInt()
                    crystal -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
            }
            MaterialType.CHALK.id -> {
                val pore = ((x * 7 + y * 13) and 7) == 0
                val speck = ((x * 3 + y * 5) and 3) == 0
                return when {
                    pore -> 0xFFD6CFC2.toInt()
                    speck -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
            }
            MaterialType.POLYACRYLIC.id -> {
                val crystal = ((x * 11 + y * 19) and 7) == 0
                var base = if (crystal) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (burning[idx]) base = lerpColor(base, burningPowderEmberColor(matId), 0.45f)
                return base
            }
            MaterialType.POLYACRYLIC_GEL.id -> {
                val soakedId = flameStyle[idx]
                val soakedInt = soakedId.toInt() and 0x7F
                val liquidTint = if (soakedId != 0.toByte() && matPhaseOrd[soakedInt] == PhaseState.LIQUID.ordinal) {
                    matBaseColor[soakedInt]
                } else {
                    0xFF38BDF8.toInt()
                }
                val baseGel = lerpColor(liquidTint, 0xFFE0F2FE.toInt(), 0.46f)
                val sheen = ((x * 7 + y * 13 + (tickCounter shr 3)) and 7) == 0
                return if (sheen) lerpColor(baseGel, 0xFFFFFFFF.toInt(), 0.35f) else baseGel
            }
            MaterialType.ALUMINUM_DUST.id, MaterialType.TIN.id, MaterialType.TITANIUM_POWDER.id, MaterialType.IRON_FILINGS.id -> {
                val glint = ((x * 13 + y * 29 + (tickCounter shr 2)) and 7) == 0
                var base = if (glint) 0xFFFFFFFF.toInt() else if (((x * 5 + y * 11) and 3) == 0) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (burning[idx]) base = lerpColor(base, burningPowderEmberColor(matId), 0.56f)
                return base
            }
            MaterialType.SOLID_ALUMINUM.id, MaterialType.SOLID_TITANIUM.id, MaterialType.SOLID_GALLIUM.id -> {
                val brushed = (y and 3) == 1
                val sheen = ((x * 3 + y * 11) and 15) == 0
                var base = when {
                    sheen -> 0xFFF8FAFC.toInt()
                    brushed -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
                if (temp > 320f) {
                    val glow = ((temp - 320f) / 480f).coerceIn(0f, 0.75f)
                    base = lerpColor(base, 0xFFF97316.toInt(), glow)
                }
                return base
            }
            MaterialType.SOLID_GOLD.id -> {
                val brushed = ((x + y) and 3) == 0
                val sheen = ((x * 7 + y * 13) and 15) == 0
                var base = when {
                    sheen -> 0xFFFEF9C3.toInt()
                    brushed -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
                if (temp > 480f) {
                    val glow = ((temp - 480f) / 580f).coerceIn(0f, 0.65f)
                    base = lerpColor(base, 0xFFFB923C.toInt(), glow)
                }
                return base
            }
            MaterialType.SOLID_SODIUM.id, MaterialType.SOLID_POTASSIUM.id -> {
                val metallic = ((x * 5 + y * 13) and 7) == 0
                var base = if (metallic) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (temp > 45f) {
                    val warm = ((temp - 45f) / 140f).coerceIn(0f, 0.6f)
                    base = lerpColor(base, 0xFFFB923C.toInt(), warm)
                }
                return base
            }
            MaterialType.DRY_ICE.id -> {
                val frost = ((x * 3 + y * 7 + (tickCounter shr 3)) and 7) == 0
                return if (frost) 0xFFFFFFFF.toInt() else if (((x + y) and 1) == 0) matAccentColor[matIdInt] else matBaseColor[matIdInt]
            }
            MaterialType.PARAFFIN_WAX.id -> {
                val waxy = ((x * 5 + y * 9) and 3) == 0
                var base = if (waxy) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (burning[idx]) base = lerpColor(base, 0xFFFACC15.toInt(), 0.52f)
                return base
            }
            MaterialType.SOLID_COAL.id -> {
                val seam = ((x * 7 + y * 11) and 7) == 0
                var base = if (seam) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (burning[idx] || temp > 260f) {
                    val ember = if (burning[idx]) 0.55f else ((temp - 260f) / 600f).coerceIn(0f, 0.45f)
                    base = lerpColor(base, 0xFFEA580C.toInt(), ember)
                }
                return base
            }
            MaterialType.VULCANIZED_RUBBER.id -> {
                val tread = (((x + y) and 3) == 0)
                var base = if (tread) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (burning[idx]) base = lerpColor(base, 0xFFEA580C.toInt(), 0.48f)
                return base
            }
            MaterialType.URANIUM.id, MaterialType.PLUTONIUM.id, MaterialType.RADIUM.id -> {
                val pulse = ((x * 17 + y * 31 + (tickCounter shr 2)) and 7) == 0
                val hotGlow = ((temp - 120f) / 1600f).coerceIn(0f, 0.7f)
                var base = if (pulse) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (hotGlow > 0.05f) {
                    base = lerpColor(base, matAccentColor[matIdInt], hotGlow)
                }
                return base
            }
            MaterialType.MAGNESIUM_GRAIN.id -> {
                if (burning[idx]) return if (((x + y + tickCounter) and 1) == 0) 0xFFFFFFFF.toInt() else 0xFFE0F2FE.toInt()
                val glint = ((x * 11 + y * 19 + (tickCounter shr 3)) and 7) == 0
                return if (glint) 0xFFFFFFFF.toInt() else matBaseColor[matIdInt]
            }
            MaterialType.BRICK.id -> {
                val isMortar = ((y % 4) == 0) || (((x + (y / 4) * 3) % 6) == 0)
                var base = if (isMortar) 0xFF64748B.toInt() else {
                    val brickTone = (((x + (y / 4) * 3) / 6 + y / 4) and 3)
                    when (brickTone) {
                        0 -> matAccentColor[matIdInt]
                        1 -> lerpColor(matBaseColor[matIdInt], 0xFF7F1D1D.toInt(), 0.28f)
                        else -> matBaseColor[matIdInt]
                    }
                }
                if (temp > 520f) {
                    val glow = ((temp - 520f) / 980f).coerceIn(0f, 0.85f)
                    base = lerpColor(base, 0xFFF97316.toInt(), glow)
                }
                return base
            }
            MaterialType.PLANK.id -> {
                val grain = ((y % 3) == 0 && ((x * 3 + y * 7) and 3) != 0)
                val knot = ((x * 13 + y * 29) and 31) == 0
                var base = when {
                    knot -> lerpColor(matBaseColor[matIdInt], 0xFF451A03.toInt(), 0.45f)
                    grain -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
                if (burning[idx]) {
                    base = lerpColor(base, 0xFFEA580C.toInt(), 0.48f)
                }
                return base
            }
            MaterialType.CONCRETE.id -> {
                val speckle = ((x * 7 + y * 13) and 7) == 0
                val grainDark = ((x * 11 + y * 5) and 15) == 0
                var base = when {
                    speckle -> matAccentColor[matIdInt]
                    grainDark -> lerpColor(matBaseColor[matIdInt], 0xFF000000.toInt(), 0.14f)
                    else -> matBaseColor[matIdInt]
                }
                if (temp > 480f) {
                    val glow = ((temp - 480f) / 1000f).coerceIn(0f, 0.82f)
                    base = lerpColor(base, 0xFFF97316.toInt(), glow)
                }
                return base
            }
            MaterialType.INDESTRUCTIBLE.id -> {
                val armorGrid = (((x + y) and 3) == 0) || (((x - y) and 7) == 0)
                return if (armorGrid) matAccentColor[matIdInt] else matBaseColor[matIdInt]
            }
            MaterialType.TAP.id -> {
                val dispenseId = life[idx]
                val dInt = dispenseId.toInt() and 0x7F
                val dPhaseO = matPhaseOrd[dInt]
                val hasPayload = dPhaseO == PhaseState.LIQUID.ordinal || dPhaseO == PhaseState.POWDER.ordinal
                val rim = ((x and 1) == 0) || ((y and 1) == 0)
                val pulse = ((x + y + (tickCounter shr 2)) and 3) == 0
                val payloadColor = matBaseColor[dInt]
                return when {
                    hasPayload && !rim -> lerpColor(payloadColor, 0xFFFACC15.toInt(), 0.25f)
                    hasPayload && pulse -> lerpColor(0xFFFACC15.toInt(), payloadColor, 0.55f)
                    ((x + y) and 1) == 0 -> 0xFFFACC15.toInt()
                    else -> 0xFFEAB308.toInt()
                }
            }
            MaterialType.EXPLODER.id -> {
                val stripe = ((x + y) and 3) == 0
                val core = ((x and 3) == 2 && (y and 3) == 2 && ((tickCounter shr 3) and 1) == 0)
                return when {
                    core -> 0xFFFFFFFF.toInt()
                    stripe -> matAccentColor[matIdInt]
                    else -> matBaseColor[matIdInt]
                }
            }
            MaterialType.GLASS.id -> {
                val sheen = ((x * 5 + y * 11) and 3) == 0
                val tint = if (sheen) 0xFFE0F2FE.toInt() else matBaseColor[matIdInt]
                val backdrop = sampleTranslucentBackdropArgb(x, y, matId)
                var base = lerpColor(backdrop, tint, 0.30f)
                if (temp > 420f) {
                    val glow = ((temp - 420f) / 850f).coerceIn(0f, 0.82f)
                    base = lerpColor(base, 0xFFF97316.toInt(), glow)
                }
                return base
            }
            MaterialType.CERAMIC.id -> {
                val seam = (x and 3) == 0 || (y and 3) == 0
                val ceramicTint = if (seam) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                val backdrop = sampleTranslucentBackdropArgb(x, y, matId)
                var base = lerpColor(backdrop, ceramicTint, 0.48f)
                if (temp > 900f) {
                    val glow = ((temp - 900f) / 1500f).coerceIn(0f, 0.72f)
                    base = lerpColor(base, 0xFFFB923C.toInt(), glow)
                }
                return base
            }
            MaterialType.COPPER_WALL.id -> {
                val pipeSheen = (y and 3) == 1
                var base = if (pipeSheen) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (temp > 380f) {
                    val glow = ((temp - 380f) / 700f).coerceIn(0f, 0.85f)
                    base = lerpColor(base, 0xFFFACC15.toInt(), glow)
                }
                return base
            }
            MaterialType.OBSIDIAN.id -> {
                val facet = ((x * 5 + y * 17) and 7) == 0
                var base = if (facet) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if (temp > 750f) {
                    val glow = ((temp - 750f) / 900f).coerceIn(0f, 0.75f)
                    base = lerpColor(base, 0xFFEA580C.toInt(), glow)
                }
                return base
            }
            else -> {
                val shimmer = ((x * 5 + y * 11) and 3) == 0
                var base = if (shimmer) matAccentColor[matIdInt] else matBaseColor[matIdInt]
                if ((matId == MaterialType.STEEL.id || matId == MaterialType.BASALT.id || matId == MaterialType.LEAD.id) && temp > 420f) {
                    val glow = ((temp - 420f) / 850f).coerceIn(0f, 0.85f)
                    base = lerpColor(base, 0xFFF97316.toInt(), glow)
                }
                if (burning[idx]) {
                    base = when (matId) {
                        MaterialType.SPARKLER_DUST.id, MaterialType.WHITE_FOUNTAIN_DUST.id ->
                            if ((tickCounter and 1) == 0) 0xFFFEF08A.toInt() else lerpColor(base, 0xFFFFFFFF.toInt(), 0.65f)
                        MaterialType.THERMITE.id -> lerpColor(base, 0xFFFDBA74.toInt(), 0.70f)
                        else -> {
                            val emberFlicker = ((x * 7 + y * 13 + tickCounter) and 3)
                            val emberAmt = if (emberFlicker == 0) 0.50f else 0.24f
                            lerpColor(base, burningPowderEmberColor(matId), emberAmt)
                        }
                    }
                }
                return base
            }
        }
    }

    private fun sampleTranslucentBackdropArgb(x: Int, y: Int, selfId: Byte): Int {
        val w = width
        val h = height
        var rAcc = 0f
        var gAcc = 0f
        var bAcc = 0f
        var wAcc = 0f
        val otherGlassId = if (selfId == MaterialType.GLASS.id) MaterialType.CERAMIC.id else MaterialType.GLASS.id
        val liqOrd = PhaseState.LIQUID.ordinal
        val gasOrd = PhaseState.GAS.ordinal
        for (dy in -2..2) {
            val ny = y + dy
            if (ny !in 0 until h) continue
            val row = ny * w
            for (dx in -2..2) {
                if (dx == 0 && dy == 0) continue
                val d2 = dx * dx + dy * dy
                if (d2 > 5) continue
                val nx = x + dx
                if (nx !in 0 until w) continue
                val nIdx = row + nx
                val nId = types[nIdx]
                if (nId == selfId || nId == otherGlassId) continue
                val distW = if (d2 <= 1) 1.0f else if (d2 == 2) 0.72f else 0.45f
                if (nId == MaterialType.EMPTY.id) {
                    wAcc += distW * 0.35f
                    continue
                }
                val nIdInt = nId.toInt() and 0x7F
                val nPhaseO = matPhaseOrd[nIdInt]
                val c = when {
                    nId == MaterialType.FIRE.id || nId == MaterialType.BLUE_FLAME.id ||
                        nId == MaterialType.CHEMICAL_FLAME.id || nId == MaterialType.SPARK.id -> 0xFFFFB703.toInt()
                    else -> matBaseColor[nIdInt]
                }
                val contentW = when {
                    burning[nIdx] || nId == MaterialType.LAVA.id || nId == MaterialType.MOLTEN_METAL.id -> distW * 1.65f
                    nPhaseO == liqOrd -> distW * 1.40f
                    nPhaseO == gasOrd -> distW * 0.90f
                    else -> distW * 0.75f
                }
                rAcc += ((c ushr 16) and 0xFF) * contentW
                gAcc += ((c ushr 8) and 0xFF) * contentW
                bAcc += (c and 0xFF) * contentW
                wAcc += contentW
            }
        }
        if (wAcc <= 0.001f) return 0xFF000000.toInt()
        val r = (rAcc / wAcc).roundToInt().coerceIn(0, 255)
        val g = (gAcc / wAcc).roundToInt().coerceIn(0, 255)
        val b = (bAcc / wAcc).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun renderThreeStopFlame(tipColor: Int, midColor: Int, coreColor: Int, ttl: Float): Int {
        return if (ttl < 0.45f) {
            lerpColor(tipColor, midColor, ttl / 0.45f)
        } else {
            lerpColor(midColor, coreColor, (ttl - 0.45f) / 0.55f)
        }
    }

    private fun temperatureToThermalArgb(temp: Float, occupied: Boolean): Int {
        if (!occupied) return 0xFF000000.toInt()
        return when {
            temp < -100f -> lerpColor(0xFF1E1B4B.toInt(), 0xFF38BDF8.toInt(), ((temp + 220f) / 120f).coerceIn(0f, 1f))
            temp < 25f -> lerpColor(0xFF38BDF8.toInt(), 0xFF10B981.toInt(), ((temp + 100f) / 125f).coerceIn(0f, 1f))
            temp < 250f -> lerpColor(0xFF10B981.toInt(), 0xFFF59E0B.toInt(), ((temp - 25f) / 225f).coerceIn(0f, 1f))
            temp < 1000f -> lerpColor(0xFFF59E0B.toInt(), 0xFFEF4444.toInt(), ((temp - 250f) / 750f).coerceIn(0f, 1f))
            else -> lerpColor(0xFFEF4444.toInt(), 0xFFFFFFFF.toInt(), ((temp - 1000f) / 1200f).coerceIn(0f, 1f))
        }
    }

    private fun lerpColor(c1: Int, c2: Int, t: Float): Int {
        if (c1 == c2) return c1
        val alpha = (t.coerceIn(0f, 1f) * 256f).toInt()
        if (alpha <= 0) return c1
        if (alpha >= 256) return c2
        val inv = 256 - alpha
        val rb = ((((c1 and 0x00FF00FF) * inv) + ((c2 and 0x00FF00FF) * alpha)) ushr 8) and 0x00FF00FF
        val g = ((((c1 and 0x0000FF00) * inv) + ((c2 and 0x0000FF00) * alpha)) ushr 8) and 0x0000FF00
        return (0xFF shl 24) or rb or g
    }

    private object ColorPaletteHelper {
        fun brighten(c: Int): Int {
            val r = min(255, ((c shr 16) and 0xFF) + 32)
            val g = min(255, ((c shr 8) and 0xFF) + 32)
            val b = min(255, (c and 0xFF) + 32)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
}
