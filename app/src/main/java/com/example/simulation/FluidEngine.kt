package com.example.simulation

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
    val moltenParentMaterialId: Byte? = moltenParentMaterial?.id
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
    val pixelBuffer = IntArray(renderSize)

    var ambientTempC: Float = 22f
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
    private val rng = Random(42)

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
        clear()
        val count = min(size, loadedTypes.size)
        System.arraycopy(loadedTypes, 0, types, 0, count)
        System.arraycopy(loadedTemps, 0, temps, 0, count)
        System.arraycopy(loadedLife, 0, life, 0, count)
        for (i in 0 until count) {
            val id = types[i]
            if (MaterialCatalog.isFlammable(id)) {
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

    private fun dominantDownOffsets(): IntArray {
        val gx = gravityX
        val gy = gravityY
        val mag = abs(gx) + abs(gy)
        if (mag < 0.08f) return intArrayOf(0, 1)
        return if (abs(gy) >= abs(gx)) {
            intArrayOf(0, if (gy >= 0f) 1 else -1)
        } else {
            intArrayOf(if (gx >= 0f) 1 else -1, 0)
        }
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
        var addedCount = 0
        val clampedR = radiusCells.coerceAtLeast(0f)
        val maxR = kotlin.math.ceil(clampedR.toDouble()).toInt()
        val rSq = clampedR * clampedR
        for (dy in -maxR..maxR) {
            val y = centerY + dy
            if (y !in 0 until height) continue
            for (dx in -maxR..maxR) {
                val x = centerX + dx
                if (x !in 0 until width) continue
                if ((dx * dx + dy * dy).toFloat() <= rSq) {
                    val idx = y * width + x
                    if (erase) {
                        clearCell(idx)
                    } else {
                        val existingId = types[idx]
                        val existingPhase = MaterialCatalog.phase(existingId)
                        when (materialId) {
                            MaterialType.FIRE.id, MaterialType.BLUE_FLAME.id, MaterialType.CHEMICAL_FLAME.id -> {
                                val fStyle: Byte = when (materialId) {
                                    MaterialType.BLUE_FLAME.id -> 1
                                    MaterialType.CHEMICAL_FLAME.id -> 8
                                    else -> 0
                                }
                                val heatAdd = if (materialId == MaterialType.BLUE_FLAME.id) 185f else 95f
                                val matDefTemp = MaterialCatalog.defaultTempC(materialId)
                                val down = dominantDownOffsets()
                                val riseVx = if (abs(gravityX) + abs(gravityY) >= 0.08f) -down[0] * 0.65f else 0f
                                val riseVy = if (abs(gravityX) + abs(gravityY) >= 0.08f) -down[1] * (if (materialId == MaterialType.BLUE_FLAME.id) 0.95f else 0.7f) else 0f
                                when {
                                    existingId == MaterialType.EMPTY.id || existingPhase == PhaseState.GAS -> {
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
                                        vy[idx] -= down[1] * 0.8f
                                    }
                                    existingId == MaterialType.ICE.id -> {
                                        temps[idx] = max(temps[idx] + if (materialId == MaterialType.BLUE_FLAME.id) 65f else 40f, 12f)
                                    }
                                    MaterialCatalog.flashPointC(existingId) != null -> {
                                        igniteMaterialCell(x, y, idx, existingId)
                                    }
                                    else -> {
                                        temps[idx] = min(2200f, temps[idx] + heatAdd)
                                    }
                                }
                            }
                            MaterialType.SPARK.id -> {
                                if (existingId == MaterialType.EMPTY.id || existingPhase == PhaseState.GAS) {
                                    if (existingId != MaterialType.SPARK.id) addedCount++
                                    val down = dominantDownOffsets()
                                    spawnSparkCell(
                                        idx = idx,
                                        initVx = (rng.nextFloat() - 0.5f) * 3.4f - down[0] * 1.4f,
                                        initVy = -down[1] * (1.2f + rng.nextFloat() * 2.2f) + (rng.nextFloat() - 0.5f) * 0.8f,
                                        style = rng.nextInt(0, 7).toByte(),
                                        tempC = 1550f
                                    )
                                } else if (MaterialCatalog.flashPointC(existingId) != null) {
                                    igniteMaterialCell(x, y, idx, existingId)
                                } else {
                                    temps[idx] = min(1800f, temps[idx] + 140f)
                                }
                            }
                            else -> {
                                if (existingId != materialId && existingPhase != PhaseState.SOLID) {
                                    addedCount++
                                    val matPhase = MaterialCatalog.phase(materialId)
                                    val needsFuel = matPhase == PhaseState.LIQUID || matPhase == PhaseState.POWDER || MaterialCatalog.isFlammable(materialId)
                                    val down = dominantDownOffsets()
                                    types[idx] = materialId
                                    temps[idx] = MaterialCatalog.defaultTempC(materialId)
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
                                        MaterialCatalog.flameColorStyle(materialId)
                                    }
                                    vx[idx] = if (matPhase == PhaseState.POWDER) (rng.nextFloat() - 0.5f) * 0.25f + down[0] * 0.45f else down[0] * 0.55f
                                    vy[idx] = if (matPhase == PhaseState.LIQUID || matPhase == PhaseState.POWDER) down[1] * 0.65f else 0f
                                    fracX[idx] = 0f
                                    fracY[idx] = 0f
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
        val flash = MaterialCatalog.flashPointC(existingId) ?: return
        val autoIgn = MaterialCatalog.autoIgnitionC(existingId) ?: (flash + 180f)
        val existingPhase = MaterialCatalog.phase(existingId)
        val isOx = MaterialCatalog.isOxidizer(existingId)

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
                if (MaterialCatalog.flashPointC(nId) != null) {
                    temps[nIdx] = max(temps[nIdx] + 75f, flash + 35f)
                }
            }
        }

        if (existingPhase == PhaseState.LIQUID && !isOx) {
            // Gently warm liquid oil so submerged pockets buoyantly rise instead of flashing or vaporizing instantly
            temps[idx] = max(temps[idx] + 150f, autoIgn + 55f)
            if (hasSurface) {
                burning[idx] = true
                if (fuelRemainder[idx] <= 0f) fuelRemainder[idx] = 100f
            }
        } else {
            val targetHeat = max(autoIgn + 55f, flash + 85f)
            temps[idx] = max(temps[idx] + 180f, targetHeat)
            if (hasSurface || isOx || existingPhase == PhaseState.POWDER) {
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
        return true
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
            MaterialType.TIN.id -> candidate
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
        MaterialType.SODIUM.id -> 92f
        MaterialType.LITHIUM.id -> 172f
        MaterialType.TIN.id -> 228f
        MaterialType.LEAD.id -> 320f
        MaterialType.PLUTONIUM.id -> 628f
        MaterialType.MAGNESIUM_GRAIN.id -> 638f
        MaterialType.ALUMINUM_DUST.id -> 648f
        MaterialType.RADIUM.id -> 688f
        MaterialType.COPPER_WALL.id -> 1065f
        MaterialType.URANIUM.id -> 1115f
        else -> 1345f
    }

    private fun lavaFreezeTargetAndTemp(parentId: Byte): Pair<Byte, Float> = when (parentId) {
        MaterialType.BRICK.id -> MaterialType.BRICK.id to 900f
        MaterialType.CONCRETE.id -> MaterialType.CONCRETE.id to 950f
        MaterialType.OBSIDIAN.id -> MaterialType.OBSIDIAN.id to 950f
        MaterialType.GLASS.id -> MaterialType.GLASS.id to 1100f
        MaterialType.CERAMIC.id -> MaterialType.CERAMIC.id to 1450f
        else -> MaterialType.BASALT.id to 650f
    }

    private fun effectiveCellDensity(idx: Int, matId: Byte): Float {
        if (matId == MaterialType.MOLTEN_METAL.id) {
            val parentId = resolveMoltenMetalParentId(idx)
            return (MaterialCatalog.density(parentId) * 0.94f).coerceIn(0.45f, 19.5f)
        }
        return MaterialCatalog.density(matId)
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
            moltenParentMaterialId = moltenParentId
        )
    }

    fun step() {
        tickCounter++
        shockwavesThisTick = 0
        if (tickCounter == Int.MAX_VALUE) {
            tickCounter = 1
            stampedTick.fill(0)
        }

        stepTaps()
        stepThermodynamics()
        stepFluidKinematics()
        stepWavePropagationAndHeavyMixing()
        recomputeStats()
    }

    private fun stepTaps() {
        val w = width
        val h = height
        val down = dominantDownOffsets()
        val dxDown = down[0]
        val dyDown = down[1]
        val perpX = if (dyDown != 0) 1 else 0
        val perpY = if (dxDown != 0) 1 else 0

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val idx = rowOffset + x
                if (types[idx] != MaterialType.TAP.id) continue
                val dispenseId = life[idx]
                val dispensePhase = MaterialCatalog.phase(dispenseId)
                if (dispensePhase != PhaseState.LIQUID && dispensePhase != PhaseState.POWDER) continue

                // Staggered continuous stream (~1 drop every 2 ticks per exposed tap cell)
                if (((x * 3 + y * 5 + tickCounter) and 1) != 0) continue

                val outX = x + dxDown
                val outY = y + dyDown
                if (outX in 0 until w && outY in 0 until h) {
                    val outIdx = outY * w + outX
                    val outId = types[outIdx]
                    if (outId == MaterialType.TAP.id) continue
                    val outPhase = MaterialCatalog.phase(outId)
                    if (outId == MaterialType.EMPTY.id || outPhase == PhaseState.GAS) {
                        val jitter = (rng.nextFloat() - 0.5f) * 0.24f
                        val initVx = dxDown * 0.72f + perpX * jitter
                        val initVy = dyDown * 0.72f + perpY * jitter
                        spawnTapCell(outIdx, dispenseId, initVx, initVy)
                        continue
                    }
                    // If resting directly against a solid non-tap barrier along gravity, allow perpendicular side-spout emission
                    if (outPhase == PhaseState.SOLID) {
                        val sx1 = x - perpX
                        val sy1 = y - perpY
                        val sx2 = x + perpX
                        val sy2 = y + perpY
                        val s1Ok = sx1 in 0 until w && sy1 in 0 until h && types[sy1 * w + sx1].let { it == MaterialType.EMPTY.id || MaterialCatalog.phase(it) == PhaseState.GAS }
                        val s2Ok = sx2 in 0 until w && sy2 in 0 until h && types[sy2 * w + sx2].let { it == MaterialType.EMPTY.id || MaterialCatalog.phase(it) == PhaseState.GAS }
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
                    val s1Ok = sx1 in 0 until w && sy1 in 0 until h && types[sy1 * w + sx1].let { it == MaterialType.EMPTY.id || MaterialCatalog.phase(it) == PhaseState.GAS }
                    val s2Ok = sx2 in 0 until w && sy2 in 0 until h && types[sy2 * w + sx2].let { it == MaterialType.EMPTY.id || MaterialCatalog.phase(it) == PhaseState.GAS }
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
        types[outIdx] = dispenseId
        temps[outIdx] = MaterialCatalog.defaultTempC(dispenseId)
        life[outIdx] = 100
        fuelRemainder[outIdx] = 100f
        burning[outIdx] = false
        noCraftMask[outIdx] = false
        flameStyle[outIdx] = MaterialCatalog.flameColorStyle(dispenseId)
        vx[outIdx] = initVx
        vy[outIdx] = initVy
        fracX[outIdx] = 0f
        fracY[outIdx] = 0f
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

        val gx = gravityX
        val gy = gravityY
        val gMag = sqrt(gx * gx + gy * gy)
        val hasGrav = gMag >= 0.08f
        val gNx = if (hasGrav) gx / gMag else 0f
        val gNy = if (hasGrav) gy / gMag else 1f
        val down = dominantDownOffsets()
        val downDx = down[0]
        val downDy = down[1]
        val upDx = -downDx
        val upDy = -downDy
        val perpX = if (upDy != 0) 1 else 0
        val perpY = if (upDx != 0) 1 else 0

        for (y in 0 until h) {
            val rowOffset = y * w
            val inCoolZone = when {
                !hasGrav -> (y < h / 4 || y > 3 * h / 4 || xEdgeCool(0, w))
                abs(upDy) >= abs(upDx) -> if (upDy < 0) y < h / 3 else y > (2 * h) / 3
                else -> false
            }
            for (x in 0 until w) {
                val idx = rowOffset + x
                val matId = types[idx]
                var temp = temps[idx]

                if (matId == MaterialType.EMPTY.id) {
                    temps[idx] = temp + (amb - temp) * 0.06f
                    continue
                }

                val mat = MaterialCatalog.enumOrNull(matId)
                val matPhase = MaterialCatalog.phase(matId)
                val effectiveInCoolZone = when {
                    !hasGrav -> true
                    abs(upDy) >= abs(upDx) -> inCoolZone
                    else -> if (upDx < 0) x < w / 3 else x > (2 * w) / 3
                }

                when (mat) {
                    MaterialType.TORCH -> {
                        temp = 1800f
                        temps[idx] = 1800f
                        val ux = x + upDx
                        val uy = y + upDy
                        if (ux in 0 until w && uy in 0 until h) {
                            val up = uy * w + ux
                            if (types[up] == MaterialType.EMPTY.id && rng.nextFloat() < 0.25f) {
                                types[up] = MaterialType.FIRE.id
                                temps[up] = 900f
                                life[up] = rng.nextInt(16, 30).toByte()
                                flameStyle[up] = 0
                            }
                        }
                    }
                    MaterialType.LAVA -> {
                        if (temp > 750f && rng.nextFloat() < 0.008f) {
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h) {
                                val up = uy * w + ux
                                if (types[up] == MaterialType.EMPTY.id) {
                                    types[up] = MaterialType.FIRE.id
                                    temps[up] = 650f
                                    life[up] = rng.nextInt(10, 18).toByte()
                                    flameStyle[up] = 4
                                }
                            }
                        }
                    }
                    MaterialType.HYDROX -> temp += (-190f - temp) * 0.02f
                    MaterialType.LOX -> temp += (-183f - temp) * 0.015f
                    MaterialType.LIQUID_NITROGEN -> temp += (-196f - temp) * 0.025f
                    MaterialType.LIQUID_METHANE -> temp += (-162f - temp) * 0.015f
                    MaterialType.SUPERFLUID_HE -> temp += (-269f - temp) * 0.04f
                    else -> Unit
                }

                var hasAdjacentFlame = false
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

                val cond = MaterialCatalog.thermalConductivity(matId)
                val invCp = 1f / MaterialCatalog.specificHeat(matId).coerceAtLeast(0.12f)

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
                    val nMat = MaterialCatalog.enumOrNull(nId)
                    val nTemp = temps[nIdx]

                    val pairCond = min(cond, MaterialCatalog.thermalConductivity(nId)) * 0.25f
                    val dT = nTemp - temp
                    if (dT.isFinite()) {
                        val kA = (pairCond * invCp).coerceAtMost(0.18f)
                        val kB = (pairCond / MaterialCatalog.specificHeat(nId).coerceAtLeast(0.12f)).coerceAtMost(0.18f)
                        temp += dT * kA
                        temps[nIdx] = (nTemp - dT * kB).coerceIn(-273f, 3200f)
                    }

                    if (nId == MaterialType.EMPTY.id || nId == MaterialType.STEAM.id || nId == MaterialType.CRYO_MIST.id ||
                        nId == MaterialType.SMOKE.id || nId == MaterialType.ROCKET_PLUME.id ||
                        nId == MaterialType.FIRE.id || nId == MaterialType.BLUE_FLAME.id || nId == MaterialType.CHEMICAL_FLAME.id || nId == MaterialType.SPARK.id
                    ) {
                        val gravDot = (nx - x) * gNx + (ny - y) * gNy
                        if (!hasGrav || gravDot <= 0.20f || nId == MaterialType.FIRE.id || nId == MaterialType.BLUE_FLAME.id || nId == MaterialType.CHEMICAL_FLAME.id || nId == MaterialType.SPARK.id) {
                            hasAirOrGasContact = true
                        }
                    }
                    if (nId == MaterialType.FIRE.id || nId == MaterialType.BLUE_FLAME.id || nId == MaterialType.CHEMICAL_FLAME.id ||
                        nId == MaterialType.ROCKET_PLUME.id || nId == MaterialType.TORCH.id || nId == MaterialType.LAVA.id ||
                        nId == MaterialType.MOLTEN_METAL.id || burning[nIdx]
                    ) {
                        hasAdjacentFlame = true
                    }
                    if (nId == MaterialType.SPARK.id) {
                        hasAdjacentSpark = true
                        hasAdjacentFlame = true
                    }
                    if (nId != matId && MaterialCatalog.isOxidizer(nId)) hasAdjacentOxidizer = true
                    if (nId == MaterialType.STEEL.id || nId == MaterialType.LAVA.id || nId == MaterialType.TORCH.id ||
                        (nId == MaterialType.MOLTEN_METAL.id && resolveMoltenMetalParentId(nIdx) == MaterialType.STEEL.id)
                    ) hasAdjacentCatalyst = true
                    if (nId == MaterialType.WATER.id || nId == MaterialType.ICE.id || nId == MaterialType.LIQUID_NITROGEN.id || nId == MaterialType.SUPERFLUID_HE.id) {
                        hasAdjacentWater = true
                        hasCoolSurface = true
                    } else if (MaterialCatalog.phase(nId) == PhaseState.SOLID && nTemp < amb + 25f) {
                        hasCoolSurface = true
                    }
                    if (nId == MaterialType.WATER.id || nId == MaterialType.ICE.id || nId == MaterialType.STEAM.id || nId == MaterialType.NITRIC_ACID.id || nId == MaterialType.PEROXIDE.id) {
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
                    if (matId == MaterialType.HYDRAZINE.id && (nId == MaterialType.LOX.id || nId == MaterialType.NITRIC_ACID.id || nId == MaterialType.PEROXIDE.id)) {
                        igniteToPlume(idx, 2300f)
                        igniteToPlume(nIdx, 2300f)
                        break
                    }

                    // Nitric acid corrosion (never corrodes Glass, Ceramic, Lead, Obsidian, or Indestructible)
                    if (matId == MaterialType.NITRIC_ACID.id &&
                        (nId == MaterialType.STEEL.id || nId == MaterialType.BASALT.id || nId == MaterialType.COPPER_WALL.id || nId == MaterialType.CONCRETE.id) &&
                        rng.nextFloat() < (if (nId == MaterialType.CONCRETE.id) 0.002f else 0.006f)
                    ) {
                        types[nIdx] = MaterialType.SMOKE.id
                        temps[nIdx] = 95f
                        life[nIdx] = 22
                        burning[nIdx] = false
                        temp += 35f
                    }

                    // Thermite / Magnesium extreme heat melts metals and walls into their exact molten state
                    if ((matId == MaterialType.THERMITE.id || matId == MaterialType.MAGNESIUM_GRAIN.id) && burning[idx] &&
                        (nId == MaterialType.STEEL.id || nId == MaterialType.COPPER_WALL.id || nId == MaterialType.LEAD.id ||
                            nId == MaterialType.BASALT.id || nId == MaterialType.BRICK.id || nId == MaterialType.CONCRETE.id) &&
                        temps[nIdx] >= 1220f && rng.nextFloat() < 0.08f
                    ) {
                        val isMetal = nId == MaterialType.STEEL.id || nId == MaterialType.COPPER_WALL.id || nId == MaterialType.LEAD.id
                        types[nIdx] = if (isMetal) MaterialType.MOLTEN_METAL.id else MaterialType.LAVA.id
                        life[nIdx] = nId
                        flameStyle[nIdx] = nId
                        burning[nIdx] = false
                        fuelRemainder[nIdx] = 0f
                        temps[nIdx] = max(temps[nIdx], 1400f)
                        vx[nIdx] = 0f
                        vy[nIdx] = downDy * 0.2f
                    }
                }

                // Ambient thermal relaxation (gases cool briskly especially near chamber roof/cool walls in current gravity!)
                when (mat) {
                    MaterialType.STEAM -> {
                        val topCoolBoost = if (effectiveInCoolZone || hasCoolSurface) 1.9f else 0.75f
                        temp += (amb - temp) * 0.030f - topCoolBoost
                    }
                    MaterialType.SMOKE -> {
                        temp += (amb - temp) * 0.045f
                    }
                    MaterialType.TORCH -> Unit
                    else -> {
                        temp += (amb - temp) * 0.002f
                    }
                }

                if (!temp.isFinite()) temp = amb
                temp = temp.coerceIn(-273f, 3200f)
                temps[idx] = temp

                // Sandbox Powder Crafting Combinations (when base powders tumble & settle together)
                if (doCraftPass && matPhase == PhaseState.POWDER && mat != null && !burning[idx] && !noCraftMask[idx] && !hasAdjacentWater) {
                    if (life[idx] > 86) {
                        life[idx] = (life[idx].toInt() - 1).toByte()
                    } else if (((x + y + (tickCounter ushr 1)) and 3) == 0) {
                        if (tryCraftPowderAt(x, y, idx, mat)) {
                            continue
                        }
                    }
                }

                when (mat) {
                    MaterialType.FIRE, MaterialType.BLUE_FLAME, MaterialType.CHEMICAL_FLAME -> {
                        val rem = life[idx].toInt() - 1
                        if (hasAdjacentCopper && mat == MaterialType.FIRE) {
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
                                            temps[nIdx] += if (mat == MaterialType.BLUE_FLAME) 42f else 26f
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
                            val floorTemp = when (mat) {
                                MaterialType.BLUE_FLAME -> 980f
                                MaterialType.CHEMICAL_FLAME -> 760f
                                else -> 520f
                            }
                            temps[idx] = max(temp * 0.985f, floorTemp)
                        }
                    }
                    MaterialType.SPARK -> {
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
                    MaterialType.ROCKET_PLUME -> {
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
                    MaterialType.STEAM -> {
                        if (temp <= 96f || hasAdjacentWater) {
                            types[idx] = MaterialType.WATER.id
                            temps[idx] = min(temp, 85f)
                            life[idx] = 100
                            fuelRemainder[idx] = 100f
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.6f
                        }
                    }
                    MaterialType.MOLTEN_METAL -> {
                        val parentId = resolveMoltenMetalParentId(idx)
                        // Radioactive metals retain decay / fission activity while liquid!
                        when (parentId) {
                            MaterialType.URANIUM.id -> {
                                val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                                val fissionBoost = if (radioNeighbors >= 2) radioNeighbors * 16f else 0f
                                temp = min(2200f, temp + (1.4f + fissionBoost) * shieldFactor)
                                temps[idx] = temp
                                if (!hasAdjacentLead && ((radioNeighbors >= 2 && rng.nextFloat() < 0.045f) || rng.nextFloat() < 0.005f)) {
                                    emitRadiationSpark(x, y, style = 8, tempC = 1450f)
                                }
                            }
                            MaterialType.PLUTONIUM.id -> {
                                val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                                val fissionBoost = if (radioNeighbors >= 1) (radioNeighbors + 1) * 26f else 0f
                                temp = min(2850f, temp + (3.8f + fissionBoost) * shieldFactor)
                                temps[idx] = temp
                                if (!hasAdjacentLead && ((radioNeighbors >= 1 && rng.nextFloat() < 0.08f) || rng.nextFloat() < 0.012f)) {
                                    emitRadiationSpark(x, y, style = 3, tempC = 1850f)
                                }
                            }
                            MaterialType.RADIUM.id -> {
                                val shieldFactor = if (hasAdjacentLead) 0.25f else 1.0f
                                if (temp < 320f) {
                                    temp = min(320f, temp + 2.6f * shieldFactor)
                                    temps[idx] = temp
                                }
                                if (!hasAdjacentLead && rng.nextFloat() < 0.014f) {
                                    emitRadiationSpark(x, y, style = 8, tempC = 920f)
                                }
                            }
                        }

                        val freezeTemp = moltenMetalFreezePointC(parentId)
                        if (temp <= freezeTemp) {
                            val isFlammableMetal = MaterialCatalog.isFlammable(parentId)
                            val isPowder = MaterialCatalog.phase(parentId) == PhaseState.POWDER
                            types[idx] = parentId
                            burning[idx] = false
                            life[idx] = if (isFlammableMetal || isPowder) 100 else 0
                            fuelRemainder[idx] = if (isFlammableMetal || isPowder) 100f else 0f
                            flameStyle[idx] = MaterialCatalog.flameColorStyle(parentId)
                            vx[idx] = if (isPowder) vx[idx] * 0.25f else 0f
                            vy[idx] = if (isPowder) vy[idx] * 0.25f else 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                        }
                    }
                    MaterialType.SMOKE, MaterialType.CRYO_MIST -> {
                        val rem = life[idx].toInt() - 1
                        if (rem <= 0) clearCell(idx) else life[idx] = rem.toByte()
                    }
                    MaterialType.WATER -> {
                        if (temp >= 100f) {
                            types[idx] = MaterialType.STEAM.id
                            temps[idx] = min(temp, 165f)
                            life[idx] = rng.nextInt(60, 100).toByte()
                            burning[idx] = false
                            vx[idx] = upDx * 0.5f
                            vy[idx] = upDy * 0.7f
                        } else if (temp <= 0f) {
                            types[idx] = MaterialType.ICE.id
                            temps[idx] = -2f
                            life[idx] = 0
                            vx[idx] = 0f
                            vy[idx] = 0f
                        }
                    }
                    MaterialType.ICE -> {
                        if (temp >= 2f) {
                            types[idx] = MaterialType.WATER.id
                            temps[idx] = 4f
                            life[idx] = 100
                        }
                    }
                    MaterialType.LAVA -> {
                        val parentId = resolveLavaParentId(idx)
                        val (freezeId, freezeTemp) = lavaFreezeTargetAndTemp(parentId)
                        if (temp <= freezeTemp) {
                            types[idx] = freezeId
                            life[idx] = 0
                            flameStyle[idx] = MaterialCatalog.flameColorStyle(freezeId)
                            vx[idx] = 0f
                            vy[idx] = 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                        }
                    }
                    MaterialType.BASALT -> {
                        if (temp >= 1280f) {
                            types[idx] = MaterialType.LAVA.id
                            life[idx] = MaterialType.BASALT.id
                            flameStyle[idx] = MaterialType.BASALT.id
                        }
                    }
                    MaterialType.STEEL -> {
                        if (temp >= 1370f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1390f)
                            life[idx] = MaterialType.STEEL.id
                            flameStyle[idx] = MaterialType.STEEL.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.LEAD -> {
                        if (temp >= 328f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 342f)
                            life[idx] = MaterialType.LEAD.id
                            flameStyle[idx] = MaterialType.LEAD.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.CONCRETE -> {
                        if (temp >= 1650f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 1660f)
                            life[idx] = MaterialType.CONCRETE.id
                            flameStyle[idx] = MaterialType.CONCRETE.id
                        }
                    }
                    MaterialType.BRICK -> {
                        if (temp >= 1520f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 1535f)
                            life[idx] = MaterialType.BRICK.id
                            flameStyle[idx] = MaterialType.BRICK.id
                        }
                    }
                    MaterialType.COPPER_WALL -> {
                        if (temp >= 1085f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1110f)
                            life[idx] = MaterialType.COPPER_WALL.id
                            flameStyle[idx] = MaterialType.COPPER_WALL.id
                            vx[idx] = 0f
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.CERAMIC -> {
                        if (temp >= 2500f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 2515f)
                            life[idx] = MaterialType.CERAMIC.id
                            flameStyle[idx] = MaterialType.CERAMIC.id
                        }
                    }
                    MaterialType.OBSIDIAN -> {
                        if (temp >= 1650f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 1665f)
                            life[idx] = MaterialType.OBSIDIAN.id
                            flameStyle[idx] = MaterialType.OBSIDIAN.id
                        }
                    }
                    MaterialType.INDESTRUCTIBLE -> {
                        burning[idx] = false
                    }
                    MaterialType.TAP -> {
                        burning[idx] = false
                    }
                    MaterialType.EXPLODER -> {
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
                    MaterialType.SAND -> {
                        if (temp >= 1450f) {
                            types[idx] = MaterialType.GLASS.id
                            temps[idx] = temp.coerceAtMost(1650f)
                            vx[idx] = 0f
                            vy[idx] = 0f
                            fracX[idx] = 0f
                            fracY[idx] = 0f
                        }
                    }
                    MaterialType.GLASS -> {
                        if (temp >= 1850f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = max(temp, 1865f)
                            life[idx] = MaterialType.GLASS.id
                            flameStyle[idx] = MaterialType.GLASS.id
                        }
                    }
                    MaterialType.TIN -> {
                        if (temp >= 232f) {
                            types[idx] = MaterialType.MOLTEN_TIN.id
                            temps[idx] = max(temp, 245f)
                            life[idx] = 100
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.MOLTEN_TIN -> {
                        if (temp <= 228f) {
                            types[idx] = MaterialType.TIN.id
                            life[idx] = 100
                            vx[idx] *= 0.25f
                            vy[idx] *= 0.25f
                        }
                    }
                    MaterialType.URANIUM -> {
                        val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                        val fissionBoost = if (radioNeighbors >= 2) radioNeighbors * 16f else 0f
                        temp = min(2200f, temp + (1.4f + fissionBoost) * shieldFactor)
                        temps[idx] = temp
                        if (!hasAdjacentLead && ((radioNeighbors >= 2 && rng.nextFloat() < 0.045f) || rng.nextFloat() < 0.005f)) {
                            emitRadiationSpark(x, y, style = 8, tempC = 1450f)
                        }
                        if (temp >= 1132f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 1148f)
                            life[idx] = MaterialType.URANIUM.id
                            flameStyle[idx] = MaterialType.URANIUM.id
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.PLUTONIUM -> {
                        val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                        val fissionBoost = if (radioNeighbors >= 1) (radioNeighbors + 1) * 26f else 0f
                        temp = min(2850f, temp + (3.8f + fissionBoost) * shieldFactor)
                        temps[idx] = temp
                        if (!hasAdjacentLead && ((radioNeighbors >= 1 && rng.nextFloat() < 0.08f) || rng.nextFloat() < 0.012f)) {
                            emitRadiationSpark(x, y, style = 3, tempC = 1850f)
                        }
                        if (temp >= 640f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 658f)
                            life[idx] = MaterialType.PLUTONIUM.id
                            flameStyle[idx] = MaterialType.PLUTONIUM.id
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.RADIUM -> {
                        val shieldFactor = if (hasAdjacentLead) 0.25f else 1.0f
                        if (temp < 320f) {
                            temp = min(320f, temp + 2.6f * shieldFactor)
                            temps[idx] = temp
                        }
                        if (!hasAdjacentLead && rng.nextFloat() < 0.014f) {
                            emitRadiationSpark(x, y, style = 8, tempC = 920f)
                        }
                        if (temp >= 700f) {
                            types[idx] = MaterialType.MOLTEN_METAL.id
                            temps[idx] = max(temp, 718f)
                            life[idx] = MaterialType.RADIUM.id
                            flameStyle[idx] = MaterialType.RADIUM.id
                            vy[idx] = downDy * 0.25f
                        }
                    }
                    MaterialType.PEROXIDE -> {
                        if (temp >= 140f || (hasAdjacentCatalyst && rng.nextFloat() < 0.07f)) {
                            types[idx] = MaterialType.STEAM.id
                            temps[idx] = 220f
                            life[idx] = rng.nextInt(50, 85).toByte()
                        }
                    }
                    MaterialType.LIQUID_NITROGEN, MaterialType.SUPERFLUID_HE, MaterialType.LOX -> {
                        val boil = mat.boilingPointC ?: -190f
                        if (temp >= boil + 15f && rng.nextFloat() < 0.035f) {
                            val ux = x + upDx
                            val uy = y + upDy
                            if (ux in 0 until w && uy in 0 until h && types[uy * w + ux] == MaterialType.EMPTY.id && mat == MaterialType.LOX) {
                                val upIdx = uy * w + ux
                                types[upIdx] = MaterialType.CRYO_MIST.id
                                temps[upIdx] = -145f
                                life[upIdx] = rng.nextInt(28, 48).toByte()
                                vx[upIdx] = upDx * 0.4f
                                vy[upIdx] = upDy * 0.4f
                            } else if (mat != MaterialType.LOX) {
                                types[idx] = MaterialType.CRYO_MIST.id
                                temps[idx] = -140f
                                life[idx] = rng.nextInt(28, 50).toByte()
                            }
                        }
                    }
                    else -> {
                        // Violent Alkali Metal + Water / Acid reactions!
                        if (matId == MaterialType.SODIUM.id && hasAdjacentAlkaliTrigger) {
                            burning[idx] = false
                            fuelRemainder[idx] = 0f
                            triggerShockwave(x, y, idx, radius = 3, force = 1.9f, isFlash = false)
                            continue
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

                        // Metal powders melt smoothly when heated past melting point without burning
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

                        val flash = MaterialCatalog.flashPointC(matId)
                        val autoIgn = MaterialCatalog.autoIgnitionC(matId)
                        val burnRate = MaterialCatalog.burnRatePerTick(matId)

                        if (flash != null && autoIgn != null && burnRate > 0f) {
                            val isMatOxidizer = MaterialCatalog.isOxidizer(matId)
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
                                val heatBoost = if (hasAdjacentSpark) 95f else if (matPhase == PhaseState.LIQUID && !isMatOxidizer) 24f else 45f
                                temp = min(3200f, temp + heatBoost)
                                temps[idx] = temp
                            }

                            val hasOxygen = hasAirOrGasContact || isMatOxidizer || hasAdjacentOxidizer || matPhase == PhaseState.POWDER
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
                                val isRocketCombustion = matId == MaterialType.HYDROX.id || (hasAdjacentOxidizer && MaterialCatalog.isRocketPropellant(matId))
                                val oxidizerBoost = if (hasAdjacentOxidizer && matPhase == PhaseState.POWDER) 1.5f else 1.0f
                                // Oils burn calmly & slowly top-down rather than flash-vanishing in seconds
                                val liquidBurnScale = if (matPhase == PhaseState.LIQUID && !isRocketCombustion && !isMatOxidizer) 0.055f else 1.0f
                                val rateMultiplier = (if (isRocketCombustion) 3.0f else 1.0f) * oxidizerBoost * liquidBurnScale
                                val consumed = burnRate * rateMultiplier
                                val rem = (if (fuelRemainder[idx] > 0f) fuelRemainder[idx] else 100f) - consumed
                                fuelRemainder[idx] = rem
                                life[idx] = rem.toInt().coerceIn(0, 100).toByte()

                                val peak = MaterialCatalog.combustionTempC(matId)
                                val fStyle = if (hasAdjacentCopper) 8 else MaterialCatalog.flameColorStyle(matId)
                                val tempRamp = if (matPhase == PhaseState.LIQUID && !isRocketCombustion) 0.08f else 0.22f
                                temps[idx] = min(peak, temp + (peak - temp) * tempRamp)

                                // Reactive Powder & Oil Combustion Emitters (aligned opposite 2D gravity!)
                                when (matId) {
                                    MaterialType.SPARKLER_DUST.id -> {
                                        emitSparklerFountain(x, y, hasAdjacentCopper, upDx, upDy, perpX, perpY)
                                    }
                                    MaterialType.MAGNESIUM_GRAIN.id -> {
                                        if (rng.nextFloat() < 0.55f) {
                                            val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == MaterialType.EMPTY.id) {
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
                                    }
                                    MaterialType.ALUMINUM_DUST.id -> {
                                        if (rng.nextFloat() < 0.48f) {
                                            val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == MaterialType.EMPTY.id) {
                                                spawnSparkCell(sIdx, upDx * (1.0f + rng.nextFloat() * 1.9f) + (rng.nextFloat() - 0.5f) * 2.4f, upDy * (1.0f + rng.nextFloat() * 1.9f) + (rng.nextFloat() - 0.5f) * 2.4f, 3, 1950f)
                                            }
                                        }
                                    }
                                    MaterialType.THERMITE.id -> {
                                        if (rng.nextFloat() < 0.65f) {
                                            val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == MaterialType.EMPTY.id) {
                                                spawnSparkCell(sIdx, upDx * (1.2f + rng.nextFloat() * 2.2f) + (rng.nextFloat() - 0.5f) * 2.5f, upDy * (1.2f + rng.nextFloat() * 2.2f) + (rng.nextFloat() - 0.5f) * 2.5f, 6, 2450f)
                                            }
                                        }
                                    }
                                    MaterialType.SMOKE_FLARE.id -> {
                                        val sx = (x + upDx + perpX * rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                        val sy = (y + upDy + perpY * rng.nextInt(-1, 2)).coerceIn(0, h - 1)
                                        val up = sy * w + sx
                                        if (types[up] == MaterialType.EMPTY.id && rng.nextFloat() < 0.68f) {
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
                                            if (aboveId == MaterialType.EMPTY.id || (aboveId == MaterialType.FIRE.id && rng.nextFloat() < 0.22f)) {
                                                if (isRocketCombustion) {
                                                    igniteToPlume(aboveIdx, peak)
                                                } else if (rng.nextFloat() < (if (matPhase == PhaseState.LIQUID) 0.44f else 0.58f)) {
                                                    types[aboveIdx] = MaterialType.FIRE.id
                                                    temps[aboveIdx] = peak * 0.80f
                                                    life[aboveIdx] = rng.nextInt(14, 26).toByte()
                                                    flameStyle[aboveIdx] = fStyle
                                                    vx[aboveIdx] = upDx * 0.8f + (rng.nextFloat() - 0.5f) * 0.55f
                                                    vy[aboveIdx] = upDy * 0.8f + (rng.nextFloat() - 0.5f) * 0.55f
                                                } else if (matPhase != PhaseState.LIQUID && MaterialCatalog.producesSmoke(matId) && rng.nextFloat() < 0.20f) {
                                                    types[aboveIdx] = MaterialType.SMOKE.id
                                                    temps[aboveIdx] = 190f
                                                    life[aboveIdx] = rng.nextInt(10, 18).toByte()
                                                    vx[aboveIdx] = upDx * 0.75f
                                                    vy[aboveIdx] = upDy * 0.75f
                                                }
                                            } else if (!isRocketCombustion && rng.nextFloat() < 0.16f) {
                                                val side = if (rng.nextBoolean()) 1 else -1
                                                val diagX = (x + upDx + perpX * side).coerceIn(0, w - 1)
                                                val diagY = (y + upDy + perpY * side).coerceIn(0, h - 1)
                                                val diagIdx = diagY * w + diagX
                                                if (types[diagIdx] == MaterialType.EMPTY.id) {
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
                                                roll < 0.38f -> {
                                                    types[idx] = MaterialType.ASH.id
                                                    temps[idx] = 180f
                                                    life[idx] = 100
                                                }
                                                roll < 0.62f -> {
                                                    types[idx] = MaterialType.CHARCOAL_DUST.id
                                                    temps[idx] = 240f
                                                    life[idx] = 100
                                                    fuelRemainder[idx] = 100f
                                                }
                                                else -> {
                                                    types[idx] = MaterialType.FIRE.id
                                                    temps[idx] = 880f
                                                    life[idx] = rng.nextInt(14, 24).toByte()
                                                    flameStyle[idx] = 0
                                                }
                                            }
                                        }
                                        isRocketCombustion -> {
                                            igniteToPlume(idx, peak)
                                        }
                                        (matId == MaterialType.WOOD_DUST.id || matId == MaterialType.CHARCOAL_DUST.id) && rng.nextFloat() < 0.40f -> {
                                            types[idx] = MaterialType.ASH.id
                                            temps[idx] = 160f
                                            life[idx] = 100
                                        }
                                        matPhase != PhaseState.LIQUID && MaterialCatalog.producesSmoke(matId) && rng.nextFloat() < 0.25f -> {
                                            types[idx] = MaterialType.SMOKE.id
                                            temps[idx] = 200f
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
        }
    }

    private fun xEdgeCool(x: Int, w: Int): Boolean = x < w / 4 || x > 3 * w / 4

    /**
     * Checks 3x3 neighborhood around (x, y) to craft sandbox powder combinations naturally when base powders blend.
     */
    private fun tryCraftPowderAt(x: Int, y: Int, idx: Int, mat: MaterialType): Boolean {
        var hasOx = mat == MaterialType.OXIDISER_SALT
        var hasCharcoal = mat == MaterialType.CHARCOAL_DUST
        var hasSulfur = mat == MaterialType.SULFUR_POWDER
        var hasAl = mat == MaterialType.ALUMINUM_DUST
        var hasMg = mat == MaterialType.MAGNESIUM_GRAIN
        var hasFeOx = mat == MaterialType.IRON_OXIDE
        var hasSand = mat == MaterialType.SAND
        var hasCopper = mat == MaterialType.COPPER_SALT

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
                when (MaterialType.fromId(types[nIdx])) {
                    MaterialType.OXIDISER_SALT -> hasOx = true
                    MaterialType.CHARCOAL_DUST -> hasCharcoal = true
                    MaterialType.SULFUR_POWDER -> hasSulfur = true
                    MaterialType.ALUMINUM_DUST -> hasAl = true
                    MaterialType.MAGNESIUM_GRAIN -> hasMg = true
                    MaterialType.IRON_OXIDE -> hasFeOx = true
                    MaterialType.SAND -> hasSand = true
                    MaterialType.COPPER_SALT -> hasCopper = true
                    else -> Unit
                }
            }
        }

        val crafted: MaterialType? = when {
            hasOx && hasAl && hasMg && (mat == MaterialType.OXIDISER_SALT || mat == MaterialType.ALUMINUM_DUST || mat == MaterialType.MAGNESIUM_GRAIN || (hasCopper && mat == MaterialType.COPPER_SALT)) ->
                MaterialType.SPARKLER_DUST
            hasOx && hasSulfur && hasCharcoal && hasSand && (mat == MaterialType.OXIDISER_SALT || mat == MaterialType.SULFUR_POWDER || mat == MaterialType.CHARCOAL_DUST || mat == MaterialType.SAND) ->
                MaterialType.SMOKE_FLARE
            hasOx && hasSulfur && hasCharcoal && (mat == MaterialType.OXIDISER_SALT || mat == MaterialType.SULFUR_POWDER || mat == MaterialType.CHARCOAL_DUST) ->
                MaterialType.BLAST_POWDER
            hasFeOx && hasAl && (mat == MaterialType.IRON_OXIDE || mat == MaterialType.ALUMINUM_DUST) ->
                MaterialType.THERMITE
            hasOx && hasMg && !hasAl && (mat == MaterialType.OXIDISER_SALT || mat == MaterialType.MAGNESIUM_GRAIN) ->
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
        for (dy in -radius..radius) {
            val ny = cy + dy
            if (ny !in 0 until h) continue
            val row = ny * w
            for (dx in -radius..radius) {
                if (dx == 0 && dy == 0) continue
                val dSq = dx * dx + dy * dy
                if (dSq > rSq) continue
                val nIdx = row + (cx + dx)
                val nx = cx + dx
                if (nx !in 0 until w) continue

                val nId = types[nIdx]
                val nPhase = MaterialCatalog.phase(nId)
                val dist = sqrt(dSq.toFloat()).coerceAtLeast(1f)
                val falloff = (1f - (dist / (radius + 1f))).coerceIn(0.15f, 1f)

                if (nId == MaterialType.EMPTY.id && dist <= 2.4f && rng.nextFloat() < 0.48f) {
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
                }

                if (nId != MaterialType.EMPTY.id && nPhase != PhaseState.SOLID) {
                    val pushX = (dx / dist) * force * falloff
                    val pushY = (dy / dist) * force * falloff - 0.55f * falloff
                    vx[nIdx] = (vx[nIdx] + pushX).coerceIn(-3.6f, 3.6f)
                    vy[nIdx] = (vy[nIdx] + pushY).coerceIn(-3.6f, 3.6f)
                    temps[nIdx] = min(3000f, temps[nIdx] + 240f * falloff)

                    // Propagate ignition cleanly to dry Blast/Flash/Sparkler neighbors
                    if (!burning[nIdx] && (nId == MaterialType.BLAST_POWDER.id || nId == MaterialType.FLASH_POWDER.id || nId == MaterialType.SPARKLER_DUST.id)) {
                        burning[nIdx] = true
                        if (fuelRemainder[nIdx] <= 0f) fuelRemainder[nIdx] = 100f
                    }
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
        for (dy in -radius..radius) {
            val ny = cy + dy
            if (ny !in 0 until h) continue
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

                val nMat = MaterialCatalog.enumOrNull(nId)
                val nPhase = MaterialCatalog.phase(nId)
                val dist = sqrt(dSq.toFloat()).coerceAtLeast(1f)
                val falloff = (1f - (dist / (radius + 1f))).coerceIn(0.15f, 1f)

                if (nId == MaterialType.EXPLODER.id) {
                    temps[nIdx] = max(temps[nIdx] + 280f * falloff, triggerTemp + 35f)
                    burning[nIdx] = true
                    continue
                }

                if (nId == MaterialType.EMPTY.id && dist <= max(2.5f, radius * 0.58f) && rng.nextFloat() < (0.35f + power * 0.04f)) {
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

                if (nPhase == PhaseState.SOLID) {
                    val shattered = when (nMat) {
                        MaterialType.ICE, MaterialType.GLASS, MaterialType.PLANK ->
                            power >= 2 && dist <= radius * 0.85f
                        MaterialType.BRICK, MaterialType.CONCRETE, MaterialType.BASALT ->
                            power >= 5 && dist <= radius * (0.30f + (power - 4) * 0.08f)
                        MaterialType.STEEL, MaterialType.COPPER_WALL, MaterialType.CERAMIC, MaterialType.OBSIDIAN, MaterialType.LEAD, MaterialType.TORCH ->
                            power >= 8 && dist <= radius * (0.22f + (power - 7) * 0.08f)
                        else -> false
                    }
                    if (shattered) {
                        burning[nIdx] = false
                        fuelRemainder[nIdx] = 0f
                        when (nMat) {
                            MaterialType.ICE -> {
                                types[nIdx] = MaterialType.WATER.id
                                temps[nIdx] = 28f
                                life[nIdx] = 100
                            }
                            MaterialType.PLANK -> {
                                types[nIdx] = if (rng.nextFloat() < 0.6f) MaterialType.FIRE.id else MaterialType.SMOKE.id
                                temps[nIdx] = 650f
                                life[nIdx] = rng.nextInt(14, 24).toByte()
                                flameStyle[nIdx] = 0
                            }
                            MaterialType.BRICK, MaterialType.CONCRETE, MaterialType.GLASS -> {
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
                } else if (nId != MaterialType.EMPTY.id) {
                    val pushX = (dx / dist) * force * falloff
                    val pushY = (dy / dist) * force * falloff - 0.65f * falloff
                    vx[nIdx] = (vx[nIdx] + pushX).coerceIn(-3.6f, 3.6f)
                    vy[nIdx] = (vy[nIdx] + pushY).coerceIn(-3.6f, 3.6f)
                    temps[nIdx] = min(3000f, temps[nIdx] + (200f + power * 45f) * falloff)
                    if (!burning[nIdx] && MaterialCatalog.isFlammable(nId)) {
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

        val scanVerticalDown = gy >= 0f
        val scanHorizontalRight = gx >= 0f

        val yRange = if (scanVerticalDown) (h - 1 downTo 0) else (0 until h)
        for (y in yRange) {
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
                if (matId == MaterialType.EMPTY.id) continue
                val phase = MaterialCatalog.phase(matId)
                if (phase == PhaseState.SOLID) continue

                when (phase) {
                    PhaseState.LIQUID -> moveLiquid2DGravity(x, y, idx, matId, gx, gy)
                    PhaseState.POWDER -> movePowder2DGravity(x, y, idx, matId, gx, gy)
                    PhaseState.GAS -> {
                        when (matId) {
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
            val nextIdx = ny * width + nx
            val targetId = types[nextIdx]
            if (targetId == MaterialType.EMPTY.id || targetId == MaterialType.SMOKE.id || targetId == MaterialType.FIRE.id ||
                targetId == MaterialType.BLUE_FLAME.id || targetId == MaterialType.CHEMICAL_FLAME.id
            ) {
                swapCells(curIdx, nextIdx)
                curX = nx
                curY = ny
                curIdx = nextIdx
            } else if (targetId == MaterialType.LEAD.id) {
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
                    val intoLiquid = MaterialCatalog.phase(types[nextIdx]) == PhaseState.LIQUID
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

        val slideProb = when (matId) {
            MaterialType.ALUMINUM_DUST.id, MaterialType.CHARCOAL_DUST.id, MaterialType.ASH.id, MaterialType.WOOD_DUST.id -> 0.62f
            MaterialType.SAND.id, MaterialType.MAGNESIUM_GRAIN.id, MaterialType.OXIDISER_SALT.id -> 0.78f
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
        val targetPhase = MaterialCatalog.phase(targetId)
        if (targetPhase == PhaseState.GAS) return true
        val moverDens = MaterialCatalog.density(moverId)
        val targetDens = effectiveCellDensity(targetIdx, targetId)
        if (targetPhase == PhaseState.LIQUID && moverDens > targetDens + 0.08f) {
            val densDiff = moverDens - targetDens
            val prob = (0.45f + densDiff * 0.18f).coerceIn(0.45f, 0.85f)
            return rng.nextFloat() < prob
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
        val baseVisc = MaterialCatalog.viscosity(matId)
        val freezePt = MaterialCatalog.freezingPointC(matId)
        val chillBoost = if (freezePt != null && temps[idx] < freezePt + 8f && matId != MaterialType.WATER.id) 2 else 0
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
                    if (impactSpeed > 0.65f) {
                        val push = if (rng.nextBoolean()) 1 else -1
                        vx[curIdx] = (vx[curIdx] + push * impactSpeed * 0.48f * viscDamp).coerceIn(-3.6f, 3.6f)
                    } else if (abs(vx[curIdx]) < 0.08f) {
                        vx[curIdx] = 0f
                    }
                    vy[curIdx] = if (impactSpeed > 2.2f) -impactSpeed * 0.12f else 0f
                    fracY[curIdx] = 0f
                } else {
                    if (impactSpeed > 0.65f) {
                        val push = if (rng.nextBoolean()) 1 else -1
                        vy[curIdx] = (vy[curIdx] + push * impactSpeed * 0.48f * viscDamp).coerceIn(-3.6f, 3.6f)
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

                val nextPhase = MaterialCatalog.phase(types[nextIdx])
                val isFreeFallingPeer = nextPhase == PhaseState.LIQUID && (
                    (abs(gy) >= abs(gx) && abs(vy[nextIdx]) > 0.65f) ||
                    (abs(gx) > abs(gy) && abs(vx[nextIdx]) > 0.65f)
                )
                if (!isFreeFallingPeer) {
                    val impactSpeed = abs(vx[curIdx]) + abs(vy[curIdx])
                    if (abs(gy) >= abs(gx)) {
                        if (impactSpeed > 0.65f) {
                            val push = if (rng.nextBoolean()) 1 else -1
                            vx[curIdx] = (vx[curIdx] + push * impactSpeed * 0.46f * viscDamp).coerceIn(-3.6f, 3.6f)
                        } else if (abs(vx[curIdx]) < 0.08f) {
                            vx[curIdx] = 0f
                        }
                        vy[curIdx] *= 0.18f
                        fracY[curIdx] = 0f
                    } else {
                        if (impactSpeed > 0.65f) {
                            val push = if (rng.nextBoolean()) 1 else -1
                            vy[curIdx] = (vy[curIdx] + push * impactSpeed * 0.46f * viscDamp).coerceIn(-3.6f, 3.6f)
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

        val isSupported = if (abs(gy) >= abs(gx)) {
            val downY = curY + if (gy >= 0f) 1 else -1
            if (downY !in 0 until height) {
                true
            } else {
                val belowIdx = downY * width + curX
                val belowPhase = MaterialCatalog.phase(types[belowIdx])
                belowPhase == PhaseState.SOLID || belowPhase == PhaseState.POWDER ||
                    (belowPhase == PhaseState.LIQUID && abs(vy[belowIdx]) < 0.75f)
            }
        } else {
            val sideX = curX + if (gx >= 0f) 1 else -1
            if (sideX !in 0 until width) {
                true
            } else {
                val sideIdx = curY * width + sideX
                val sidePhase = MaterialCatalog.phase(types[sideIdx])
                sidePhase == PhaseState.SOLID || sidePhase == PhaseState.POWDER ||
                    (sidePhase == PhaseState.LIQUID && abs(vx[sideIdx]) < 0.75f)
            }
        }

        if (!isSupported) return

        val primaryDx = if (abs(gx) > 0.3f) (if (gx > 0f) 1 else -1) else (if (vx[curIdx] >= 0f) 1 else -1)
        val primaryDy = if (abs(gy) > 0.3f) (if (gy > 0f) 1 else -1) else (if (vy[curIdx] >= 0f) 1 else -1)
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

        val diagX1 = curX + d1x
        val diagY1 = curY + d1y
        if (diagX1 in 0 until width && diagY1 in 0 until height) {
            val diagIdx = diagY1 * width + diagX1
            if (canDisplaceLiquid(curIdx, matId, diagIdx)) {
                vx[curIdx] = (vx[curIdx] + d1x * 0.40f * viscDamp).coerceIn(-3.4f, 3.4f)
                vy[curIdx] = (vy[curIdx] + d1y * 0.40f * viscDamp).coerceIn(-3.4f, 3.4f)
                swapCells(curIdx, diagIdx)
                return
            }
        }
        val diagX2 = curX + d2x
        val diagY2 = curY + d2y
        if (diagX2 in 0 until width && diagY2 in 0 until height) {
            val diagIdx = diagY2 * width + diagX2
            if (canDisplaceLiquid(curIdx, matId, diagIdx)) {
                vx[curIdx] = (vx[curIdx] + d2x * 0.40f * viscDamp).coerceIn(-3.4f, 3.4f)
                vy[curIdx] = (vy[curIdx] + d2y * 0.40f * viscDamp).coerceIn(-3.4f, 3.4f)
                swapCells(curIdx, diagIdx)
                return
            }
        }

        val maxScan = when (visc) {
            1 -> 28
            2 -> 22
            3 -> 16
            4, 5 -> 9
            else -> 4
        }

        if (abs(gy) >= abs(gx)) {
            val firstDir = if (abs(vx[curIdx]) > 0.12f) {
                if (vx[curIdx] > 0f) 1 else -1
            } else {
                if (((curX + curY + tickCounter) and 1) == 0) 1 else -1
            }
            val downStep = if (gy >= 0f) 1 else -1
            for (pass in 0..1) {
                val scanDir = if (pass == 0) firstDir else -firstDir
                for (d in 1..maxScan) {
                    val tx = curX + scanDir * d
                    if (tx !in 0 until width) break
                    val checkIdx = curY * width + tx
                    val checkId = types[checkIdx]
                    val checkPhase = MaterialCatalog.phase(checkId)
                    if (checkId == MaterialType.EMPTY.id || checkPhase == PhaseState.GAS) {
                        vx[curIdx] = (vx[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                        swapCells(curIdx, checkIdx)
                        return
                    } else if (checkPhase == PhaseState.SOLID || checkPhase == PhaseState.POWDER) {
                        break
                    } else if (checkPhase == PhaseState.LIQUID && (curY + downStep) in 0 until height) {
                        val dropIdx = (curY + downStep) * width + tx
                        if (canDisplaceLiquid(curIdx, matId, dropIdx)) {
                            vx[curIdx] = (vx[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                            swapCells(curIdx, dropIdx)
                            return
                        }
                    }
                }
            }
        } else {
            val firstDir = if (abs(vy[curIdx]) > 0.12f) {
                if (vy[curIdx] > 0f) 1 else -1
            } else {
                if (((curX + curY + tickCounter) and 1) == 0) 1 else -1
            }
            val sideStep = if (gx >= 0f) 1 else -1
            for (pass in 0..1) {
                val scanDir = if (pass == 0) firstDir else -firstDir
                for (d in 1..maxScan) {
                    val ty = curY + scanDir * d
                    if (ty !in 0 until height) break
                    val checkIdx = ty * width + curX
                    val checkId = types[checkIdx]
                    val checkPhase = MaterialCatalog.phase(checkId)
                    if (checkId == MaterialType.EMPTY.id || checkPhase == PhaseState.GAS) {
                        vy[curIdx] = (vy[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                        swapCells(curIdx, checkIdx)
                        return
                    } else if (checkPhase == PhaseState.SOLID || checkPhase == PhaseState.POWDER) {
                        break
                    } else if (checkPhase == PhaseState.LIQUID && (curX + sideStep) in 0 until width) {
                        val dropIdx = ty * width + (curX + sideStep)
                        if (canDisplaceLiquid(curIdx, matId, dropIdx)) {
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

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val matId = types[idx]
                if (MaterialCatalog.phase(matId) != PhaseState.LIQUID) continue
                val mDens = effectiveCellDensity(idx, matId)
                val mVisc = MaterialCatalog.viscosity(matId).coerceAtLeast(1)

                val belowIdx = idx + downOff
                val belowId = types[belowIdx]
                val belowPhase = MaterialCatalog.phase(belowId)

                if (stampedTick[idx] != tickCounter && stampedTick[belowIdx] != tickCounter && !burning[idx]) {
                    // 1. Light powders (Wood Sawdust, Charcoal Dust, Ash) float upward through denser liquids!
                    if (belowPhase == PhaseState.POWDER && mDens > MaterialCatalog.density(belowId) + 0.12f) {
                        val floatChance = ((mDens - MaterialCatalog.density(belowId)) * 0.35f).coerceIn(0.20f, 0.72f)
                        if (rng.nextFloat() < floatChance) {
                            swapCells(idx, belowIdx)
                            continue
                        }
                    }
                    // 2. Settled heavy liquid sinks beneath lighter liquid reliably even at rest
                    if (belowPhase == PhaseState.LIQUID && !burning[belowIdx]) {
                        val bDens = effectiveCellDensity(belowIdx, belowId)
                        val miscible = MaterialCatalog.areMiscible(matId, belowId)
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

                if (x < 2 || x >= w - 2 || y < 2 || y >= h - 2) continue

                // Thermal convection buoyancy inside heated liquids along anti-gravity (keep burning surface cells on top)
                val upIdx = idx + upOff
                val upId = types[upIdx]
                if (!burning[upIdx] && (upId == matId || MaterialCatalog.areMiscible(matId, upId)) && stampedTick[upIdx] != tickCounter) {
                    val tempDiff = temps[idx] - temps[upIdx]
                    if (tempDiff >= 6f) {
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

                val isAirborneDroplet = belowId == MaterialType.EMPTY.id || belowPhase == PhaseState.GAS ||
                    (belowPhase == PhaseState.LIQUID && (abs(vx[belowIdx]) + abs(vy[belowIdx])) > 0.85f)
                if (isAirborneDroplet) {
                    if (gravVert) vx[idx] *= 0.85f else vy[idx] *= 0.85f
                    continue
                }

                // Coherent wave velocity coupling perpendicular to gravity
                if (MaterialCatalog.phase(types[idx - sideOff]) == PhaseState.LIQUID &&
                    MaterialCatalog.phase(types[idx + sideOff]) == PhaseState.LIQUID
                ) {
                    if (gravVert) {
                        vx[idx] = (vx[idx] * 0.66f + (vx[idx - sideOff] + vx[idx + sideOff]) * 0.17f).coerceIn(-3.4f, 3.4f)
                    } else {
                        vy[idx] = (vy[idx] * 0.66f + (vy[idx - sideOff] + vy[idx + sideOff]) * 0.17f).coerceIn(-3.4f, 3.4f)
                    }
                }

                // Heavy eddy mixing between non-burning miscible liquids
                if (!burning[idx]) {
                    val reach = if (abs(vx[idx]) + abs(vy[idx]) > 0.35f) 2 else 1
                    val dx = rng.nextInt(-reach, reach + 1)
                    val dy = rng.nextInt(-reach, reach + 1)
                    if (dx != 0 || dy != 0) {
                        val nIdx = (y + dy) * w + (x + dx)
                        val nId = types[nIdx]
                        if (!burning[nIdx] && MaterialCatalog.areMiscible(matId, nId)) {
                            val motion = abs(vx[idx]) + abs(vy[idx]) + abs(vx[nIdx]) + abs(vy[nIdx])
                            val viscFactor = ((mVisc + MaterialCatalog.viscosity(nId)) * 0.5f).coerceAtLeast(1f)
                            val mixChance = (0.20f + motion * 0.32f) / viscFactor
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

                // Surface wave slosh aligned to perpendicular surface tangent
                if (types[upIdx] == MaterialType.EMPTY.id) {
                    val leftEmpty = types[idx - sideOff] == MaterialType.EMPTY.id
                    val rightEmpty = types[idx + sideOff] == MaterialType.EMPTY.id
                    val leftFull = !leftEmpty && types[idx - sideOff + upOff] != MaterialType.EMPTY.id
                    val rightFull = !rightEmpty && types[idx + sideOff + upOff] != MaterialType.EMPTY.id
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
                if (abs(vx[idx]) < 0.04f) vx[idx] = 0f
                if (abs(vy[idx]) < 0.04f) vy[idx] = 0f
            }
        }
    }

    private fun stepZeroG() {
        val w = width
        val h = height
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                if (stampedTick[idx] == tickCounter) continue
                val matId = types[idx]
                if (matId == MaterialType.EMPTY.id || MaterialCatalog.phase(matId) == PhaseState.SOLID) continue
                if (rng.nextFloat() > 0.42f) continue
                val nx = x + rng.nextInt(-1, 2)
                val ny = y + rng.nextInt(-1, 2)
                if (nx in 0 until w && ny in 0 until h) {
                    val nIdx = ny * w + nx
                    val nId = types[nIdx]
                    if (nId == MaterialType.EMPTY.id || MaterialCatalog.areMiscible(matId, nId)) {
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
        val nx = (x + moveX + perpX * latStep).coerceIn(0, width - 1)
        val ny = (y + moveY + perpY * latStep).coerceIn(0, height - 1)
        if (nx != x || ny != y) {
            val targetIdx = ny * width + nx
            val tId = types[targetIdx]
            val tPhase = MaterialCatalog.phase(tId)
            if (tId == MaterialType.EMPTY.id ||
                (tPhase == PhaseState.GAS && tId != gasId && tId != MaterialType.SPARK.id && gasId != MaterialType.CRYO_MIST.id && myRank > gasBuoyancyRank(tId) && rng.nextFloat() < 0.65f) ||
                (tPhase == PhaseState.LIQUID && rng.nextFloat() < 0.25f)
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
            val dPhase = MaterialCatalog.phase(dId)
            if (dId == MaterialType.EMPTY.id ||
                (dPhase == PhaseState.GAS && dId != gasId && dId != MaterialType.SPARK.id && myRank > gasBuoyancyRank(dId))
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
            if (sId1 == MaterialType.EMPTY.id || (MaterialCatalog.phase(sId1) == PhaseState.GAS && sId1 != gasId && myRank >= gasBuoyancyRank(sId1) && rng.nextFloat() < 0.45f)) {
                swapCells(idx, sIdx1)
                return
            }
        }
        val sx2 = x - perpX * perpSign
        val sy2 = y - perpY * perpSign
        if (sx2 in 0 until width && sy2 in 0 until height) {
            val sIdx2 = sy2 * width + sx2
            if (types[sIdx2] == MaterialType.EMPTY.id) {
                vx[idx] = -vx[idx]
                vy[idx] = -vy[idx]
                swapCells(idx, sIdx2)
            }
        }
    }

    private fun canDisplaceLiquid(moverIdx: Int, moverId: Byte, targetIdx: Int): Boolean {
        val targetId = types[targetIdx]
        if (targetId == MaterialType.EMPTY.id) return true
        if (stampedTick[targetIdx] == tickCounter) return false
        val targetPhase = MaterialCatalog.phase(targetId)
        if (targetPhase == PhaseState.GAS) return true
        val mDens = effectiveCellDensity(moverIdx, moverId)
        val tDens = effectiveCellDensity(targetIdx, targetId)
        if (targetPhase == PhaseState.LIQUID) {
            if (burning[moverIdx] || burning[targetIdx]) return false
            val miscible = MaterialCatalog.areMiscible(moverId, targetId)
            if (!miscible && mDens > tDens + 0.02f) {
                return rng.nextFloat() < 0.68f
            }
            if (miscible && mDens > tDens + 0.04f) {
                return rng.nextFloat() < 0.36f
            }
        }
        if (targetPhase == PhaseState.POWDER && mDens > tDens + 0.12f) {
            return rng.nextFloat() < 0.55f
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
    }

    private fun recomputeStats() {
        var count = 0
        var liquidCount = 0
        var tempSum = 0f
        var highest = ambientTempC
        for (i in 0 until size) {
            val b = types[i]
            if (b != MaterialType.EMPTY.id) {
                val t = temps[i]
                if (!t.isFinite()) {
                    temps[i] = ambientTempC
                    continue
                }
                count++
                if (MaterialCatalog.phase(b) == PhaseState.LIQUID) {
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
     * colorful sparks, translucent wispy vapors/smoke, and fuel-matched flame colors.
     */
    fun renderPixels() {
        val isThermal = thermalVision
        val w = width
        val h = height
        val rw = renderWidth

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                val matId = types[i]
                cellColorBuffer[i] = if (isThermal) {
                    temperatureToThermalArgb(temps[i], matId != MaterialType.EMPTY.id)
                } else {
                    renderMaterialArgb(matId, x, y, i)
                }
            }
        }

        for (y in 0 until h) {
            val row = y * w
            val outY = y * 2
            for (x in 0 until w) {
                val i = row + x
                val matId = types[i]
                val matPhase = MaterialCatalog.phase(matId)
                val baseColor = cellColorBuffer[i]
                val outX = x * 2
                val o0 = outY * rw + outX
                val o1 = o0 + rw

                if (isThermal) {
                    pixelBuffer[o0] = baseColor; pixelBuffer[o0 + 1] = baseColor
                    pixelBuffer[o1] = baseColor; pixelBuffer[o1 + 1] = baseColor
                    continue
                }

                val upIdx = if (y > 0) i - w else -1
                val downIdx = if (y + 1 < h) i + w else -1
                val leftIdx = if (x > 0) i - 1 else -1
                val rightIdx = if (x + 1 < w) i + 1 else -1

                val upPhase = if (upIdx >= 0) MaterialCatalog.phase(types[upIdx]) else PhaseState.GAS
                val downPhase = if (downIdx >= 0) MaterialCatalog.phase(types[downIdx]) else PhaseState.SOLID
                val leftPhase = if (leftIdx >= 0) MaterialCatalog.phase(types[leftIdx]) else PhaseState.SOLID
                val rightPhase = if (rightIdx >= 0) MaterialCatalog.phase(types[rightIdx]) else PhaseState.SOLID

                when {
                    matId == MaterialType.EMPTY.id -> {
                        val black = 0xFF000000.toInt()
                        var c00 = baseColor
                        var c10 = baseColor
                        var c01 = baseColor
                        var c11 = baseColor

                        val upLiq = upPhase == PhaseState.LIQUID
                        val downLiq = downPhase == PhaseState.LIQUID
                        val leftLiq = leftPhase == PhaseState.LIQUID
                        val rightLiq = rightPhase == PhaseState.LIQUID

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
                    matPhase == PhaseState.LIQUID -> {
                        val black = 0xFF000000.toInt()
                        val hasTop = upPhase == PhaseState.LIQUID || upPhase == PhaseState.SOLID
                        val hasBottom = downPhase == PhaseState.LIQUID || downPhase == PhaseState.SOLID
                        val hasLeft = leftPhase == PhaseState.LIQUID || leftPhase == PhaseState.SOLID
                        val hasRight = rightPhase == PhaseState.LIQUID || rightPhase == PhaseState.SOLID

                        var c00 = baseColor; var c10 = baseColor
                        var c01 = baseColor; var c11 = baseColor

                        if (leftPhase == PhaseState.LIQUID && leftIdx >= 0) {
                            val b = lerpColor(baseColor, cellColorBuffer[leftIdx], 0.35f)
                            c00 = b; c01 = b
                        }
                        if (rightPhase == PhaseState.LIQUID && rightIdx >= 0) {
                            val b = lerpColor(baseColor, cellColorBuffer[rightIdx], 0.35f)
                            c10 = b; c11 = b
                        }

                        if (!hasTop) {
                            val shine = lerpColor(baseColor, ColorPaletteHelper.brighten(MaterialCatalog.accentColor(matId)), 0.42f)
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
                    matPhase == PhaseState.POWDER -> {
                        val bCol = baseColor
                        val aCol = if (burning[i]) 0xFFFFFFFF.toInt() else MaterialCatalog.accentColor(matId)
                        val h0 = ((x * 17 + y * 31) and 3)
                        pixelBuffer[o0] = if (h0 == 0) aCol else bCol
                        pixelBuffer[o0 + 1] = if (h0 == 1) aCol else bCol
                        pixelBuffer[o1] = if (h0 == 2) aCol else bCol
                        pixelBuffer[o1 + 1] = if (h0 == 3) aCol else bCol
                    }
                    else -> {
                        pixelBuffer[o0] = baseColor; pixelBuffer[o0 + 1] = baseColor
                        pixelBuffer[o1] = baseColor; pixelBuffer[o1 + 1] = baseColor
                    }
                }
            }
        }
    }

    private fun renderMaterialArgb(matId: Byte, x: Int, y: Int, idx: Int): Int {
        if (matId == MaterialType.EMPTY.id) {
            for (dir in 0..3) {
                val nIdx = when (dir) {
                    0 -> idx + width
                    1 -> idx - 1
                    2 -> idx + 1
                    else -> idx - width
                }
                if (nIdx !in 0 until size) continue
                val nId = types[nIdx]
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
            val wisp = if (((x * 7 + y * 13 + (tickCounter shr 2)) and 3) == 0) 0.65f else 0.45f
            return lerpColor(0xFF000000.toInt(), 0xFFE2E8F0.toInt(), wisp)
        }

        if (matId == MaterialType.CRYO_MIST.id) {
            val ttl = (life[idx].toInt().coerceIn(0, 50) / 50f).coerceIn(0.18f, 1f)
            val wisp = if (((x * 3 + y * 9 + (tickCounter shr 2)) and 3) == 0) 0.56f else 0.36f
            return lerpColor(0xFF000000.toInt(), 0xFF7DD3FC.toInt(), ttl * wisp)
        }

        val matPhase = MaterialCatalog.phase(matId)
        if (matPhase == PhaseState.LIQUID) {
            var color = MaterialCatalog.baseColor(matId)
            val accent = MaterialCatalog.accentColor(matId)
            val down = dominantDownOffsets()
            val upX = x - down[0]
            val upY = y - down[1]
            val aboveEmpty = upX in 0 until width && upY in 0 until height &&
                (types[upY * width + upX] == MaterialType.EMPTY.id || MaterialCatalog.phase(types[upY * width + upX]) == PhaseState.GAS)

            var blendCount = 0
            var sumR = ((color shr 16) and 0xFF) * 2
            var sumG = ((color shr 8) and 0xFF) * 2
            var sumB = (color and 0xFF) * 2

            for (dir in 0..3) {
                val nIdx = when (dir) {
                    0 -> if (x > 0) idx - 1 else -1
                    1 -> if (x + 1 < width) idx + 1 else -1
                    2 -> if (y > 0) idx - width else -1
                    else -> if (y + 1 < height) idx + width else -1
                }
                if (nIdx >= 0) {
                    val nId = types[nIdx]
                    if (MaterialCatalog.areMiscible(matId, nId)) {
                        val nc = MaterialCatalog.baseColor(nId)
                        sumR += (nc shr 16) and 0xFF
                        sumG += (nc shr 8) and 0xFF
                        sumB += nc and 0xFF
                        blendCount++
                    }
                }
            }
            if (blendCount > 0) {
                val div = 2 + blendCount
                color = (0xFF shl 24) or ((sumR / div) shl 16) or ((sumG / div) shl 8) or (sumB / div)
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
                color = lerpColor(color, accent, 0.65f)
            } else {
                val dnX = x + down[0]
                val dnY = y + down[1]
                if (dnX in 0 until width && dnY in 0 until height && types[dnY * width + dnX] != MaterialType.EMPTY.id) {
                    color = lerpColor(color, 0xFF000000.toInt(), 0.10f)
                }
            }

            if (burning[idx]) {
                val glowColor = when (MaterialCatalog.flameColorStyle(matId).toInt()) {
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

            if (matId == MaterialType.MOLTEN_METAL.id) {
                val parentId = resolveMoltenMetalParentId(idx)
                val parentBase = MaterialCatalog.baseColor(parentId)
                val freezePt = moltenMetalFreezePointC(parentId)
                val glow = ((temp - freezePt + 40f) / 480f).coerceIn(0.18f, 1f)
                val moltenTint = when (parentId) {
                    MaterialType.COPPER_WALL.id -> 0xFFEA580C.toInt()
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
                val (_, freezePt) = lavaFreezeTargetAndTemp(parentId)
                val glow = ((temp - freezePt) / 600f).coerceIn(0f, 1f)
                return when (parentId) {
                    MaterialType.GLASS.id -> lerpColor(0xFFEA580C.toInt(), 0xFFFEF9C3.toInt(), glow * 0.80f)
                    MaterialType.CONCRETE.id, MaterialType.CERAMIC.id -> lerpColor(0xFF9A3412.toInt(), 0xFFFDBA74.toInt(), glow * 0.75f)
                    else -> lerpColor(0xFF991B1B.toInt(), 0xFFFACC15.toInt(), glow * 0.75f)
                }
            }
            return color
        }

        val mat = MaterialCatalog.enumOrNull(matId) ?: return MaterialCatalog.baseColor(matId)

        if (mat == MaterialType.ALUMINUM_DUST || mat == MaterialType.TIN) {
            val glint = ((x * 13 + y * 29 + (tickCounter shr 2)) and 7) == 0
            var base = if (glint) 0xFFFFFFFF.toInt() else if (((x * 5 + y * 11) and 3) == 0) mat.effectiveAccentColor() else mat.effectiveBaseColor()
            if (burning[idx]) base = 0xFFFFFFFF.toInt()
            return base
        }

        if (mat == MaterialType.URANIUM || mat == MaterialType.PLUTONIUM || mat == MaterialType.RADIUM) {
            val pulse = ((x * 17 + y * 31 + (tickCounter shr 2)) and 7) == 0
            val hotGlow = ((temp - 120f) / 1600f).coerceIn(0f, 0.7f)
            var base = if (pulse) mat.effectiveAccentColor() else mat.effectiveBaseColor()
            if (hotGlow > 0.05f) {
                base = lerpColor(base, mat.effectiveAccentColor(), hotGlow)
            }
            return base
        }

        if (mat == MaterialType.MAGNESIUM_GRAIN) {
            if (burning[idx]) return 0xFFFFFFFF.toInt()
            val glint = ((x * 11 + y * 19 + (tickCounter shr 3)) and 7) == 0
            return if (glint) 0xFFFFFFFF.toInt() else mat.effectiveBaseColor()
        }

        if (mat == MaterialType.BRICK) {
            val isMortar = ((y % 4) == 0) || (((x + (y / 4) * 3) % 6) == 0)
            var base = if (isMortar) 0xFF64748B.toInt() else {
                val brickTone = (((x + (y / 4) * 3) / 6 + y / 4) and 3)
                when (brickTone) {
                    0 -> mat.effectiveAccentColor()
                    1 -> lerpColor(mat.effectiveBaseColor(), 0xFF7F1D1D.toInt(), 0.28f)
                    else -> mat.effectiveBaseColor()
                }
            }
            if (temp > 520f) {
                val glow = ((temp - 520f) / 980f).coerceIn(0f, 0.85f)
                base = lerpColor(base, 0xFFF97316.toInt(), glow)
            }
            return base
        }

        if (mat == MaterialType.PLANK) {
            val grain = ((y % 3) == 0 && ((x * 3 + y * 7) and 3) != 0)
            val knot = ((x * 13 + y * 29) and 31) == 0
            var base = when {
                knot -> lerpColor(mat.effectiveBaseColor(), 0xFF451A03.toInt(), 0.45f)
                grain -> mat.effectiveAccentColor()
                else -> mat.effectiveBaseColor()
            }
            if (burning[idx]) {
                base = lerpColor(base, 0xFFF97316.toInt(), 0.65f)
            }
            return base
        }

        if (mat == MaterialType.CONCRETE) {
            val speckle = ((x * 7 + y * 13) and 7) == 0
            val grainDark = ((x * 11 + y * 5) and 15) == 0
            var base = when {
                speckle -> mat.effectiveAccentColor()
                grainDark -> lerpColor(mat.effectiveBaseColor(), 0xFF000000.toInt(), 0.14f)
                else -> mat.effectiveBaseColor()
            }
            if (temp > 480f) {
                val glow = ((temp - 480f) / 1000f).coerceIn(0f, 0.82f)
                base = lerpColor(base, 0xFFF97316.toInt(), glow)
            }
            return base
        }

        if (mat == MaterialType.INDESTRUCTIBLE) {
            val armorGrid = (((x + y) and 3) == 0) || (((x - y) and 7) == 0)
            return if (armorGrid) mat.effectiveAccentColor() else mat.effectiveBaseColor()
        }

        if (mat == MaterialType.TAP) {
            val dispenseId = life[idx]
            val dPhase = MaterialCatalog.phase(dispenseId)
            val hasPayload = dPhase == PhaseState.LIQUID || dPhase == PhaseState.POWDER
            val rim = ((x and 1) == 0) || ((y and 1) == 0)
            val pulse = ((x + y + (tickCounter shr 2)) and 3) == 0
            val payloadColor = MaterialCatalog.baseColor(dispenseId)
            return when {
                hasPayload && !rim -> lerpColor(payloadColor, 0xFFFACC15.toInt(), 0.25f)
                hasPayload && pulse -> lerpColor(0xFFFACC15.toInt(), payloadColor, 0.55f)
                ((x + y) and 1) == 0 -> 0xFFFACC15.toInt()
                else -> 0xFFEAB308.toInt()
            }
        }

        if (mat == MaterialType.EXPLODER) {
            val stripe = ((x + y) and 3) == 0
            val core = ((x and 3) == 2 && (y and 3) == 2 && ((tickCounter shr 3) and 1) == 0)
            return when {
                core -> 0xFFFFFFFF.toInt()
                stripe -> mat.effectiveAccentColor()
                else -> mat.effectiveBaseColor()
            }
        }

        if (mat == MaterialType.CERAMIC) {
            val seam = (x and 3) == 0 || (y and 3) == 0
            var base = if (seam) mat.effectiveAccentColor() else mat.effectiveBaseColor()
            if (temp > 900f) {
                val glow = ((temp - 900f) / 1500f).coerceIn(0f, 0.72f)
                base = lerpColor(base, 0xFFFB923C.toInt(), glow)
            }
            return base
        }

        if (mat == MaterialType.COPPER_WALL) {
            val pipeSheen = (y and 3) == 1
            var base = if (pipeSheen) mat.effectiveAccentColor() else mat.effectiveBaseColor()
            if (temp > 380f) {
                val glow = ((temp - 380f) / 700f).coerceIn(0f, 0.85f)
                base = lerpColor(base, 0xFFFACC15.toInt(), glow)
            }
            return base
        }

        if (mat == MaterialType.OBSIDIAN) {
            val facet = ((x * 5 + y * 17) and 7) == 0
            var base = if (facet) mat.effectiveAccentColor() else mat.effectiveBaseColor()
            if (temp > 750f) {
                val glow = ((temp - 750f) / 900f).coerceIn(0f, 0.75f)
                base = lerpColor(base, 0xFFEA580C.toInt(), glow)
            }
            return base
        }

        val shimmer = ((x * 5 + y * 11) and 3) == 0
        var base = if (shimmer) mat.effectiveAccentColor() else mat.effectiveBaseColor()
        if ((mat == MaterialType.STEEL || mat == MaterialType.BASALT || mat == MaterialType.GLASS || mat == MaterialType.LEAD) && temp > 420f) {
            val glow = ((temp - 420f) / 850f).coerceIn(0f, 0.85f)
            base = lerpColor(base, 0xFFF97316.toInt(), glow)
        }
        if (burning[idx]) {
            base = when (mat) {
                MaterialType.SPARKLER_DUST -> if ((tickCounter and 1) == 0) 0xFFFFFFFF.toInt() else 0xFFFDE047.toInt()
                MaterialType.THERMITE -> 0xFFFFFFFF.toInt()
                else -> lerpColor(base, 0xFFFDE047.toInt(), 0.60f)
            }
        }
        return base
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
        val clamped = t.coerceIn(0f, 1f)
        val r1 = (c1 shr 16) and 0xFF
        val g1 = (c1 shr 8) and 0xFF
        val b1 = c1 and 0xFF
        val r2 = (c2 shr 16) and 0xFF
        val g2 = (c2 shr 8) and 0xFF
        val b2 = c2 and 0xFF
        val r = (r1 + (r2 - r1) * clamped).toInt()
        val g = (g1 + (g2 - g1) * clamped).toInt()
        val b = (b1 + (b2 - b1) * clamped).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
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
