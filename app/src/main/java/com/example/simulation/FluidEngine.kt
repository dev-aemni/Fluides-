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
    val isBurning: Boolean = false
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
            val mat = MaterialType.fromId(types[i])
            if (mat.isFlammable()) {
                val savedRem = (life[i].toInt() and 0xFF).toFloat()
                fuelRemainder[i] = if (savedRem > 0f) savedRem.coerceAtMost(100f) else 100f
            }
        }
        recomputeStats()
    }

    fun paintDisc(
        centerX: Int,
        centerY: Int,
        radius: Int,
        material: MaterialType,
        erase: Boolean = false
    ): Int = paintDisc(centerX, centerY, radius.toFloat(), material, erase)

    fun paintDisc(
        centerX: Int,
        centerY: Int,
        radiusCells: Float,
        material: MaterialType,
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
                        val existing = MaterialType.fromId(types[idx])
                        when (material) {
                            MaterialType.FIRE, MaterialType.BLUE_FLAME, MaterialType.CHEMICAL_FLAME -> {
                                val fStyle: Byte = when (material) {
                                    MaterialType.BLUE_FLAME -> 1
                                    MaterialType.CHEMICAL_FLAME -> 8
                                    else -> 0
                                }
                                val heatAdd = if (material == MaterialType.BLUE_FLAME) 185f else 95f
                                when {
                                    existing == MaterialType.EMPTY || existing.phase == PhaseState.GAS -> {
                                        if (existing != material) addedCount++
                                        types[idx] = material.id
                                        temps[idx] = material.defaultTempC
                                        life[idx] = rng.nextInt(22, 42).toByte()
                                        flameStyle[idx] = fStyle
                                        burning[idx] = false
                                        noCraftMask[idx] = false
                                        fuelRemainder[idx] = 0f
                                        vx[idx] = (rng.nextFloat() - 0.5f) * 0.45f
                                        vy[idx] = if (material == MaterialType.BLUE_FLAME) -0.95f else -0.7f
                                        fracX[idx] = 0f
                                        fracY[idx] = 0f
                                    }
                                    existing == MaterialType.WATER -> {
                                        temps[idx] = max(temps[idx] + if (material == MaterialType.BLUE_FLAME) 85f else 55f, 108f)
                                        vx[idx] += (rng.nextFloat() - 0.5f) * 1.4f
                                        vy[idx] -= 0.8f
                                    }
                                    existing == MaterialType.ICE -> {
                                        temps[idx] = max(temps[idx] + if (material == MaterialType.BLUE_FLAME) 65f else 40f, 12f)
                                    }
                                    existing.effectiveFlashPointC() != null -> {
                                        igniteMaterialCell(x, y, idx, existing)
                                    }
                                    else -> {
                                        temps[idx] = min(2200f, temps[idx] + heatAdd)
                                    }
                                }
                            }
                            MaterialType.SPARK -> {
                                if (existing == MaterialType.EMPTY || existing.phase == PhaseState.GAS) {
                                    if (existing != MaterialType.SPARK) addedCount++
                                    spawnSparkCell(
                                        idx = idx,
                                        initVx = (rng.nextFloat() - 0.5f) * 3.4f,
                                        initVy = -1.2f - rng.nextFloat() * 2.2f,
                                        style = rng.nextInt(0, 7).toByte(),
                                        tempC = 1550f
                                    )
                                } else if (existing.effectiveFlashPointC() != null) {
                                    igniteMaterialCell(x, y, idx, existing)
                                } else {
                                    temps[idx] = min(1800f, temps[idx] + 140f)
                                }
                            }
                            else -> {
                                // Replace empty/gas/liquid/powder underneath, but never cut through existing SOLID cells
                                if (existing != material && existing.phase != PhaseState.SOLID) {
                                    addedCount++
                                    val needsFuel = material.phase == PhaseState.LIQUID || material.phase == PhaseState.POWDER || material.isFlammable()
                                    types[idx] = material.id
                                    temps[idx] = material.defaultTempC
                                    life[idx] = if (needsFuel) 100 else rng.nextInt(0, 16).toByte()
                                    fuelRemainder[idx] = if (needsFuel) 100f else 0f
                                    burning[idx] = false
                                    noCraftMask[idx] = false
                                    flameStyle[idx] = material.effectiveFlameColorStyle()
                                    vx[idx] = if (material.phase == PhaseState.POWDER) (rng.nextFloat() - 0.5f) * 0.25f else 0f
                                    vy[idx] = if (material.phase == PhaseState.LIQUID || material.phase == PhaseState.POWDER) 0.65f else 0f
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

    private fun igniteMaterialCell(x: Int, y: Int, idx: Int, existing: MaterialType) {
        val flash = existing.effectiveFlashPointC() ?: return
        val autoIgn = existing.effectiveAutoIgnitionC() ?: (flash + 180f)
        val boil = existing.effectiveBoilingPointC()
        val targetHeat = max(autoIgn + 75f, (boil ?: autoIgn) + 25f)
        temps[idx] = max(temps[idx] + 220f, targetHeat)

        for (dir in 0..3) {
            val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
            val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
            if (nx in 0 until width && ny in 0 until height) {
                val nIdx = ny * width + nx
                val nMat = MaterialType.fromId(types[nIdx])
                if (nMat.effectiveFlashPointC() != null) {
                    temps[nIdx] = max(temps[nIdx] + 130f, flash + 65f)
                }
            }
        }

        val hasSurface = (y > 0 && types[idx - width] == MaterialType.EMPTY.id) ||
            (x > 0 && types[idx - 1] == MaterialType.EMPTY.id) ||
            (x + 1 < width && types[idx + 1] == MaterialType.EMPTY.id)

        if (hasSurface || existing.effectiveIsOxidizer() || existing.phase == PhaseState.POWDER) {
            burning[idx] = true
            if (fuelRemainder[idx] <= 0f) fuelRemainder[idx] = 100f
        } else if (existing.phase == PhaseState.LIQUID && ((x + y) and 3) == 0) {
            val fStyle = existing.effectiveFlameColorStyle()
            types[idx] = MaterialType.FIRE.id
            temps[idx] = existing.effectiveCombustionTempC() * 0.85f
            life[idx] = rng.nextInt(22, 36).toByte()
            flameStyle[idx] = fStyle
            burning[idx] = false
            vx[idx] = (rng.nextFloat() - 0.5f) * 0.4f
            vy[idx] = -0.95f
        } else {
            burning[idx] = true
            if (fuelRemainder[idx] <= 0f) fuelRemainder[idx] = 100f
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
    ): Int = paintLine(x0, y0, x1, y1, radius.toFloat(), material, erase)

    fun paintLine(
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radiusCells: Float,
        material: MaterialType,
        erase: Boolean = false
    ): Int {
        var totalAdded = 0
        val steps = max(abs(x1 - x0), abs(y1 - y0)).coerceAtLeast(1)
        val strokeVx = ((x1 - x0).toFloat() / steps).coerceIn(-0.65f, 0.65f)
        val strokeVy = ((y1 - y0).toFloat() / steps).coerceIn(-0.45f, 0.85f)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = (x0 + (x1 - x0) * t).roundToInt()
            val y = (y0 + (y1 - y0) * t).roundToInt()
            totalAdded += paintDisc(x, y, radiusCells, material, erase)
            if (!erase && (material.phase == PhaseState.LIQUID || material.phase == PhaseState.POWDER) && x in 0 until width && y in 0 until height) {
                val idx = y * width + x
                vx[idx] = (vx[idx] + strokeVx * 0.16f).coerceIn(-0.6f, 0.6f)
                vy[idx] = max(vy[idx], 0.55f + strokeVy * 0.12f).coerceIn(0.45f, 1.1f)
            }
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
    ): Boolean {
        if (x !in 0 until width || y !in 0 until height) return false
        val idx = y * width + x
        val existing = MaterialType.fromId(types[idx])
        if (existing != MaterialType.EMPTY && existing.phase != PhaseState.GAS) return false
        types[idx] = material.id
        temps[idx] = material.defaultTempC
        life[idx] = 100
        fuelRemainder[idx] = 100f
        burning[idx] = false
        noCraftMask[idx] = preventAutoCraft
        flameStyle[idx] = material.effectiveFlameColorStyle()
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

    fun sampleAt(x: Int, y: Int): ProbeSample? {
        if (x !in 0 until width || y !in 0 until height) return null
        val idx = y * width + x
        return ProbeSample(
            gridX = x,
            gridY = y,
            material = MaterialType.fromId(types[idx]),
            temperatureC = temps[idx],
            isBurning = burning[idx]
        )
    }

    fun step() {
        tickCounter++
        shockwavesThisTick = 0
        if (tickCounter == Int.MAX_VALUE) {
            tickCounter = 1
            stampedTick.fill(0)
        }

        stepThermodynamics()
        stepFluidKinematics()
        stepWavePropagationAndHeavyMixing()
        recomputeStats()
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

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val idx = rowOffset + x
                val mat = MaterialType.fromId(types[idx])
                var temp = temps[idx]

                if (mat == MaterialType.EMPTY) {
                    temps[idx] = temp + (amb - temp) * 0.06f
                    continue
                }

                when (mat) {
                    MaterialType.TORCH -> {
                        temp = 1800f
                        temps[idx] = 1800f
                        if (y > 0 && types[idx - w] == MaterialType.EMPTY.id && rng.nextFloat() < 0.25f) {
                            val up = idx - w
                            types[up] = MaterialType.FIRE.id
                            temps[up] = 900f
                            life[up] = rng.nextInt(16, 30).toByte()
                            flameStyle[up] = 0
                        }
                    }
                    MaterialType.LAVA -> {
                        if (temp > 750f && rng.nextFloat() < 0.008f && y > 0 && types[idx - w] == MaterialType.EMPTY.id) {
                            val up = idx - w
                            types[up] = MaterialType.FIRE.id
                            temps[up] = 650f
                            life[up] = rng.nextInt(10, 18).toByte()
                            flameStyle[up] = 4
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
                var radioNeighbors = 0
                var hasAirOrGasContact = false

                val cond = mat.thermalConductivity
                val invCp = 1f / mat.specificHeat.coerceAtLeast(0.12f)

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
                    val nMat = MaterialType.fromId(types[nIdx])
                    val nTemp = temps[nIdx]

                    val pairCond = min(cond, nMat.thermalConductivity) * 0.25f
                    val dT = nTemp - temp
                    if (dT.isFinite()) {
                        val kA = (pairCond * invCp).coerceAtMost(0.18f)
                        val kB = (pairCond / nMat.specificHeat.coerceAtLeast(0.12f)).coerceAtMost(0.18f)
                        temp += dT * kA
                        temps[nIdx] = (nTemp - dT * kB).coerceIn(-273f, 3200f)
                    }

                    if (nMat == MaterialType.EMPTY || nMat == MaterialType.FIRE || nMat == MaterialType.BLUE_FLAME || nMat == MaterialType.CHEMICAL_FLAME || nMat == MaterialType.SPARK || nMat == MaterialType.SMOKE || nMat == MaterialType.STEAM || nMat == MaterialType.ROCKET_PLUME) {
                        if (ny <= y || nMat == MaterialType.FIRE || nMat == MaterialType.BLUE_FLAME || nMat == MaterialType.CHEMICAL_FLAME || nMat == MaterialType.SPARK) {
                            hasAirOrGasContact = true
                        }
                    }
                    if (nMat == MaterialType.FIRE || nMat == MaterialType.BLUE_FLAME || nMat == MaterialType.CHEMICAL_FLAME || nMat == MaterialType.ROCKET_PLUME || nMat == MaterialType.TORCH || nMat == MaterialType.LAVA || burning[nIdx]) {
                        hasAdjacentFlame = true
                    }
                    if (nMat == MaterialType.SPARK) {
                        hasAdjacentSpark = true
                        hasAdjacentFlame = true
                    }
                    if (nMat.effectiveIsOxidizer() && nMat != mat) hasAdjacentOxidizer = true
                    if (nMat == MaterialType.STEEL || nMat == MaterialType.LAVA || nMat == MaterialType.TORCH) hasAdjacentCatalyst = true
                    if (nMat == MaterialType.WATER || nMat == MaterialType.ICE || nMat == MaterialType.LIQUID_NITROGEN || nMat == MaterialType.SUPERFLUID_HE) {
                        hasAdjacentWater = true
                    }
                    if (nMat == MaterialType.WATER || nMat == MaterialType.ICE || nMat == MaterialType.STEAM || nMat == MaterialType.NITRIC_ACID || nMat == MaterialType.PEROXIDE) {
                        hasAdjacentAlkaliTrigger = true
                    }
                    if (nMat == MaterialType.COPPER_SALT || nMat == MaterialType.COPPER_WALL) {
                        hasAdjacentCopper = true
                    }
                    if (nMat == MaterialType.LEAD) {
                        hasAdjacentLead = true
                    }
                    if (nMat == MaterialType.URANIUM || nMat == MaterialType.PLUTONIUM || nMat == MaterialType.RADIUM) {
                        radioNeighbors++
                    }

                    // Hypergolic ignition
                    if (mat == MaterialType.HYDRAZINE && (nMat == MaterialType.LOX || nMat == MaterialType.NITRIC_ACID || nMat == MaterialType.PEROXIDE)) {
                        igniteToPlume(idx, 2300f)
                        igniteToPlume(nIdx, 2300f)
                        break
                    }

                    // Nitric acid corrosion (never corrodes Glass, Ceramic, Lead, Obsidian, or Indestructible)
                    if (mat == MaterialType.NITRIC_ACID &&
                        (nMat == MaterialType.STEEL || nMat == MaterialType.BASALT || nMat == MaterialType.COPPER_WALL || nMat == MaterialType.CONCRETE) &&
                        rng.nextFloat() < (if (nMat == MaterialType.CONCRETE) 0.002f else 0.006f)
                    ) {
                        types[nIdx] = MaterialType.SMOKE.id
                        temps[nIdx] = 95f
                        life[nIdx] = 25
                        burning[nIdx] = false
                        temp += 35f
                    }

                    // Thermite / Magnesium extreme heat melts non-indestructible walls
                    if ((mat == MaterialType.THERMITE || mat == MaterialType.MAGNESIUM_GRAIN) && burning[idx] &&
                        (nMat == MaterialType.STEEL || nMat == MaterialType.BASALT || nMat == MaterialType.BRICK || nMat == MaterialType.CONCRETE || nMat == MaterialType.COPPER_WALL) &&
                        temps[nIdx] >= 1220f && rng.nextFloat() < 0.08f
                    ) {
                        types[nIdx] = MaterialType.LAVA.id
                        temps[nIdx] = 1380f
                        vx[nIdx] = 0f
                        vy[nIdx] = 0.2f
                    }
                }

                // Ambient thermal relaxation
                if (mat == MaterialType.STEAM) {
                    val topCoolBoost = if (y < h / 3) 1.8f else 0.7f
                    temp += (amb - temp) * 0.028f - topCoolBoost
                } else if (mat != MaterialType.TORCH) {
                    temp += (amb - temp) * 0.002f
                }

                if (!temp.isFinite()) temp = amb
                temp = temp.coerceIn(-273f, 3200f)
                temps[idx] = temp

                // Sandbox Powder Crafting Combinations (when base powders tumble & settle together)
                if (doCraftPass && mat.phase == PhaseState.POWDER && !burning[idx] && !noCraftMask[idx] && !hasAdjacentWater) {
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
                            if (rng.nextFloat() < 0.35f) {
                                types[idx] = MaterialType.STEAM.id
                                temps[idx] = 155f
                                life[idx] = 45
                            } else {
                                clearCell(idx)
                            }
                        } else {
                            life[idx] = rem.toByte()
                        }
                    }
                    MaterialType.STEAM -> {
                        if (temp <= 96f) {
                            types[idx] = MaterialType.WATER.id
                            temps[idx] = 85f
                            life[idx] = 100
                            vy[idx] = 0.6f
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
                            vy[idx] = -0.7f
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
                        if (temp <= 650f) {
                            types[idx] = MaterialType.BASALT.id
                            vx[idx] = 0f
                            vy[idx] = 0f
                        }
                    }
                    MaterialType.BASALT -> {
                        if (temp >= 1280f) {
                            types[idx] = MaterialType.LAVA.id
                        }
                    }
                    MaterialType.CONCRETE -> {
                        if (temp >= 1650f) {
                            types[idx] = if (rng.nextFloat() < 0.35f) MaterialType.SAND.id else MaterialType.LAVA.id
                            temps[idx] = 1480f
                        }
                    }
                    MaterialType.BRICK -> {
                        if (temp >= 1520f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = 1450f
                        }
                    }
                    MaterialType.COPPER_WALL -> {
                        if (temp >= 1085f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = 1120f
                        }
                    }
                    MaterialType.CERAMIC -> {
                        if (temp >= 2500f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = 2100f
                        }
                    }
                    MaterialType.OBSIDIAN -> {
                        if (temp >= 1650f) {
                            types[idx] = MaterialType.LAVA.id
                            temps[idx] = 1520f
                        }
                    }
                    MaterialType.INDESTRUCTIBLE -> {
                        // Immune to melting, corrosion, and blasts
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
                            temps[idx] = 1550f
                        }
                    }
                    MaterialType.TIN -> {
                        if (temp >= 232f) {
                            types[idx] = MaterialType.MOLTEN_TIN.id
                            temps[idx] = max(temp, 245f)
                            life[idx] = 100
                            vy[idx] = 0.25f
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
                    }
                    MaterialType.PLUTONIUM -> {
                        val shieldFactor = if (hasAdjacentLead) 0.22f else 1.0f
                        val fissionBoost = if (radioNeighbors >= 1) (radioNeighbors + 1) * 26f else 0f
                        temp = min(2850f, temp + (3.8f + fissionBoost) * shieldFactor)
                        temps[idx] = temp
                        if (!hasAdjacentLead && ((radioNeighbors >= 1 && rng.nextFloat() < 0.08f) || rng.nextFloat() < 0.012f)) {
                            emitRadiationSpark(x, y, style = 3, tempC = 1850f)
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
                    }
                    MaterialType.PEROXIDE -> {
                        if (temp >= 140f || (hasAdjacentCatalyst && rng.nextFloat() < 0.07f)) {
                            types[idx] = MaterialType.STEAM.id
                            temps[idx] = 220f
                            life[idx] = rng.nextInt(50, 85).toByte()
                        }
                    }
                    MaterialType.LIQUID_NITROGEN, MaterialType.SUPERFLUID_HE -> {
                        val boil = mat.boilingPointC ?: -190f
                        if (temp >= boil + 18f && rng.nextFloat() < 0.035f) {
                            types[idx] = MaterialType.CRYO_MIST.id
                            temps[idx] = -140f
                            life[idx] = rng.nextInt(30, 60).toByte()
                        }
                    }
                    else -> {
                        // Violent Alkali Metal + Water / Acid reactions!
                        if (mat == MaterialType.SODIUM && hasAdjacentAlkaliTrigger) {
                            burning[idx] = false
                            fuelRemainder[idx] = 0f
                            triggerShockwave(x, y, idx, radius = 3, force = 1.9f, isFlash = false)
                            continue
                        }
                        if (mat == MaterialType.LITHIUM && hasAdjacentAlkaliTrigger) {
                            burning[idx] = false
                            fuelRemainder[idx] = 0f
                            types[idx] = MaterialType.FIRE.id
                            temps[idx] = 1620f
                            life[idx] = rng.nextInt(16, 28).toByte()
                            flameStyle[idx] = 2
                            emitRadiationSpark(x, y, style = 2, tempC = 1580f)
                            continue
                        }
                        val flash = mat.effectiveFlashPointC()
                        val autoIgn = mat.effectiveAutoIgnitionC()
                        val boil = mat.effectiveBoilingPointC()
                        val burnRate = mat.effectiveBurnRatePerTick()

                        // Boil heated volatile oils visibly
                        if (mat.phase == PhaseState.LIQUID && boil != null && temp >= boil && !hasAdjacentWater) {
                            vy[idx] = (vy[idx] - 0.85f).coerceIn(-2.4f, 2.4f)
                            vx[idx] = (vx[idx] + (rng.nextFloat() - 0.5f) * 0.9f).coerceIn(-2.4f, 2.4f)
                            if (y > 0 && types[idx - w] == MaterialType.EMPTY.id && rng.nextFloat() < 0.14f) {
                                val up = idx - w
                                if (autoIgn != null && temp >= autoIgn * 0.85f) {
                                    types[up] = MaterialType.FIRE.id
                                    temps[up] = mat.effectiveCombustionTempC() * 0.72f
                                    life[up] = rng.nextInt(14, 26).toByte()
                                    flameStyle[up] = mat.effectiveFlameColorStyle()
                                } else {
                                    types[up] = MaterialType.SMOKE.id
                                    temps[up] = temp
                                    life[up] = rng.nextInt(16, 30).toByte()
                                }
                            }
                        }

                        if (flash != null && autoIgn != null && burnRate > 0f) {
                            if (hasAdjacentWater && !mat.effectiveIsOxidizer()) {
                                burning[idx] = false
                                continue
                            }

                            // Water makes Blast Powder / Flash Powder / Sparkler Dust wet and inert!
                            if (hasAdjacentWater && (mat == MaterialType.BLAST_POWDER || mat == MaterialType.FLASH_POWDER || mat == MaterialType.SPARKLER_DUST)) {
                                burning[idx] = false
                                continue
                            }

                            if (hasAdjacentFlame) {
                                val heatBoost = if (hasAdjacentSpark) 95f else 45f
                                temp = min(3200f, temp + heatBoost)
                                temps[idx] = temp
                            }

                            val hasOxygen = hasAirOrGasContact || mat.effectiveIsOxidizer() || hasAdjacentOxidizer || mat.phase == PhaseState.POWDER
                            if (!hasOxygen) {
                                burning[idx] = false
                                continue
                            }

                            if (!burning[idx]) {
                                val sparkIgnitesMetal = hasAdjacentSpark && (mat == MaterialType.ALUMINUM_DUST || mat == MaterialType.MAGNESIUM_GRAIN) && temp >= flash * 0.65f
                                val shouldCatchFire = temp >= autoIgn || (hasAdjacentFlame && temp >= flash) || sparkIgnitesMetal
                                if (shouldCatchFire) {
                                    burning[idx] = true
                                    if (fuelRemainder[idx] <= 0f) {
                                        fuelRemainder[idx] = 100f
                                    }
                                }
                            }

                            if (burning[idx]) {
                                val isRocketCombustion = mat == MaterialType.HYDROX || (hasAdjacentOxidizer && mat.isRocketPropellant)
                                val oxidizerBoost = if (hasAdjacentOxidizer && mat.phase == PhaseState.POWDER) 1.5f else 1.0f
                                val rateMultiplier = (if (isRocketCombustion) 3.0f else 1.0f) * oxidizerBoost
                                val consumed = burnRate * rateMultiplier
                                val rem = (if (fuelRemainder[idx] > 0f) fuelRemainder[idx] else 100f) - consumed
                                fuelRemainder[idx] = rem
                                life[idx] = rem.toInt().coerceIn(0, 100).toByte()

                                val peak = mat.effectiveCombustionTempC()
                                val fStyle = if (hasAdjacentCopper) 8 else mat.effectiveFlameColorStyle()
                                temps[idx] = min(peak, temp + (peak - temp) * 0.22f)

                                // Reactive Powder Specialized Emitters!
                                when (mat) {
                                    MaterialType.SPARKLER_DUST -> {
                                        emitSparklerFountain(x, y, hasAdjacentCopper)
                                    }
                                    MaterialType.MAGNESIUM_GRAIN -> {
                                        if (y > 0 && rng.nextFloat() < 0.55f) {
                                            val sx = (x + rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y - 1).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == MaterialType.EMPTY.id) {
                                                if (rng.nextFloat() < 0.45f) {
                                                    spawnSparkCell(sIdx, (rng.nextFloat() - 0.5f) * 2.4f, -0.9f - rng.nextFloat() * 1.8f, 7, 2400f)
                                                } else {
                                                    types[sIdx] = MaterialType.FIRE.id
                                                    temps[sIdx] = 2400f
                                                    life[sIdx] = rng.nextInt(14, 24).toByte()
                                                    flameStyle[sIdx] = 7
                                                }
                                            }
                                        }
                                    }
                                    MaterialType.ALUMINUM_DUST -> {
                                        if (y > 0 && rng.nextFloat() < 0.48f) {
                                            val sx = (x + rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y - 1).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == MaterialType.EMPTY.id) {
                                                spawnSparkCell(sIdx, (rng.nextFloat() - 0.5f) * 2.8f, -1.0f - rng.nextFloat() * 1.9f, 3, 1950f)
                                            }
                                        }
                                    }
                                    MaterialType.THERMITE -> {
                                        if (y > 0 && rng.nextFloat() < 0.65f) {
                                            val sx = (x + rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val sy = (y - 1).coerceIn(0, h - 1)
                                            val sIdx = sy * w + sx
                                            if (types[sIdx] == MaterialType.EMPTY.id) {
                                                spawnSparkCell(sIdx, (rng.nextFloat() - 0.5f) * 3.0f, -1.2f - rng.nextFloat() * 2.2f, 6, 2450f)
                                            }
                                        }
                                    }
                                    MaterialType.SMOKE_FLARE -> {
                                        if (y > 0) {
                                            val sx = (x + rng.nextInt(-1, 2)).coerceIn(0, w - 1)
                                            val up = (y - 1) * w + sx
                                            if (types[up] == MaterialType.EMPTY.id && rng.nextFloat() < 0.72f) {
                                                types[up] = MaterialType.SMOKE.id
                                                temps[up] = 210f
                                                life[up] = rng.nextInt(55, 95).toByte()
                                                vx[up] = (rng.nextFloat() - 0.5f) * 0.7f
                                                vy[up] = -0.95f
                                            }
                                        }
                                    }
                                    else -> {
                                        // Standard Flame Emission
                                        if (y > 0) {
                                            val aboveIdx = idx - w
                                            val aboveMat = MaterialType.fromId(types[aboveIdx])
                                            if (aboveMat == MaterialType.EMPTY || (aboveMat == MaterialType.FIRE && rng.nextFloat() < 0.22f)) {
                                                if (isRocketCombustion) {
                                                    igniteToPlume(aboveIdx, peak)
                                                } else if (rng.nextFloat() < 0.56f) {
                                                    types[aboveIdx] = MaterialType.FIRE.id
                                                    temps[aboveIdx] = peak * 0.80f
                                                    life[aboveIdx] = rng.nextInt(16, 32).toByte()
                                                    flameStyle[aboveIdx] = fStyle
                                                    vx[aboveIdx] = (rng.nextFloat() - 0.5f) * 0.65f
                                                    vy[aboveIdx] = -0.8f
                                                } else if (mat.effectiveProducesSmoke() && rng.nextFloat() < 0.16f) {
                                                    types[aboveIdx] = MaterialType.SMOKE.id
                                                    temps[aboveIdx] = 220f
                                                    life[aboveIdx] = rng.nextInt(32, 65).toByte()
                                                }
                                            } else if (!isRocketCombustion && rng.nextFloat() < 0.22f) {
                                                val diagX = (x + if (rng.nextBoolean()) 1 else -1).coerceIn(0, w - 1)
                                                val diagIdx = (y - 1) * w + diagX
                                                if (types[diagIdx] == MaterialType.EMPTY.id) {
                                                    types[diagIdx] = MaterialType.FIRE.id
                                                    temps[diagIdx] = peak * 0.74f
                                                    life[diagIdx] = rng.nextInt(14, 28).toByte()
                                                    flameStyle[diagIdx] = fStyle
                                                    vx[diagIdx] = (rng.nextFloat() - 0.5f) * 0.75f
                                                    vy[diagIdx] = -0.7f
                                                }
                                            }
                                        }
                                    }
                                }

                                if (rem <= 0f) {
                                    burning[idx] = false
                                    fuelRemainder[idx] = 0f
                                    when {
                                        mat == MaterialType.BLAST_POWDER -> {
                                            triggerShockwave(x, y, idx, radius = 5, force = 2.6f, isFlash = false)
                                        }
                                        mat == MaterialType.FLASH_POWDER -> {
                                            triggerShockwave(x, y, idx, radius = 6, force = 3.2f, isFlash = true)
                                        }
                                        mat == MaterialType.THERMITE -> {
                                            types[idx] = MaterialType.LAVA.id
                                            temps[idx] = 1750f
                                            life[idx] = 100
                                        }
                                        mat == MaterialType.PLANK -> {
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
                                        (mat == MaterialType.WOOD_DUST || mat == MaterialType.CHARCOAL_DUST) && rng.nextFloat() < 0.40f -> {
                                            types[idx] = MaterialType.ASH.id
                                            temps[idx] = 160f
                                            life[idx] = 100
                                        }
                                        mat.effectiveProducesSmoke() && rng.nextFloat() < 0.40f -> {
                                            types[idx] = MaterialType.SMOKE.id
                                            temps[idx] = 240f
                                            life[idx] = rng.nextInt(32, 60).toByte()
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

    private fun emitSparklerFountain(x: Int, y: Int, copperTint: Boolean) {
        val w = width
        val h = height
        val bursts = if (rng.nextFloat() < 0.7f) 2 else 1
        for (b in 0 until bursts) {
            val sx = (x + rng.nextInt(-1, 2)).coerceIn(0, w - 1)
            val sy = (y - rng.nextInt(1, 3)).coerceIn(0, h - 1)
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
                val spreadVx = (rng.nextFloat() - 0.5f) * 3.2f
                val fountainVy = -1.6f - rng.nextFloat() * 1.9f
                spawnSparkCell(sIdx, spreadVx, fountainVy, style, 1750f)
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

                val nMat = MaterialType.fromId(types[nIdx])
                val dist = sqrt(dSq.toFloat()).coerceAtLeast(1f)
                val falloff = (1f - (dist / (radius + 1f))).coerceIn(0.15f, 1f)

                if (nMat == MaterialType.EMPTY && dist <= 2.4f && rng.nextFloat() < 0.48f) {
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

                if (nMat != MaterialType.EMPTY && nMat.phase != PhaseState.SOLID) {
                    val pushX = (dx / dist) * force * falloff
                    val pushY = (dy / dist) * force * falloff - 0.55f * falloff
                    vx[nIdx] = (vx[nIdx] + pushX).coerceIn(-3.6f, 3.6f)
                    vy[nIdx] = (vy[nIdx] + pushY).coerceIn(-3.6f, 3.6f)
                    temps[nIdx] = min(3000f, temps[nIdx] + 240f * falloff)

                    // Propagate ignition cleanly to dry Blast/Flash/Sparkler neighbors
                    if (!burning[nIdx] && (nMat == MaterialType.BLAST_POWDER || nMat == MaterialType.FLASH_POWDER || nMat == MaterialType.SPARKLER_DUST)) {
                        burning[nIdx] = true
                        if (fuelRemainder[nIdx] <= 0f) fuelRemainder[nIdx] = 100f
                    }
                } else if (nMat == MaterialType.EXPLODER && BlockConfigRegistry.exploderSensitivity >= 4) {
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

                val nMat = MaterialType.fromId(types[nIdx])
                if (nMat == MaterialType.INDESTRUCTIBLE) continue // Unbreakable barrier

                val dist = sqrt(dSq.toFloat()).coerceAtLeast(1f)
                val falloff = (1f - (dist / (radius + 1f))).coerceIn(0.15f, 1f)

                if (nMat == MaterialType.EXPLODER) {
                    temps[nIdx] = max(temps[nIdx] + 280f * falloff, triggerTemp + 35f)
                    burning[nIdx] = true
                    continue
                }

                if (nMat == MaterialType.EMPTY && dist <= max(2.5f, radius * 0.58f) && rng.nextFloat() < (0.35f + power * 0.04f)) {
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

                if (nMat.phase == PhaseState.SOLID) {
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
                                life[nIdx] = rng.nextInt(20, 40).toByte()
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
                } else if (nMat != MaterialType.EMPTY) {
                    val pushX = (dx / dist) * force * falloff
                    val pushY = (dy / dist) * force * falloff - 0.65f * falloff
                    vx[nIdx] = (vx[nIdx] + pushX).coerceIn(-3.6f, 3.6f)
                    vy[nIdx] = (vy[nIdx] + pushY).coerceIn(-3.6f, 3.6f)
                    temps[nIdx] = min(3000f, temps[nIdx] + (200f + power * 45f) * falloff)
                    if (!burning[nIdx] && nMat.isFlammable()) {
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
                val mat = MaterialType.fromId(types[idx])
                if (mat == MaterialType.EMPTY || mat.phase == PhaseState.SOLID) continue

                when (mat.phase) {
                    PhaseState.LIQUID -> moveLiquid2DGravity(x, y, idx, mat, gx, gy)
                    PhaseState.POWDER -> movePowder2DGravity(x, y, idx, mat, gx, gy)
                    PhaseState.GAS -> {
                        when (mat) {
                            MaterialType.SPARK -> moveSpark2D(x, y, idx, gx, gy)
                            MaterialType.FIRE, MaterialType.BLUE_FLAME, MaterialType.CHEMICAL_FLAME, MaterialType.ROCKET_PLUME -> moveFlame2D(x, y, idx, mat, gx, gy)
                            else -> {
                                val sign = if (mat == MaterialType.CRYO_MIST) 1 else -1
                                val gasDx = if (gx.isFinite()) (gx * sign).roundToInt().coerceIn(-1, 1) else 0
                                val gasDy = if (gy.isFinite()) (gy * sign).roundToInt().coerceIn(-1, 1) else sign
                                moveGas2D(x, y, idx, gasDx, if (gasDx == 0 && gasDy == 0) sign else gasDy)
                            }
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
            val targetMat = MaterialType.fromId(types[nextIdx])
            if (targetMat == MaterialType.EMPTY || targetMat == MaterialType.SMOKE || targetMat == MaterialType.FIRE || targetMat == MaterialType.BLUE_FLAME || targetMat == MaterialType.CHEMICAL_FLAME) {
                swapCells(curIdx, nextIdx)
                curX = nx
                curY = ny
                curIdx = nextIdx
            } else if (targetMat == MaterialType.LEAD) {
                // Lead Shield absorbs radiation & spark energy cleanly
                temps[nextIdx] = min(900f, temps[nextIdx] + 8f)
                clearCell(curIdx)
                break
            } else {
                // Bounce & transfer heat on collision!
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
        mat: MaterialType,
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

            // Try combined diagonal/axial step first
            if (nx in 0 until width && ny in 0 until height) {
                val nextIdx = ny * width + nx
                if (canDisplacePowder(mat, nextIdx)) {
                    val intoLiquid = MaterialType.fromId(types[nextIdx]).phase == PhaseState.LIQUID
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

            // Axis-separated fallback to prevent corner snagging!
            var slid = false
            if (sy != 0 && sx != 0) {
                val yOnlyY = curY + sy
                if (yOnlyY in 0 until height) {
                    val yOnlyIdx = yOnlyY * width + curX
                    if (canDisplacePowder(mat, yOnlyIdx)) {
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
                        if (canDisplacePowder(mat, xOnlyIdx)) {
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

        // Granular diagonal slide (zero-allocation, creates natural ~45° cones!)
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

        val slideProb = when (mat) {
            MaterialType.ALUMINUM_DUST, MaterialType.CHARCOAL_DUST, MaterialType.ASH, MaterialType.WOOD_DUST -> 0.62f
            MaterialType.SAND, MaterialType.MAGNESIUM_GRAIN, MaterialType.OXIDISER_SALT -> 0.78f
            else -> 0.72f
        }

        val nx1 = curX + d1x
        val ny1 = curY + d1y
        if (nx1 in 0 until width && ny1 in 0 until height) {
            val diag1 = ny1 * width + nx1
            if (canDisplacePowder(mat, diag1) && rng.nextFloat() < slideProb) {
                swapCells(curIdx, diag1)
                return
            }
        }
        val nx2 = curX + d2x
        val ny2 = curY + d2y
        if (nx2 in 0 until width && ny2 in 0 until height) {
            val diag2 = ny2 * width + nx2
            if (canDisplacePowder(mat, diag2) && rng.nextFloat() < slideProb) {
                swapCells(curIdx, diag2)
            }
        }
    }

    private fun canDisplacePowder(mover: MaterialType, targetIdx: Int): Boolean {
        val target = MaterialType.fromId(types[targetIdx])
        if (target == MaterialType.EMPTY) return true
        if (stampedTick[targetIdx] == tickCounter) return false
        if (target.phase == PhaseState.GAS) return true
        if (target.phase == PhaseState.LIQUID && mover.effectiveDensity() > target.effectiveDensity() + 0.08f) {
            val densDiff = mover.effectiveDensity() - target.effectiveDensity()
            val prob = (0.45f + densDiff * 0.18f).coerceIn(0.45f, 0.85f)
            return rng.nextFloat() < prob
        }
        return false
    }

    private fun moveLiquid2DGravity(
        x: Int,
        y: Int,
        idx: Int,
        mat: MaterialType,
        gx: Float,
        gy: Float
    ) {
        val visc = mat.effectiveViscosity()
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
            if (canDisplaceLiquid(mat, nextIdx)) {
                swapCells(curIdx, nextIdx)
                curX = nx
                curY = ny
                curIdx = nextIdx
                moved = true
            } else {
                // Axis-separated slide if diagonal move hit a corner
                var slid = false
                if (sx != 0 && sy != 0) {
                    val yIdx = (curY + sy) * width + curX
                    if (canDisplaceLiquid(mat, yIdx)) {
                        swapCells(curIdx, yIdx)
                        curY += sy
                        curIdx = yIdx
                        vx[curIdx] *= 0.4f
                        fracX[curIdx] = 0f
                        moved = true
                        slid = true
                    } else {
                        val xIdx = curY * width + (curX + sx)
                        if (canDisplaceLiquid(mat, xIdx)) {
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

                val nextMat = MaterialType.fromId(types[nextIdx])
                val isFreeFallingPeer = nextMat.phase == PhaseState.LIQUID && (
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

        // Supported check so falling droplets in air stay cohesive while landed pools level completely flat
        val isSupported = if (abs(gy) >= abs(gx)) {
            val downY = curY + if (gy >= 0f) 1 else -1
            if (downY !in 0 until height) {
                true
            } else {
                val belowIdx = downY * width + curX
                val belowMat = MaterialType.fromId(types[belowIdx])
                belowMat.phase == PhaseState.SOLID || belowMat.phase == PhaseState.POWDER ||
                    (belowMat.phase == PhaseState.LIQUID && abs(vy[belowIdx]) < 0.75f)
            }
        } else {
            val sideX = curX + if (gx >= 0f) 1 else -1
            if (sideX !in 0 until width) {
                true
            } else {
                val sideIdx = curY * width + sideX
                val sideMat = MaterialType.fromId(types[sideIdx])
                sideMat.phase == PhaseState.SOLID || sideMat.phase == PhaseState.POWDER ||
                    (sideMat.phase == PhaseState.LIQUID && abs(vx[sideIdx]) < 0.75f)
            }
        }

        if (!isSupported) return

        // 2. Diagonal slide along gravity (zero-allocation)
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
            if (canDisplaceLiquid(mat, diagIdx)) {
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
            if (canDisplaceLiquid(mat, diagIdx)) {
                vx[curIdx] = (vx[curIdx] + d2x * 0.40f * viscDamp).coerceIn(-3.4f, 3.4f)
                vy[curIdx] = (vy[curIdx] + d2y * 0.40f * viscDamp).coerceIn(-3.4f, 3.4f)
                swapCells(curIdx, diagIdx)
                return
            }
        }

        // 3. Bidirectional Hydrostatic Leveling across pool plateaus (never misses a drop on the opposite side!)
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
                    val checkMat = MaterialType.fromId(types[checkIdx])
                    if (checkMat == MaterialType.EMPTY || checkMat.phase == PhaseState.GAS) {
                        vx[curIdx] = (vx[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                        swapCells(curIdx, checkIdx)
                        return
                    } else if (checkMat.phase == PhaseState.SOLID || checkMat.phase == PhaseState.POWDER) {
                        break
                    } else if (checkMat.phase == PhaseState.LIQUID && (curY + downStep) in 0 until height) {
                        val dropIdx = (curY + downStep) * width + tx
                        if (canDisplaceLiquid(mat, dropIdx)) {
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
                    val checkMat = MaterialType.fromId(types[checkIdx])
                    if (checkMat == MaterialType.EMPTY || checkMat.phase == PhaseState.GAS) {
                        vy[curIdx] = (vy[curIdx] + scanDir * 0.42f * viscDamp).coerceIn(-3.2f, 3.2f)
                        swapCells(curIdx, checkIdx)
                        return
                    } else if (checkMat.phase == PhaseState.SOLID || checkMat.phase == PhaseState.POWDER) {
                        break
                    } else if (checkMat.phase == PhaseState.LIQUID && (curX + sideStep) in 0 until width) {
                        val dropIdx = ty * width + (curX + sideStep)
                        if (canDisplaceLiquid(mat, dropIdx)) {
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
        val gravDown = gravityY >= 0f

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val mat = MaterialType.fromId(types[idx])
                if (mat.phase != PhaseState.LIQUID) continue
                val mDens = mat.effectiveDensity()

                // Bidirectional Density Displacement & Powder Buoyancy along gravity
                val downOff = if (abs(gravityY) >= abs(gravityX)) (if (gravDown) w else -w) else (if (gravityX >= 0f) 1 else -1)
                val belowIdx = idx + downOff
                val belowMat = MaterialType.fromId(types[belowIdx])

                if (stampedTick[idx] != tickCounter && stampedTick[belowIdx] != tickCounter) {
                    // 1. Light powders (Wood Sawdust, Charcoal Dust, Ash) float upward through denser liquids!
                    if (belowMat.phase == PhaseState.POWDER && mDens > belowMat.effectiveDensity() + 0.12f) {
                        val floatChance = ((mDens - belowMat.effectiveDensity()) * 0.35f).coerceIn(0.20f, 0.72f)
                        if (rng.nextFloat() < floatChance) {
                            swapCells(idx, belowIdx)
                            continue
                        }
                    }
                    // 2. Settled heavy liquid sinks beneath lighter liquid reliably even when vy == 0
                    if (belowMat.phase == PhaseState.LIQUID) {
                        val bDens = belowMat.effectiveDensity()
                        val thresh = if (mat.isMiscibleWith(belowMat)) 0.06f else 0.02f
                        if (mDens > bDens + thresh) {
                            val sinkChance = ((mDens - bDens) * 0.55f / mat.effectiveViscosity().coerceAtLeast(1)).coerceIn(0.22f, 0.85f)
                            if (rng.nextFloat() < sinkChance) {
                                swapCells(idx, belowIdx)
                                continue
                            }
                        }
                    }
                }

                if (x < 2 || x >= w - 2 || y < 2 || y >= h - 2) continue

                // Thermal convection buoyancy inside heated liquids
                val upIdx = idx - w
                val upMat = MaterialType.fromId(types[upIdx])
                if ((upMat == mat || mat.isMiscibleWith(upMat)) && stampedTick[upIdx] != tickCounter) {
                    val tempDiff = temps[idx] - temps[upIdx]
                    if (tempDiff >= 6f) {
                        val convectChance = ((tempDiff - 4f) * 0.02f).coerceIn(0.12f, 0.65f)
                        if (rng.nextFloat() < convectChance) {
                            vy[idx] = (vy[idx] - 0.5f).coerceIn(-2.5f, 2.5f)
                            swapCells(idx, upIdx)
                            continue
                        }
                    }
                }

                // Keep free-falling droplets/streams cohesive until they land on ground or a pool
                val isAirborneDroplet = belowMat == MaterialType.EMPTY || belowMat.phase == PhaseState.GAS ||
                    (belowMat.phase == PhaseState.LIQUID && (abs(vx[belowIdx]) + abs(vy[belowIdx])) > 0.85f)
                if (isAirborneDroplet) {
                    if (abs(gravityY) >= abs(gravityX)) vx[idx] *= 0.85f else vy[idx] *= 0.85f
                    continue
                }

                // Coherent horizontal wave velocity coupling across connected liquid pools
                if (MaterialType.fromId(types[idx - 1]).phase == PhaseState.LIQUID &&
                    MaterialType.fromId(types[idx + 1]).phase == PhaseState.LIQUID
                ) {
                    vx[idx] = (vx[idx] * 0.66f + (vx[idx - 1] + vx[idx + 1]) * 0.17f).coerceIn(-3.4f, 3.4f)
                }

                // Heavy eddy mixing between miscible liquids
                val reach = if (abs(vx[idx]) + abs(vy[idx]) > 0.35f) 2 else 1
                val dx = rng.nextInt(-reach, reach + 1)
                val dy = rng.nextInt(-reach, reach + 1)
                if (dx != 0 || dy != 0) {
                    val nIdx = (y + dy) * w + (x + dx)
                    val nMat = MaterialType.fromId(types[nIdx])
                    if (mat.isMiscibleWith(nMat)) {
                        val motion = abs(vx[idx]) + abs(vy[idx]) + abs(vx[nIdx]) + abs(vy[nIdx])
                        val viscFactor = ((mat.effectiveViscosity() + nMat.effectiveViscosity()) * 0.5f).coerceAtLeast(1f)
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

                // Surface wave slosh only when an adjacent surface step-down exists or wave is active
                if (types[idx - w] == MaterialType.EMPTY.id) {
                    val leftEmpty = types[idx - 1] == MaterialType.EMPTY.id
                    val rightEmpty = types[idx + 1] == MaterialType.EMPTY.id
                    val leftFull = !leftEmpty && types[idx - 1 - w] != MaterialType.EMPTY.id
                    val rightFull = !rightEmpty && types[idx + 1 - w] != MaterialType.EMPTY.id
                    if (leftFull && rightEmpty) {
                        vx[idx] = (vx[idx] + 0.36f).coerceIn(-3.4f, 3.4f)
                    } else if (rightFull && leftEmpty) {
                        vx[idx] = (vx[idx] - 0.36f).coerceIn(-3.4f, 3.4f)
                    }
                }

                val damp = (0.92f - mat.effectiveViscosity() * 0.016f).coerceIn(0.64f, 0.92f)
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
                val mat = MaterialType.fromId(types[idx])
                if (mat == MaterialType.EMPTY || mat.phase == PhaseState.SOLID) continue
                if (rng.nextFloat() > 0.42f) continue
                val nx = x + rng.nextInt(-1, 2)
                val ny = y + rng.nextInt(-1, 2)
                if (nx in 0 until w && ny in 0 until h) {
                    val nIdx = ny * w + nx
                    val nMat = MaterialType.fromId(types[nIdx])
                    if (nMat == MaterialType.EMPTY || mat.isMiscibleWith(nMat)) {
                        swapCells(idx, nIdx)
                    }
                }
            }
        }
    }

    private fun moveFlame2D(x: Int, y: Int, idx: Int, mat: MaterialType, gx: Float, gy: Float) {
        val riseX = if (gx.isFinite()) (-gx).roundToInt().coerceIn(-1, 1) else 0
        val riseY = if (gy.isFinite()) (-gy).roundToInt().coerceIn(-1, 1) else -1
        val stepY = if (riseX == 0 && riseY == 0) -1 else riseY

        val curlJitter = (rng.nextFloat() - 0.5f) * 0.75f
        vx[idx] = (vx[idx] * 0.72f + curlJitter + riseX * 0.25f).coerceIn(-1.4f, 1.4f)
        val driftX = if (abs(vx[idx]) > 0.35f) (if (vx[idx] > 0f) 1 else -1) else rng.nextInt(-1, 2)
        val targetX = (x + if (rng.nextFloat() < 0.65f) driftX else riseX).coerceIn(0, width - 1)
        val jump = if (mat == MaterialType.ROCKET_PLUME || (life[idx].toInt() > 24 && rng.nextFloat() < 0.35f)) 2 else 1
        val targetY = (y + stepY * jump).coerceIn(0, height - 1)

        val targetIdx = targetY * width + targetX
        val targetMat = MaterialType.fromId(types[targetIdx])
        if (targetMat == MaterialType.EMPTY || targetMat == MaterialType.SMOKE) {
            swapCells(idx, targetIdx)
            return
        }

        val fallbackX = (x + rng.nextInt(-1, 2)).coerceIn(0, width - 1)
        val fallbackY = (y + stepY).coerceIn(0, height - 1)
        val fallbackIdx = fallbackY * width + fallbackX
        if (types[fallbackIdx] == MaterialType.EMPTY.id) {
            swapCells(idx, fallbackIdx)
        }
    }

    private fun moveGas2D(x: Int, y: Int, idx: Int, dirX: Int, dirY: Int) {
        val jitterX = if (dirX == 0) rng.nextInt(-1, 2) else dirX
        val jitterY = if (dirY == 0) rng.nextInt(-1, 2) else dirY
        val nx = (x + jitterX).coerceIn(0, width - 1)
        val ny = (y + jitterY).coerceIn(0, height - 1)
        val targetIdx = ny * width + nx
        val targetMat = MaterialType.fromId(types[targetIdx])
        if (targetMat == MaterialType.EMPTY || (targetMat.phase == PhaseState.LIQUID && rng.nextFloat() < 0.25f)) {
            swapCells(idx, targetIdx)
            return
        }
        val sideX = (x + rng.nextInt(-1, 2)).coerceIn(0, width - 1)
        val sideY = (y + rng.nextInt(-1, 2)).coerceIn(0, height - 1)
        val sideIdx = sideY * width + sideX
        if (types[sideIdx] == MaterialType.EMPTY.id) {
            swapCells(idx, sideIdx)
        }
    }

    private fun canDisplaceLiquid(mover: MaterialType, targetIdx: Int): Boolean {
        val target = MaterialType.fromId(types[targetIdx])
        if (target == MaterialType.EMPTY) return true
        if (stampedTick[targetIdx] == tickCounter) return false
        if (target.phase == PhaseState.GAS) return true
        if (target.phase == PhaseState.LIQUID) {
            val mDens = mover.effectiveDensity()
            val tDens = target.effectiveDensity()
            if (!mover.isMiscibleWith(target) && mDens > tDens + 0.02f) {
                return rng.nextFloat() < 0.68f
            }
            if (mover.isMiscibleWith(target) && mDens > tDens + 0.04f) {
                return rng.nextFloat() < 0.36f
            }
        }
        if (target.phase == PhaseState.POWDER && mover.effectiveDensity() > target.effectiveDensity() + 0.12f) {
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
                if (MaterialType.fromId(b).phase == PhaseState.LIQUID) {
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
     * colorful sparks, and fuel-matched flame colors.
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
                val mat = MaterialType.fromId(types[i])
                cellColorBuffer[i] = if (isThermal) {
                    temperatureToThermalArgb(temps[i], mat != MaterialType.EMPTY)
                } else {
                    renderMaterialArgb(mat, x, y, i)
                }
            }
        }

        for (y in 0 until h) {
            val row = y * w
            val outY = y * 2
            for (x in 0 until w) {
                val i = row + x
                val mat = MaterialType.fromId(types[i])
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

                val upMat = if (upIdx >= 0) MaterialType.fromId(types[upIdx]) else MaterialType.EMPTY
                val downMat = if (downIdx >= 0) MaterialType.fromId(types[downIdx]) else MaterialType.BASALT
                val leftMat = if (leftIdx >= 0) MaterialType.fromId(types[leftIdx]) else MaterialType.BASALT
                val rightMat = if (rightIdx >= 0) MaterialType.fromId(types[rightIdx]) else MaterialType.BASALT

                when {
                    mat == MaterialType.EMPTY -> {
                        val black = 0xFF000000.toInt()
                        var c00 = baseColor
                        var c10 = baseColor
                        var c01 = baseColor
                        var c11 = baseColor

                        val upLiq = upMat.phase == PhaseState.LIQUID
                        val downLiq = downMat.phase == PhaseState.LIQUID
                        val leftLiq = leftMat.phase == PhaseState.LIQUID
                        val rightLiq = rightMat.phase == PhaseState.LIQUID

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
                    mat.phase == PhaseState.LIQUID -> {
                        val black = 0xFF000000.toInt()
                        val hasTop = upMat.phase == PhaseState.LIQUID || upMat.phase == PhaseState.SOLID
                        val hasBottom = downMat.phase == PhaseState.LIQUID || downMat.phase == PhaseState.SOLID
                        val hasLeft = leftMat.phase == PhaseState.LIQUID || leftMat.phase == PhaseState.SOLID
                        val hasRight = rightMat.phase == PhaseState.LIQUID || rightMat.phase == PhaseState.SOLID

                        var c00 = baseColor; var c10 = baseColor
                        var c01 = baseColor; var c11 = baseColor

                        if (leftMat.phase == PhaseState.LIQUID && leftIdx >= 0) {
                            val b = lerpColor(baseColor, cellColorBuffer[leftIdx], 0.35f)
                            c00 = b; c01 = b
                        }
                        if (rightMat.phase == PhaseState.LIQUID && rightIdx >= 0) {
                            val b = lerpColor(baseColor, cellColorBuffer[rightIdx], 0.35f)
                            c10 = b; c11 = b
                        }

                        if (!hasTop) {
                            val shine = lerpColor(baseColor, ColorPaletteHelper.brighten(mat.effectiveAccentColor()), 0.42f)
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
                    mat.phase == PhaseState.POWDER -> {
                        val bCol = baseColor
                        val aCol = if (burning[i]) 0xFFFFFFFF.toInt() else mat.effectiveAccentColor()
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

    private fun renderMaterialArgb(mat: MaterialType, x: Int, y: Int, idx: Int): Int {
        if (mat == MaterialType.EMPTY) {
            // Unrolled 4-neighbor glow check (zero heap allocations)
            for (dir in 0..3) {
                val nIdx = when (dir) {
                    0 -> idx + width
                    1 -> idx - 1
                    2 -> idx + 1
                    else -> idx - width
                }
                if (nIdx !in 0 until size) continue
                val nMat = MaterialType.fromId(types[nIdx])
                val isDirectAbove = dir == 0
                if (nMat == MaterialType.FIRE) {
                    return when (flameStyle[nIdx].toInt()) {
                        1 -> if (isDirectAbove) 0xFF061E34.toInt() else 0xFF03101D.toInt()
                        2 -> if (isDirectAbove) 0xFF210726.toInt() else 0xFF120315.toInt()
                        3 -> if (isDirectAbove) 0xFF062130.toInt() else 0xFF03121B.toInt()
                        5 -> if (isDirectAbove) 0xFF082032.toInt() else 0xFF04111D.toInt()
                        6 -> if (isDirectAbove) 0xFF241B03.toInt() else 0xFF140E02.toInt()
                        7 -> if (isDirectAbove) 0xFF263345.toInt() else 0xFF131B26.toInt() // Intense white-blue Mg glow
                        8 -> if (isDirectAbove) 0xFF04261E.toInt() else 0xFF021410.toInt() // Emerald-cyan Cu glow
                        else -> if (isDirectAbove) 0xFF210A02.toInt() else 0xFF120501.toInt()
                    }
                } else if (nMat == MaterialType.BLUE_FLAME) {
                    return if (isDirectAbove) 0xFF07233D.toInt() else 0xFF041322.toInt()
                } else if (nMat == MaterialType.CHEMICAL_FLAME) {
                    return if (isDirectAbove) 0xFF042A1E.toInt() else 0xFF021610.toInt()
                } else if (nMat == MaterialType.SPARK) {
                    return when (flameStyle[nIdx].toInt()) {
                        1 -> 0xFF062033.toInt()
                        2 -> 0xFF260829.toInt()
                        5, 8 -> 0xFF05241A.toInt()
                        7 -> 0xFF222D3D.toInt()
                        else -> 0xFF241A04.toInt()
                    }
                } else if (nMat == MaterialType.MAGNESIUM_GRAIN && burning[nIdx]) {
                    return 0xFF334155.toInt() // Intense dazzling white-blue halo around burning Magnesium!
                } else if (nMat == MaterialType.RADIUM || nMat == MaterialType.URANIUM) {
                    return 0xFF051F0F.toInt()
                } else if (nMat == MaterialType.PLUTONIUM) {
                    return 0xFF041F24.toInt()
                } else if (nMat == MaterialType.LAVA) {
                    return if (isDirectAbove) 0xFF1C0802.toInt() else 0xFF100401.toInt()
                } else if (nMat == MaterialType.ROCKET_PLUME) {
                    return if (isDirectAbove) 0xFF061E2C.toInt() else 0xFF031019.toInt()
                }
            }
            return 0xFF000000.toInt()
        }

        val temp = temps[idx]

        if (mat == MaterialType.FIRE) {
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

        if (mat == MaterialType.BLUE_FLAME) {
            val ttl = life[idx].toInt().coerceIn(0, 42) / 42f
            return renderThreeStopFlame(0xFF1D4ED8.toInt(), 0xFF38BDF8.toInt(), 0xFFFFFFFF.toInt(), ttl)
        }

        if (mat == MaterialType.CHEMICAL_FLAME) {
            val ttl = life[idx].toInt().coerceIn(0, 42) / 42f
            return renderThreeStopFlame(0xFF047857.toInt(), 0xFF10B981.toInt(), 0xFFD9F99D.toInt(), ttl)
        }

        if (mat == MaterialType.SPARK) {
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

        if (mat == MaterialType.ROCKET_PLUME) {
            val ttl = life[idx].toInt().coerceIn(0, 22) / 22f
            return renderThreeStopFlame(0xFF0284C7.toInt(), 0xFF67E8F9.toInt(), 0xFFFFFFFF.toInt(), ttl)
        }

        if (mat.phase == PhaseState.LIQUID) {
            var color = mat.effectiveBaseColor()
            val accent = mat.effectiveAccentColor()
            val aboveEmpty = y > 0 && (types[idx - width] == MaterialType.EMPTY.id || MaterialType.fromId(types[idx - width]).phase == PhaseState.GAS)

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
                    val nMat = MaterialType.fromId(types[nIdx])
                    if (mat.isMiscibleWith(nMat)) {
                        val nc = nMat.effectiveBaseColor()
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

            if (mat == MaterialType.WATER && temp > 72f) {
                val boilGlow = ((temp - 72f) / 30f).coerceIn(0f, 0.36f)
                if (((x + y + tickCounter) and 1) == 0) {
                    color = lerpColor(color, 0xFFE0F2FE.toInt(), boilGlow)
                }
            }

            if (aboveEmpty) {
                color = lerpColor(color, accent, 0.65f)
            } else if (y + 1 < height && types[idx + width] != MaterialType.EMPTY.id) {
                color = lerpColor(color, 0xFF000000.toInt(), 0.10f)
            }

            if (burning[idx]) {
                val glowColor = when (mat.effectiveFlameColorStyle().toInt()) {
                    1 -> 0xFFBAE6FD.toInt()
                    2 -> 0xFFF5D0FE.toInt()
                    3 -> 0xFFFFFFFF.toInt()
                    5 -> 0xFF67E8F9.toInt()
                    6 -> 0xFFFEF9C3.toInt()
                    else -> 0xFFFDE047.toInt()
                }
                color = lerpColor(color, glowColor, 0.62f)
            }

            if (mat == MaterialType.LAVA) {
                val glow = ((temp - 650f) / 600f).coerceIn(0f, 1f)
                color = lerpColor(0xFF991B1B.toInt(), 0xFFFACC15.toInt(), glow * 0.75f)
            }
            return color
        }

        // Animated metallic glint & radioactive shimmer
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

        // Distinct textures & architectural patterns for Solid blocks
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
