package com.example.simulation

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

data class ProbeSample(
    val gridX: Int,
    val gridY: Int,
    val material: MaterialType,
    val temperatureC: Float,
    val isBurning: Boolean = false
)

/**
 * Full-screen 2D hybrid velocity-momentum fluid, 2D-gravity (tilt/rotation), heavy miscible mixing,
 * direct flame-in-water boiling, fast steam condensation, and top-down surface combustion engine.
 */
class FluidEngine(
    val width: Int = GRID_WIDTH,
    val height: Int = GRID_HEIGHT
) {
    companion object {
        const val GRID_WIDTH = 108
        const val GRID_HEIGHT = 176
        const val RENDER_SCALE = 3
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
    val burning = BooleanArray(size)
    val flameStyle = ByteArray(size)
    private val fuelRemainder = FloatArray(size)
    private val stampedTick = IntArray(size)
    private val cellColorBuffer = IntArray(size)
    val pixelBuffer = IntArray(renderSize)

    var ambientTempC: Float = 22f
    var gravityScale: Float = 1.0f
    var gravityX: Float = 0.0f
    var gravityY: Float = 1.0f
    var thermalVision: Boolean = false
    var activeParticleCount: Int = 0
        private set
    var liquidParticleCount: Int = 0
        private set
    var averageTempC: Float = 22f
        private set
    var maxTempC: Float = 22f
        private set

    private var tickCounter = 1
    private val rng = Random(42)

    fun clear() {
        types.fill(MaterialType.EMPTY.id)
        temps.fill(ambientTempC)
        life.fill(0)
        vx.fill(0f)
        vy.fill(0f)
        burning.fill(false)
        flameStyle.fill(0)
        fuelRemainder.fill(0f)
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
        recomputeStats()
    }

    fun paintDisc(
        centerX: Int,
        centerY: Int,
        radius: Int,
        material: MaterialType,
        erase: Boolean = false
    ): Int {
        var addedCount = 0
        val rSq = radius * radius
        for (dy in -radius..radius) {
            val y = centerY + dy
            if (y !in 0 until height) continue
            for (dx in -radius..radius) {
                val x = centerX + dx
                if (x !in 0 until width) continue
                if (dx * dx + dy * dy <= rSq) {
                    val idx = y * width + x
                    if (erase) {
                        clearCell(idx)
                    } else {
                        val existing = MaterialType.fromId(types[idx])
                        if (material == MaterialType.FIRE) {
                            when {
                                existing == MaterialType.EMPTY || existing.phase == PhaseState.GAS -> {
                                    if (existing != MaterialType.FIRE) addedCount++
                                    types[idx] = MaterialType.FIRE.id
                                    temps[idx] = material.defaultTempC
                                    life[idx] = rng.nextInt(22, 40).toByte()
                                    flameStyle[idx] = 0
                                    burning[idx] = false
                                    vx[idx] = (rng.nextFloat() - 0.5f) * 0.5f
                                    vy[idx] = -0.65f
                                }
                                existing == MaterialType.WATER -> {
                                    // Flame painted directly inside Water heats & boils it on contact!
                                    temps[idx] = max(temps[idx] + 55f, 108f)
                                    vx[idx] += (rng.nextFloat() - 0.5f) * 1.4f
                                    vy[idx] -= 0.8f
                                }
                                existing == MaterialType.ICE -> {
                                    temps[idx] = max(temps[idx] + 40f, 12f)
                                }
                                existing.flashPointC != null -> {
                                    temps[idx] = max(temps[idx], existing.flashPointC + 35f)
                                }
                                else -> {
                                    temps[idx] = min(1400f, temps[idx] + 45f)
                                }
                            }
                        } else if (material.phase == PhaseState.SOLID || existing == MaterialType.EMPTY || existing.phase == PhaseState.GAS) {
                            if (existing != material) addedCount++
                            types[idx] = material.id
                            temps[idx] = material.defaultTempC
                            life[idx] = if (material.phase == PhaseState.LIQUID) 100 else rng.nextInt(0, 16).toByte()
                            fuelRemainder[idx] = if (material.phase == PhaseState.LIQUID) 100f else 0f
                            burning[idx] = false
                            flameStyle[idx] = material.flameColorStyle
                            vx[idx] = 0f
                            vy[idx] = if (material.phase == PhaseState.LIQUID) 0.55f else 0f
                        }
                    }
                }
            }
        }
        return addedCount
    }

    fun paintLine(
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radius: Int,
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
            totalAdded += paintDisc(x, y, radius, material, erase)
            if (!erase && material.phase == PhaseState.LIQUID && x in 0 until width && y in 0 until height) {
                val idx = y * width + x
                vx[idx] = (vx[idx] + strokeVx * 0.16f).coerceIn(-0.6f, 0.6f)
                vy[idx] = max(vy[idx], 0.55f + strokeVy * 0.12f).coerceIn(0.45f, 1.1f)
            }
        }
        return totalAdded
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
        burning[idx] = false
        flameStyle[idx] = 0
        fuelRemainder[idx] = 0f
    }

    private fun stepThermodynamics() {
        val w = width
        val h = height
        val amb = ambientTempC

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
                            life[up] = rng.nextInt(14, 28).toByte()
                            flameStyle[up] = 0
                        }
                    }
                    MaterialType.LAVA -> {
                        if (temp > 750f && rng.nextFloat() < 0.008f && y > 0 && types[idx - w] == MaterialType.EMPTY.id) {
                            val up = idx - w
                            types[up] = MaterialType.FIRE.id
                            temps[up] = 650f
                            life[up] = rng.nextInt(8, 16).toByte()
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
                var hasAdjacentOxidizer = false
                var hasAdjacentCatalyst = false
                var hasAdjacentWater = false
                var hasAirOrGasContact = false

                val cond = mat.thermalConductivity
                val invCp = 1f / mat.specificHeat.coerceAtLeast(0.14f)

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

                    // Unconditionally stable 4-neighbor heat conduction (CFL factor <= 0.18 per neighbor)
                    val pairCond = min(cond, nMat.thermalConductivity) * 0.25f
                    val dT = nTemp - temp
                    if (dT.isFinite()) {
                        val kA = (pairCond * invCp).coerceAtMost(0.18f)
                        val kB = (pairCond / nMat.specificHeat.coerceAtLeast(0.14f)).coerceAtMost(0.18f)
                        temp += dT * kA
                        temps[nIdx] = (nTemp - dT * kB).coerceIn(-273f, 3200f)
                    }

                    if (nMat == MaterialType.EMPTY || nMat == MaterialType.FIRE || nMat == MaterialType.SMOKE || nMat == MaterialType.STEAM || nMat == MaterialType.ROCKET_PLUME) {
                        if (ny <= y) hasAirOrGasContact = true
                    }
                    if (nMat == MaterialType.FIRE || nMat == MaterialType.ROCKET_PLUME || nMat == MaterialType.TORCH || nMat == MaterialType.LAVA || burning[nIdx]) {
                        hasAdjacentFlame = true
                    }
                    if (nMat.isOxidizer && nMat != mat) hasAdjacentOxidizer = true
                    if (nMat == MaterialType.STEEL || nMat == MaterialType.LAVA || nMat == MaterialType.TORCH) hasAdjacentCatalyst = true
                    if (nMat == MaterialType.WATER || nMat == MaterialType.ICE || nMat == MaterialType.LIQUID_NITROGEN || nMat == MaterialType.SUPERFLUID_HE) {
                        hasAdjacentWater = true
                    }

                    // Hypergolic ignition
                    if (mat == MaterialType.HYDRAZINE && (nMat == MaterialType.LOX || nMat == MaterialType.NITRIC_ACID || nMat == MaterialType.PEROXIDE)) {
                        igniteToPlume(idx, 2300f)
                        igniteToPlume(nIdx, 2300f)
                        break
                    }

                    // Nitric acid corrosion
                    if (mat == MaterialType.NITRIC_ACID && (nMat == MaterialType.STEEL || nMat == MaterialType.BASALT) && rng.nextFloat() < 0.006f) {
                        types[nIdx] = MaterialType.SMOKE.id
                        temps[nIdx] = 95f
                        life[nIdx] = 25
                        burning[nIdx] = false
                        temp += 35f
                    }
                }

                // Ambient thermal relaxation (STEAM cools down much faster so it condenses in seconds, not minutes!)
                if (mat == MaterialType.STEAM) {
                    val topCoolBoost = if (y < h / 3) 1.8f else 0.7f
                    temp += (amb - temp) * 0.028f - topCoolBoost
                } else if (mat != MaterialType.TORCH) {
                    temp += (amb - temp) * 0.002f
                }

                if (!temp.isFinite()) temp = amb
                temp = temp.coerceIn(-273f, 3200f)
                temps[idx] = temp

                when (mat) {
                    MaterialType.FIRE -> {
                        val rem = life[idx].toInt() - 1
                        if (rem <= 0 || hasAdjacentWater) {
                            if (hasAdjacentWater) {
                                // Fire touching Water injects real heat into adjacent water before turning to Steam!
                                for (dir in 0..3) {
                                    val nx = if (dir == 0) x - 1 else if (dir == 1) x + 1 else x
                                    val ny = if (dir == 2) y - 1 else if (dir == 3) y + 1 else y
                                    if (nx in 0 until w && ny in 0 until h) {
                                        val nIdx = ny * w + nx
                                        if (types[nIdx] == MaterialType.WATER.id) {
                                            temps[nIdx] += 26f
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
                            temps[idx] = max(temp * 0.985f, 520f)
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
                        // Condenses back into liquid Water smoothly & briskly once cooled below 96°C!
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
                        // Top-down Surface Combustion (never vanishes instantly!)
                        val flash = mat.flashPointC
                        val autoIgn = mat.autoIgnitionC
                        if (flash != null && autoIgn != null && mat.burnRatePerTick > 0f) {
                            if (hasAdjacentWater && !mat.isOxidizer) {
                                burning[idx] = false
                                continue
                            }

                            val hasOxygen = hasAirOrGasContact || mat.isOxidizer || hasAdjacentOxidizer
                            if (!hasOxygen) {
                                burning[idx] = false
                                continue
                            }

                            if (!burning[idx]) {
                                val shouldCatchFire = temp >= autoIgn || (hasAdjacentFlame && temp >= flash)
                                if (shouldCatchFire) {
                                    burning[idx] = true
                                    if (fuelRemainder[idx] <= 0f) {
                                        fuelRemainder[idx] = 100f
                                    }
                                }
                            }

                            if (burning[idx]) {
                                val isRocketCombustion = mat == MaterialType.HYDROX || (hasAdjacentOxidizer && mat.isRocketPropellant)
                                val rateMultiplier = if (isRocketCombustion) 3.0f else 1.0f
                                val consumed = mat.burnRatePerTick * rateMultiplier
                                val rem = (if (fuelRemainder[idx] > 0f) fuelRemainder[idx] else 100f) - consumed
                                fuelRemainder[idx] = rem
                                life[idx] = rem.toInt().coerceIn(0, 100).toByte()

                                temps[idx] = min(mat.combustionTempC, temp + (mat.combustionTempC - temp) * 0.14f)

                                // Emit flames into EMPTY cell above (and turbulent tongues) without destroying the fuel immediately
                                if (y > 0) {
                                    val aboveIdx = idx - w
                                    val aboveMat = MaterialType.fromId(types[aboveIdx])
                                    if (aboveMat == MaterialType.EMPTY || (aboveMat == MaterialType.FIRE && rng.nextFloat() < 0.2f)) {
                                        if (isRocketCombustion) {
                                            igniteToPlume(aboveIdx, mat.combustionTempC)
                                        } else if (rng.nextFloat() < 0.56f) {
                                            types[aboveIdx] = MaterialType.FIRE.id
                                            temps[aboveIdx] = mat.combustionTempC * 0.78f
                                            life[aboveIdx] = rng.nextInt(16, 32).toByte()
                                            flameStyle[aboveIdx] = mat.flameColorStyle
                                            vx[aboveIdx] = (rng.nextFloat() - 0.5f) * 0.65f
                                            vy[aboveIdx] = -0.8f
                                        } else if (mat.producesSmoke && rng.nextFloat() < 0.16f) {
                                            types[aboveIdx] = MaterialType.SMOKE.id
                                            temps[aboveIdx] = 220f
                                            life[aboveIdx] = rng.nextInt(32, 65).toByte()
                                        }
                                    } else if (!isRocketCombustion && rng.nextFloat() < 0.22f) {
                                        val diagX = (x + if (rng.nextBoolean()) 1 else -1).coerceIn(0, w - 1)
                                        val diagIdx = (y - 1) * w + diagX
                                        if (types[diagIdx] == MaterialType.EMPTY.id) {
                                            types[diagIdx] = MaterialType.FIRE.id
                                            temps[diagIdx] = mat.combustionTempC * 0.72f
                                            life[diagIdx] = rng.nextInt(14, 28).toByte()
                                            flameStyle[diagIdx] = mat.flameColorStyle
                                            vx[diagIdx] = (rng.nextFloat() - 0.5f) * 0.75f
                                            vy[diagIdx] = -0.7f
                                        }
                                    }
                                }

                                if (rem <= 0f) {
                                    burning[idx] = false
                                    fuelRemainder[idx] = 0f
                                    if (isRocketCombustion) {
                                        igniteToPlume(idx, mat.combustionTempC)
                                    } else if (mat.producesSmoke && rng.nextFloat() < 0.35f) {
                                        types[idx] = MaterialType.SMOKE.id
                                        temps[idx] = 240f
                                        life[idx] = rng.nextInt(30, 55).toByte()
                                    } else {
                                        types[idx] = MaterialType.FIRE.id
                                        temps[idx] = mat.combustionTempC * 0.7f
                                        life[idx] = rng.nextInt(10, 18).toByte()
                                        flameStyle[idx] = mat.flameColorStyle
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun igniteToPlume(idx: Int, peakTemp: Float) {
        types[idx] = MaterialType.ROCKET_PLUME.id
        temps[idx] = peakTemp
        life[idx] = rng.nextInt(10, 22).toByte()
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

        // Determine scan order along dominant gravity axis so fluid flows smoothly in any phone orientation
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

                if (mat.phase == PhaseState.LIQUID) {
                    moveLiquid2DGravity(x, y, idx, mat, gx, gy)
                } else if (mat == MaterialType.FIRE || mat == MaterialType.ROCKET_PLUME) {
                    moveFlame2D(x, y, idx, mat, gx, gy)
                } else if (mat.phase == PhaseState.GAS) {
                    // Gases rise opposite to gravity vector (except dense CryoMist)
                    val sign = if (mat == MaterialType.CRYO_MIST) 1 else -1
                    val gasDx = if (gx.isFinite()) (gx * sign).roundToInt().coerceIn(-1, 1) else 0
                    val gasDy = if (gy.isFinite()) (gy * sign).roundToInt().coerceIn(-1, 1) else sign
                    moveGas2D(x, y, idx, gasDx, if (gasDx == 0 && gasDy == 0) sign else gasDy)
                }
            }
        }
    }

    private fun moveLiquid2DGravity(
        x: Int,
        y: Int,
        idx: Int,
        mat: MaterialType,
        gx: Float,
        gy: Float
    ) {
        val viscDamp = (1.0f - (mat.viscosity - 1) * 0.075f).coerceIn(0.25f, 1.0f)
        vx[idx] = (vx[idx] + gx * 0.42f * viscDamp).coerceIn(-3.5f, 3.5f)
        vy[idx] = (vy[idx] + gy * 0.42f * viscDamp).coerceIn(-3.5f, 3.5f)

        var curX = x
        var curY = y
        var curIdx = idx
        var moved = false

        // 1. Move along gravity vector (supports vertical, diagonal, and sideways phone rotation!)
        val stepsY = abs(vy[curIdx]).toInt().coerceIn(0, 3)
        val stepsX = abs(vx[curIdx]).toInt().coerceIn(0, 3)
        val dirY = if (vy[curIdx] > 0.15f) 1 else if (vy[curIdx] < -0.15f) -1 else 0
        val dirX = if (vx[curIdx] > 0.15f) 1 else if (vx[curIdx] < -0.15f) -1 else 0

        val totalSteps = max(1, max(stepsY, stepsX))
        for (s in 1..totalSteps) {
            val nx = (curX + if (abs(vx[curIdx]) >= 0.45f) dirX else 0)
            val ny = (curY + if (abs(vy[curIdx]) >= 0.45f) dirY else 0)
            if (nx == curX && ny == curY) break
            if (nx !in 0 until width || ny !in 0 until height) {
                // Impact against chamber floor / wall -> splat outward along surface!
                val impactSpeed = abs(vx[curIdx]) + abs(vy[curIdx])
                if (ny !in 0 until height) {
                    val push = if (rng.nextBoolean()) 1 else -1
                    vx[curIdx] = (vx[curIdx] + push * impactSpeed * 0.52f * viscDamp).coerceIn(-3.5f, 3.5f)
                    vy[curIdx] = if (impactSpeed > 2.2f) -impactSpeed * 0.14f else 0f
                } else {
                    val push = if (rng.nextBoolean()) 1 else -1
                    vy[curIdx] = (vy[curIdx] + push * impactSpeed * 0.52f * viscDamp).coerceIn(-3.5f, 3.5f)
                    vx[curIdx] = -vx[curIdx] * 0.25f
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
                val nextMat = MaterialType.fromId(types[nextIdx])
                val isFreeFallingPeer = nextMat.phase == PhaseState.LIQUID && (
                    (abs(gy) >= abs(gx) && abs(vy[nextIdx]) > 0.65f) ||
                    (abs(gx) > abs(gy) && abs(vx[nextIdx]) > 0.65f)
                )
                if (!isFreeFallingPeer) {
                    // Real impact on solid ground or settled liquid pool -> convert momentum into splash & slosh!
                    val impactSpeed = abs(vx[curIdx]) + abs(vy[curIdx])
                    if (abs(gy) >= abs(gx)) {
                        val push = if (rng.nextBoolean()) 1 else -1
                        vx[curIdx] = (vx[curIdx] + push * impactSpeed * 0.46f * viscDamp).coerceIn(-3.5f, 3.5f)
                        vy[curIdx] *= 0.2f
                    } else {
                        val push = if (rng.nextBoolean()) 1 else -1
                        vy[curIdx] = (vy[curIdx] + push * impactSpeed * 0.46f * viscDamp).coerceIn(-3.5f, 3.5f)
                        vx[curIdx] *= 0.2f
                    }
                } else {
                    // Stay cohesive in the falling stream by syncing velocity gently
                    vy[curIdx] = (vy[curIdx] * 0.7f + vy[nextIdx] * 0.3f).coerceIn(-3.5f, 3.5f)
                    vx[curIdx] *= 0.85f
                }
                break
            }
        }

        if (moved) return

        // Check whether this liquid cell is supported on a floor/wall/settled pool (not falling through air!)
        val isSupported = if (abs(gy) >= abs(gx)) {
            val downY = curY + if (gy >= 0f) 1 else -1
            if (downY !in 0 until height) {
                true
            } else {
                val belowIdx = downY * width + curX
                val belowMat = MaterialType.fromId(types[belowIdx])
                belowMat.phase == PhaseState.SOLID || (belowMat.phase == PhaseState.LIQUID && abs(vy[belowIdx]) < 0.75f)
            }
        } else {
            val sideX = curX + if (gx >= 0f) 1 else -1
            if (sideX !in 0 until width) {
                true
            } else {
                val sideIdx = curY * width + sideX
                val sideMat = MaterialType.fromId(types[sideIdx])
                sideMat.phase == PhaseState.SOLID || (sideMat.phase == PhaseState.LIQUID && abs(vx[sideIdx]) < 0.75f)
            }
        }

        // 2. Diagonal slide along gravity (only slide off solid/liquid mounds or when already supported so falling drops don't spray in air)
        if (isSupported) {
            val primaryDx = if (abs(gx) > 0.3f) (if (gx > 0f) 1 else -1) else (if (vx[curIdx] >= 0f) 1 else -1)
            val primaryDy = if (abs(gy) > 0.3f) (if (gy > 0f) 1 else -1) else (if (vy[curIdx] >= 0f) 1 else -1)

            val candidates = if (abs(gy) >= abs(gx)) {
                listOf(primaryDx to primaryDy, -primaryDx to primaryDy)
            } else {
                listOf(primaryDx to primaryDy, primaryDx to -primaryDy)
            }
            for ((dx, dy) in candidates) {
                val nx = curX + dx
                val ny = curY + dy
                if (nx in 0 until width && ny in 0 until height) {
                    val diagIdx = ny * width + nx
                    if (canDisplaceLiquid(mat, diagIdx)) {
                        vx[curIdx] = (vx[curIdx] + dx * 0.35f * viscDamp).coerceIn(-3.2f, 3.2f)
                        vy[curIdx] = (vy[curIdx] + dy * 0.35f * viscDamp).coerceIn(-3.2f, 3.2f)
                        swapCells(curIdx, diagIdx)
                        return
                    }
                }
            }
        }

        // 3. Hydrostatic leveling orthogonal to dominant gravity axis (ONLY when supported on floor/pool!)
        if (!isSupported) return

        val maxScan = when (mat.viscosity) {
            1 -> 18
            2 -> 14
            3 -> 10
            4, 5 -> 6
            else -> 3
        }
        if (abs(gy) >= abs(gx)) {
            val scanDir = if (abs(vx[curIdx]) > 0.15f) (if (vx[curIdx] > 0f) 1 else -1) else (if (rng.nextBoolean()) 1 else -1)
            val downStep = if (gy >= 0f) 1 else -1
            for (d in 1..maxScan) {
                val tx = curX + scanDir * d
                if (tx !in 0 until width) break
                val checkIdx = curY * width + tx
                val checkMat = MaterialType.fromId(types[checkIdx])
                if (checkMat == MaterialType.EMPTY || checkMat.phase == PhaseState.GAS) {
                    if (d == 1) {
                        vx[curIdx] = (vx[curIdx] + scanDir * 0.25f * viscDamp).coerceIn(-3.0f, 3.0f)
                        swapCells(curIdx, checkIdx)
                    }
                    return
                } else if (checkMat.phase == PhaseState.SOLID) {
                    break
                } else if (checkMat.phase == PhaseState.LIQUID && (curY + downStep) in 0 until height) {
                    val dropIdx = (curY + downStep) * width + tx
                    if (canDisplaceLiquid(mat, dropIdx)) {
                        vx[curIdx] = (vx[curIdx] + scanDir * 0.25f * viscDamp).coerceIn(-3.0f, 3.0f)
                        swapCells(curIdx, dropIdx)
                        return
                    }
                }
            }
        } else {
            // Sideways gravity (landscape tilt!): level vertically along the side wall!
            val scanDir = if (abs(vy[curIdx]) > 0.15f) (if (vy[curIdx] > 0f) 1 else -1) else (if (rng.nextBoolean()) 1 else -1)
            val sideStep = if (gx >= 0f) 1 else -1
            for (d in 1..maxScan) {
                val ty = curY + scanDir * d
                if (ty !in 0 until height) break
                val checkIdx = ty * width + curX
                val checkMat = MaterialType.fromId(types[checkIdx])
                if (checkMat == MaterialType.EMPTY || checkMat.phase == PhaseState.GAS) {
                    if (d == 1) {
                        vy[curIdx] = (vy[curIdx] + scanDir * 0.25f * viscDamp).coerceIn(-3.0f, 3.0f)
                        swapCells(curIdx, checkIdx)
                    }
                    return
                } else if (checkMat.phase == PhaseState.SOLID) {
                    break
                } else if (checkMat.phase == PhaseState.LIQUID && (curX + sideStep) in 0 until width) {
                    val dropIdx = ty * width + (curX + sideStep)
                    if (canDisplaceLiquid(mat, dropIdx)) {
                        vy[curIdx] = (vy[curIdx] + scanDir * 0.25f * viscDamp).coerceIn(-3.0f, 3.0f)
                        swapCells(curIdx, dropIdx)
                        return
                    }
                }
            }
        }
    }

    /**
     * Heavy miscible liquid mixing (2-cell turbulent eddy swaps + thermal convection buoyancy)
     * and surface wave sloshing.
     */
    private fun stepWavePropagationAndHeavyMixing() {
        val w = width
        val h = height

        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val idx = row + x
                val mat = MaterialType.fromId(types[idx])
                if (mat.phase != PhaseState.LIQUID) continue

                // Thermal convection buoyancy inside heated liquids (hot bottom fluid rises into cooler same/miscible fluid)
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
                val downOff = if (abs(gravityY) >= abs(gravityX)) (if (gravityY >= 0f) w else -w) else (if (gravityX >= 0f) 1 else -1)
                val belowIdx = idx + downOff
                val belowMat = MaterialType.fromId(types[belowIdx])
                val isAirborneDroplet = belowMat == MaterialType.EMPTY || belowMat.phase == PhaseState.GAS ||
                    (belowMat.phase == PhaseState.LIQUID && (abs(vx[belowIdx]) + abs(vy[belowIdx])) > 0.85f)
                if (isAirborneDroplet) {
                    if (abs(gravityY) >= abs(gravityX)) vx[idx] *= 0.85f else vy[idx] *= 0.85f
                    continue
                }

                // Heavy eddy mixing between miscible liquids (1-cell and 2-cell swirl!)
                val reach = if (abs(vx[idx]) + abs(vy[idx]) > 0.35f) 2 else 1
                val dx = rng.nextInt(-reach, reach + 1)
                val dy = rng.nextInt(-reach, reach + 1)
                if (dx != 0 || dy != 0) {
                    val nIdx = (y + dy) * w + (x + dx)
                    val nMat = MaterialType.fromId(types[nIdx])
                    if (mat.isMiscibleWith(nMat)) {
                        val motion = abs(vx[idx]) + abs(vy[idx]) + abs(vx[nIdx]) + abs(vy[nIdx])
                        val viscFactor = ((mat.viscosity + nMat.viscosity) * 0.5f).coerceAtLeast(1f)
                        val mixChance = (0.18f + motion * 0.30f) / viscFactor
                        if (rng.nextFloat() < mixChance) {
                            swapCells(idx, nIdx)
                            // Transfer slight curl swirl momentum
                            val tmpVx = vx[idx]
                            vx[idx] = vx[idx] * 0.7f + vx[nIdx] * 0.3f
                            vx[nIdx] = vx[nIdx] * 0.7f + tmpVx * 0.3f
                            continue
                        }
                    }
                }

                // Surface wave slosh
                if (types[idx - w] == MaterialType.EMPTY.id) {
                    val leftFull = types[idx - 1] != MaterialType.EMPTY.id && types[idx - 1 - w] != MaterialType.EMPTY.id
                    val rightFull = types[idx + 1] != MaterialType.EMPTY.id && types[idx + 1 - w] != MaterialType.EMPTY.id
                    if (leftFull && !rightFull) {
                        vx[idx] = (vx[idx] + 0.38f).coerceIn(-3.2f, 3.2f)
                    } else if (rightFull && !leftFull) {
                        vx[idx] = (vx[idx] - 0.38f).coerceIn(-3.2f, 3.2f)
                    }
                }

                val damp = (0.94f - mat.viscosity * 0.018f).coerceIn(0.62f, 0.94f)
                vx[idx] *= damp
                vy[idx] *= damp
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

        // Turbulent curl & flame tongue flicker
        val curlJitter = (rng.nextFloat() - 0.5f) * 0.75f
        vx[idx] = (vx[idx] * 0.72f + curlJitter + riseX * 0.25f).coerceIn(-1.4f, 1.4f)
        val driftX = if (abs(vx[idx]) > 0.35f) (if (vx[idx] > 0f) 1 else -1) else (rng.nextInt(-1, 2))
        val targetX = (x + if (rng.nextFloat() < 0.65f) driftX else riseX).coerceIn(0, width - 1)
        val jump = if (mat == MaterialType.ROCKET_PLUME || (life[idx].toInt() > 24 && rng.nextFloat() < 0.35f)) 2 else 1
        val targetY = (y + stepY * jump).coerceIn(0, height - 1)

        val targetIdx = targetY * width + targetX
        val targetMat = MaterialType.fromId(types[targetIdx])
        if (targetMat == MaterialType.EMPTY || targetMat == MaterialType.SMOKE) {
            swapCells(idx, targetIdx)
            return
        }

        // Fall back to 1-cell buoyant rise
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
        if (target == MaterialType.EMPTY || target.phase == PhaseState.GAS) return true
        if (target.phase == PhaseState.LIQUID) {
            if (!mover.isMiscibleWith(target) && mover.density > target.density + 0.02f) {
                return stampedTick[targetIdx] != tickCounter && rng.nextFloat() < 0.58f
            }
            if (mover.isMiscibleWith(target) && mover.density > target.density + 0.05f) {
                return stampedTick[targetIdx] != tickCounter && rng.nextFloat() < 0.28f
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
        val tBurn = burning[a]
        val tFlame = flameStyle[a]
        val tRem = fuelRemainder[a]

        types[a] = types[b]
        temps[a] = temps[b]
        life[a] = life[b]
        vx[a] = vx[b]
        vy[a] = vy[b]
        burning[a] = burning[b]
        flameStyle[a] = flameStyle[b]
        fuelRemainder[a] = fuelRemainder[b]

        types[b] = tType
        temps[b] = tTemp
        life[b] = tLife
        vx[b] = tVx
        vy[b] = tVy
        burning[b] = tBurn
        flameStyle[b] = tFlame
        fuelRemainder[b] = tRem

        stampedTick[a] = tickCounter
        stampedTick[b] = tickCounter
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
        val rx = x * RENDER_SCALE + 1
        val ry = y * RENDER_SCALE + 1
        return pixelBuffer[ry * renderWidth + rx]
    }

    /**
     * Pure #000000 black background (no grid patterns!), 3x sub-pixel rounded fluid contours,
     * concave wave meniscus fillets, smooth liquid color blending, specular highlights,
     * and fuel-matched ember bloom around fire/lava.
     */
    fun renderPixels() {
        val isThermal = thermalVision
        val w = width
        val h = height
        val rw = renderWidth

        // Pass 1: Compute rich per-cell base colors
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

        // Pass 2: 3x3 sub-pixel smooth contour & meniscus upscaling
        for (y in 0 until h) {
            val row = y * w
            val outYBase = y * 3
            for (x in 0 until w) {
                val i = row + x
                val mat = MaterialType.fromId(types[i])
                val baseColor = cellColorBuffer[i]
                val outXBase = x * 3

                if (isThermal) {
                    writeSolid3x3(outXBase, outYBase, rw, baseColor)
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
                        renderEmptySubPixels(
                            outXBase = outXBase,
                            outYBase = outYBase,
                            rw = rw,
                            upIdx = upIdx,
                            downIdx = downIdx,
                            leftIdx = leftIdx,
                            rightIdx = rightIdx,
                            upMat = upMat,
                            downMat = downMat,
                            leftMat = leftMat,
                            rightMat = rightMat,
                            glowColor = baseColor
                        )
                    }
                    mat.phase == PhaseState.LIQUID -> {
                        renderLiquidSubPixels(
                            outXBase = outXBase,
                            outYBase = outYBase,
                            rw = rw,
                            mat = mat,
                            c = baseColor,
                            upIdx = upIdx,
                            downIdx = downIdx,
                            leftIdx = leftIdx,
                            rightIdx = rightIdx,
                            upMat = upMat,
                            downMat = downMat,
                            leftMat = leftMat,
                            rightMat = rightMat
                        )
                    }
                    mat.phase == PhaseState.GAS -> {
                        renderGasOrFlameSubPixels(
                            outXBase = outXBase,
                            outYBase = outYBase,
                            rw = rw,
                            c = baseColor,
                            isFlame = (mat == MaterialType.FIRE || mat == MaterialType.ROCKET_PLUME),
                            upMat = upMat,
                            downMat = downMat,
                            leftMat = leftMat,
                            rightMat = rightMat
                        )
                    }
                    else -> {
                        // Crisp architectural solid with subtle top/left exposed bevel
                        val topCol = if (upMat == MaterialType.EMPTY) lerpColor(baseColor, mat.accentColor, 0.25f) else baseColor
                        val o0 = outYBase * rw + outXBase
                        val o1 = o0 + rw
                        val o2 = o1 + rw
                        pixelBuffer[o0] = topCol
                        pixelBuffer[o0 + 1] = topCol
                        pixelBuffer[o0 + 2] = topCol
                        pixelBuffer[o1] = baseColor
                        pixelBuffer[o1 + 1] = baseColor
                        pixelBuffer[o1 + 2] = baseColor
                        pixelBuffer[o2] = baseColor
                        pixelBuffer[o2 + 1] = baseColor
                        pixelBuffer[o2 + 2] = baseColor
                    }
                }
            }
        }
    }

    private fun writeSolid3x3(outXBase: Int, outYBase: Int, rw: Int, color: Int) {
        val o0 = outYBase * rw + outXBase
        val o1 = o0 + rw
        val o2 = o1 + rw
        pixelBuffer[o0] = color; pixelBuffer[o0 + 1] = color; pixelBuffer[o0 + 2] = color
        pixelBuffer[o1] = color; pixelBuffer[o1 + 1] = color; pixelBuffer[o1 + 2] = color
        pixelBuffer[o2] = color; pixelBuffer[o2 + 1] = color; pixelBuffer[o2 + 2] = color
    }

    private fun renderEmptySubPixels(
        outXBase: Int,
        outYBase: Int,
        rw: Int,
        upIdx: Int,
        downIdx: Int,
        leftIdx: Int,
        rightIdx: Int,
        upMat: MaterialType,
        downMat: MaterialType,
        leftMat: MaterialType,
        rightMat: MaterialType,
        glowColor: Int
    ) {
        val black = 0xFF000000.toInt()
        val hasGlow = glowColor != black
        val softGlow = if (hasGlow) lerpColor(black, glowColor, 0.45f) else black

        var c00 = if (hasGlow && (upMat == MaterialType.FIRE || leftMat == MaterialType.FIRE || upMat == MaterialType.LAVA || leftMat == MaterialType.LAVA)) softGlow else black
        var c10 = if (hasGlow && (upMat == MaterialType.FIRE || upMat == MaterialType.LAVA || upMat == MaterialType.ROCKET_PLUME)) glowColor else softGlow
        var c20 = if (hasGlow && (upMat == MaterialType.FIRE || rightMat == MaterialType.FIRE || upMat == MaterialType.LAVA || rightMat == MaterialType.LAVA)) softGlow else black
        var c01 = if (hasGlow && (leftMat == MaterialType.FIRE || leftMat == MaterialType.LAVA || leftMat == MaterialType.ROCKET_PLUME)) glowColor else softGlow
        val c11 = softGlow
        var c21 = if (hasGlow && (rightMat == MaterialType.FIRE || rightMat == MaterialType.LAVA || rightMat == MaterialType.ROCKET_PLUME)) glowColor else softGlow
        var c02 = if (hasGlow && (downMat == MaterialType.FIRE || leftMat == MaterialType.FIRE || downMat == MaterialType.LAVA || leftMat == MaterialType.LAVA)) glowColor else softGlow
        var c12 = if (hasGlow && (downMat == MaterialType.FIRE || downMat == MaterialType.LAVA || downMat == MaterialType.ROCKET_PLUME)) glowColor else softGlow
        var c22 = if (hasGlow && (downMat == MaterialType.FIRE || rightMat == MaterialType.FIRE || downMat == MaterialType.LAVA || rightMat == MaterialType.LAVA)) glowColor else softGlow

        if (!hasGlow) {
            c10 = black; c01 = black; c21 = black; c02 = black; c12 = black; c22 = black
        }

        // Smooth concave meniscus fillets where 2 neighboring liquids meet at a 90° wave stair-step!
        val upLiq = upMat.phase == PhaseState.LIQUID
        val downLiq = downMat.phase == PhaseState.LIQUID
        val leftLiq = leftMat.phase == PhaseState.LIQUID
        val rightLiq = rightMat.phase == PhaseState.LIQUID

        if (upLiq && leftLiq && upIdx >= 0 && leftIdx >= 0) {
            val fillet = lerpColor(cellColorBuffer[upIdx], cellColorBuffer[leftIdx], 0.5f)
            c00 = lerpColor(c00, fillet, 0.72f)
            c10 = lerpColor(c10, fillet, 0.22f)
            c01 = lerpColor(c01, fillet, 0.22f)
        }
        if (upLiq && rightLiq && upIdx >= 0 && rightIdx >= 0) {
            val fillet = lerpColor(cellColorBuffer[upIdx], cellColorBuffer[rightIdx], 0.5f)
            c20 = lerpColor(c20, fillet, 0.72f)
            c10 = lerpColor(c10, fillet, 0.22f)
            c21 = lerpColor(c21, fillet, 0.22f)
        }
        if (downLiq && leftLiq && downIdx >= 0 && leftIdx >= 0) {
            val fillet = lerpColor(cellColorBuffer[downIdx], cellColorBuffer[leftIdx], 0.5f)
            c02 = lerpColor(c02, fillet, 0.74f)
            c01 = lerpColor(c01, fillet, 0.24f)
            c12 = lerpColor(c12, fillet, 0.24f)
        }
        if (downLiq && rightLiq && downIdx >= 0 && rightIdx >= 0) {
            val fillet = lerpColor(cellColorBuffer[downIdx], cellColorBuffer[rightIdx], 0.5f)
            c22 = lerpColor(c22, fillet, 0.74f)
            c21 = lerpColor(c21, fillet, 0.24f)
            c12 = lerpColor(c12, fillet, 0.24f)
        }

        // Subtle anti-aliased surface soften right above a flat liquid pool
        if (downLiq && !leftLiq && !rightLiq && downIdx >= 0) {
            val surf = lerpColor(black, cellColorBuffer[downIdx], 0.14f)
            c02 = surf; c12 = surf; c22 = surf
        }

        val o0 = outYBase * rw + outXBase
        val o1 = o0 + rw
        val o2 = o1 + rw
        pixelBuffer[o0] = c00; pixelBuffer[o0 + 1] = c10; pixelBuffer[o0 + 2] = c20
        pixelBuffer[o1] = c01; pixelBuffer[o1 + 1] = c11; pixelBuffer[o1 + 2] = c21
        pixelBuffer[o2] = c02; pixelBuffer[o2 + 1] = c12; pixelBuffer[o2 + 2] = c22
    }

    private fun renderLiquidSubPixels(
        outXBase: Int,
        outYBase: Int,
        rw: Int,
        mat: MaterialType,
        c: Int,
        upIdx: Int,
        downIdx: Int,
        leftIdx: Int,
        rightIdx: Int,
        upMat: MaterialType,
        downMat: MaterialType,
        leftMat: MaterialType,
        rightMat: MaterialType
    ) {
        val black = 0xFF000000.toInt()
        val hasTop = upMat.phase == PhaseState.LIQUID || upMat.phase == PhaseState.SOLID
        val hasBottom = downMat.phase == PhaseState.LIQUID || downMat.phase == PhaseState.SOLID
        val hasLeft = leftMat.phase == PhaseState.LIQUID || leftMat.phase == PhaseState.SOLID
        val hasRight = rightMat.phase == PhaseState.LIQUID || rightMat.phase == PhaseState.SOLID

        var c00 = c; var c10 = c; var c20 = c
        var c01 = c; val c11 = c; var c21 = c
        var c02 = c; var c12 = c; var c22 = c

        // Blend internal edges gently with neighboring liquid cells to erase grid lines
        if (upMat.phase == PhaseState.LIQUID && upIdx >= 0) {
            val blend = lerpColor(c, cellColorBuffer[upIdx], 0.35f)
            c00 = blend; c10 = blend; c20 = blend
        }
        if (downMat.phase == PhaseState.LIQUID && downIdx >= 0) {
            val blend = lerpColor(c, cellColorBuffer[downIdx], 0.35f)
            c02 = blend; c12 = blend; c22 = blend
        }
        if (leftMat.phase == PhaseState.LIQUID && leftIdx >= 0) {
            val blend = lerpColor(c, cellColorBuffer[leftIdx], 0.35f)
            c00 = lerpColor(c00, blend, 0.5f); c01 = blend; c02 = lerpColor(c02, blend, 0.5f)
        }
        if (rightMat.phase == PhaseState.LIQUID && rightIdx >= 0) {
            val blend = lerpColor(c, cellColorBuffer[rightIdx], 0.35f)
            c20 = lerpColor(c20, blend, 0.5f); c21 = blend; c22 = lerpColor(c22, blend, 0.5f)
        }

        // Specular surface highlight on exposed liquid top
        if (!hasTop) {
            val shine = lerpColor(c, mat.accentColor, 0.38f)
            c00 = shine; c10 = shine; c20 = shine
        }

        // Round off exposed outer corners so droplets & wave crests are smooth curves, never boxy squares!
        if (!hasTop && !hasLeft) c00 = lerpColor(black, c00, 0.14f)
        if (!hasTop && !hasRight) c20 = lerpColor(black, c20, 0.14f)
        if (!hasBottom && !hasLeft) c02 = lerpColor(black, c02, 0.14f)
        if (!hasBottom && !hasRight) c22 = lerpColor(black, c22, 0.14f)

        // Taper isolated 1-cell falling beads into sleek round drops
        if (!hasTop && !hasBottom && !hasLeft && !hasRight) {
            c00 = black; c20 = black; c02 = black; c22 = black
            c10 = lerpColor(black, c10, 0.72f)
            c01 = lerpColor(black, c01, 0.72f)
            c21 = lerpColor(black, c21, 0.72f)
            c12 = lerpColor(black, c12, 0.72f)
        } else if (!hasLeft && !hasRight) {
            // Sleek narrow stream side feathering
            c01 = lerpColor(black, c01, 0.85f)
            c21 = lerpColor(black, c21, 0.85f)
        }

        val o0 = outYBase * rw + outXBase
        val o1 = o0 + rw
        val o2 = o1 + rw
        pixelBuffer[o0] = c00; pixelBuffer[o0 + 1] = c10; pixelBuffer[o0 + 2] = c20
        pixelBuffer[o1] = c01; pixelBuffer[o1 + 1] = c11; pixelBuffer[o1 + 2] = c21
        pixelBuffer[o2] = c02; pixelBuffer[o2 + 1] = c12; pixelBuffer[o2 + 2] = c22
    }

    private fun renderGasOrFlameSubPixels(
        outXBase: Int,
        outYBase: Int,
        rw: Int,
        c: Int,
        isFlame: Boolean,
        upMat: MaterialType,
        downMat: MaterialType,
        leftMat: MaterialType,
        rightMat: MaterialType
    ) {
        val black = 0xFF000000.toInt()
        val hasTop = upMat != MaterialType.EMPTY
        val hasBottom = downMat != MaterialType.EMPTY
        val hasLeft = leftMat != MaterialType.EMPTY
        val hasRight = rightMat != MaterialType.EMPTY

        val edgeAlpha = if (isFlame) 0.72f else 0.58f
        val cornerAlpha = if (isFlame) 0.24f else 0.15f

        val c00 = if (!hasTop && !hasLeft) lerpColor(black, c, cornerAlpha) else if (!hasTop || !hasLeft) lerpColor(black, c, edgeAlpha) else c
        val c10 = if (!hasTop) lerpColor(black, c, edgeAlpha) else c
        val c20 = if (!hasTop && !hasRight) lerpColor(black, c, cornerAlpha) else if (!hasTop || !hasRight) lerpColor(black, c, edgeAlpha) else c
        val c01 = if (!hasLeft) lerpColor(black, c, edgeAlpha) else c
        val c11 = c
        val c21 = if (!hasRight) lerpColor(black, c, edgeAlpha) else c
        val c02 = if (!hasBottom && !hasLeft) lerpColor(black, c, cornerAlpha) else if (!hasBottom || !hasLeft) lerpColor(black, c, edgeAlpha) else c
        val c12 = if (!hasBottom) lerpColor(black, c, edgeAlpha) else c
        val c22 = if (!hasBottom && !hasRight) lerpColor(black, c, cornerAlpha) else if (!hasBottom || !hasRight) lerpColor(black, c, edgeAlpha) else c

        val o0 = outYBase * rw + outXBase
        val o1 = o0 + rw
        val o2 = o1 + rw
        pixelBuffer[o0] = c00; pixelBuffer[o0 + 1] = c10; pixelBuffer[o0 + 2] = c20
        pixelBuffer[o1] = c01; pixelBuffer[o1 + 1] = c11; pixelBuffer[o1 + 2] = c21
        pixelBuffer[o2] = c02; pixelBuffer[o2 + 1] = c12; pixelBuffer[o2 + 2] = c22
    }

    private fun renderMaterialArgb(mat: MaterialType, x: Int, y: Int, idx: Int): Int {
        if (mat == MaterialType.EMPTY) {
            // Pure #000000 black background — subtle fuel-matched ember bloom ONLY immediately next to Fire/Lava/Plume
            val neighborOffsets = intArrayOf(width, -1, 1, -width)
            for (offset in neighborOffsets) {
                val nIdx = idx + offset
                if (nIdx !in 0 until size) continue
                val nMat = MaterialType.fromId(types[nIdx])
                if (nMat == MaterialType.FIRE) {
                    val isDirectAbove = offset == width
                    return when (flameStyle[nIdx].toInt()) {
                        1 -> if (isDirectAbove) 0xFF061E34.toInt() else 0xFF03101D.toInt() // Methanol pale-blue glow
                        2 -> if (isDirectAbove) 0xFF210726.toInt() else 0xFF120315.toInt() // Hydrazine magenta glow
                        3 -> if (isDirectAbove) 0xFF062130.toInt() else 0xFF03121B.toInt() // Hydrox cyan-white glow
                        5 -> if (isDirectAbove) 0xFF082032.toInt() else 0xFF04111D.toInt() // Ethanol/Propane sapphire glow
                        6 -> if (isDirectAbove) 0xFF241B03.toInt() else 0xFF140E02.toInt() // Nitromethane yellow-white glow
                        else -> if (isDirectAbove) 0xFF210A02.toInt() else 0xFF120501.toInt() // Amber/Crimson glow
                    }
                } else if (nMat == MaterialType.LAVA) {
                    return if (offset == width) 0xFF1C0802.toInt() else 0xFF100401.toInt()
                } else if (nMat == MaterialType.ROCKET_PLUME) {
                    return if (offset == width) 0xFF061E2C.toInt() else 0xFF031019.toInt()
                }
            }
            return 0xFF000000.toInt()
        }

        val temp = temps[idx]

        if (mat == MaterialType.FIRE) {
            val ttl = (life[idx].toInt().coerceIn(0, 40) / 40f)
            return when (flameStyle[idx].toInt()) {
                1 -> renderThreeStopFlame(0xFF1E3A8A.toInt(), 0xFF38BDF8.toInt(), 0xFFF0F9FF.toInt(), ttl) // Methanol: cobalt -> sky -> ice-white
                2 -> renderThreeStopFlame(0xFF701A75.toInt(), 0xFFE879F9.toInt(), 0xFFFEF08A.toInt(), ttl) // Hydrazine: plum -> magenta -> gold-white
                3 -> renderThreeStopFlame(0xFF0284C7.toInt(), 0xFF67E8F9.toInt(), 0xFFFFFFFF.toInt(), ttl) // Hydrox: cyan -> bright aqua -> white
                4 -> renderThreeStopFlame(0xFF7F1D1D.toInt(), 0xFFEA580C.toInt(), 0xFFFDBA74.toInt(), ttl) // Crude/Diesel/Napalm: crimson -> orange -> peach
                5 -> renderThreeStopFlame(0xFF1D4ED8.toInt(), 0xFF22D3EE.toInt(), 0xFFFDE047.toInt(), ttl) // Ethanol/Propane: sapphire -> cyan -> gold
                6 -> renderThreeStopFlame(0xFFD97706.toInt(), 0xFFFACC15.toInt(), 0xFFFFFFFF.toInt(), ttl) // Nitromethane: amber -> yellow -> blinding white
                else -> renderThreeStopFlame(0xFF991B1B.toInt(), 0xFFF97316.toInt(), 0xFFFEF9C3.toInt(), ttl) // Open Flame / Kerosene / Petrol
            }
        }

        if (mat == MaterialType.ROCKET_PLUME) {
            val ttl = life[idx].toInt().coerceIn(0, 22) / 22f
            return renderThreeStopFlame(0xFF0284C7.toInt(), 0xFF67E8F9.toInt(), 0xFFFFFFFF.toInt(), ttl)
        }

        if (mat.phase == PhaseState.LIQUID) {
            var color = mat.baseColor
            val aboveEmpty = y > 0 && (types[idx - width] == MaterialType.EMPTY.id || MaterialType.fromId(types[idx - width]).phase == PhaseState.GAS)

            // 4-neighbor miscible fluid color blend for smooth liquid mixing visuals
            var blendCount = 0
            var sumR = ((color shr 16) and 0xFF) * 2
            var sumG = ((color shr 8) and 0xFF) * 2
            var sumB = (color and 0xFF) * 2
            val dirs = intArrayOf(-1, 1, -width, width)
            for (d in dirs) {
                val nIdx = idx + d
                if (nIdx in 0 until size) {
                    val nMat = MaterialType.fromId(types[nIdx])
                    if (mat.isMiscibleWith(nMat)) {
                        val nc = nMat.baseColor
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

            // Wave shimmer & kinetic flow highlight
            val waveEnergy = (abs(vx[idx]) * 0.26f + abs(vy[idx]) * 0.18f).coerceIn(0f, 0.52f)
            if (waveEnergy > 0.04f) {
                color = lerpColor(color, mat.accentColor, waveEnergy)
            }

            // Thermal boil agitation shimmer inside hot liquids
            if (mat == MaterialType.WATER && temp > 72f) {
                val boilGlow = ((temp - 72f) / 30f).coerceIn(0f, 0.36f)
                if (((x + y + tickCounter) and 1) == 0) {
                    color = lerpColor(color, 0xFFE0F2FE.toInt(), boilGlow)
                }
            }

            // Glossy surface meniscus & shallow-vs-deep volumetric shading
            if (aboveEmpty) {
                color = lerpColor(color, mat.accentColor, 0.72f)
            } else if (y > 1 && (types[idx - 2 * width] == MaterialType.EMPTY.id || MaterialType.fromId(types[idx - 2 * width]).phase == PhaseState.GAS)) {
                color = lerpColor(color, mat.accentColor, 0.22f)
            } else if (y + 1 < height && types[idx + width] != MaterialType.EMPTY.id) {
                color = lerpColor(color, 0xFF000000.toInt(), 0.14f)
            }

            if (burning[idx]) {
                val glowColor = when (mat.flameColorStyle.toInt()) {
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

        val shimmer = ((x * 5 + y * 11) and 3) == 0
        var base = if (shimmer) mat.accentColor else mat.baseColor
        if ((mat == MaterialType.STEEL || mat == MaterialType.BASALT) && temp > 420f) {
            val glow = ((temp - 420f) / 850f).coerceIn(0f, 0.85f)
            base = lerpColor(base, 0xFFF97316.toInt(), glow)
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
}
