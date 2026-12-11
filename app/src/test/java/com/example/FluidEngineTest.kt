package com.example

import com.example.simulation.FluidEngine
import com.example.simulation.MaterialType
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidEngineTest {

    private fun countMaterial(engine: FluidEngine, mat: MaterialType): Int {
        var count = 0
        for (b in engine.types) {
            if (b == mat.id) count++
        }
        return count
    }

    @Test
    fun waterSinksBeneathKeroseneByDensityInVessel() {
        val engine = FluidEngine(width = 16, height = 24)
        for (y in 6..20) {
            engine.types[y * 16 + 5] = MaterialType.BASALT.id
            engine.types[y * 16 + 10] = MaterialType.BASALT.id
        }
        for (x in 5..10) {
            engine.types[20 * 16 + x] = MaterialType.BASALT.id
        }
        for (y in 15..19) {
            for (x in 6..9) {
                engine.types[y * 16 + x] = MaterialType.KEROSENE.id
                engine.temps[y * 16 + x] = MaterialType.KEROSENE.defaultTempC
            }
        }
        for (y in 10..14) {
            for (x in 6..9) {
                engine.types[y * 16 + x] = MaterialType.WATER.id
                engine.temps[y * 16 + x] = MaterialType.WATER.defaultTempC
            }
        }

        repeat(60) { engine.step() }

        var waterY = 0
        var waterCount = 0
        var keroY = 0
        var keroCount = 0
        for (y in 0 until engine.height) {
            for (x in 0 until engine.width) {
                val mat = MaterialType.fromId(engine.types[y * engine.width + x])
                if (mat == MaterialType.WATER) {
                    waterY += y
                    waterCount++
                } else if (mat == MaterialType.KEROSENE) {
                    keroY += y
                    keroCount++
                }
            }
        }
        assertTrue(waterCount > 0 && keroCount > 0)
        val avgWaterY = waterY.toFloat() / waterCount
        val avgKeroY = keroY.toFloat() / keroCount
        assertTrue("Water ($avgWaterY) should sink below Kerosene ($avgKeroY)", avgWaterY > avgKeroY)
    }

    @Test
    fun flamePaintedInsideWaterHeatsAndBoilsWater() {
        val engine = FluidEngine(width = 16, height = 24)
        for (y in 14..20) {
            for (x in 4..11) {
                engine.types[y * 16 + x] = MaterialType.WATER.id
                engine.temps[y * 16 + x] = 20f
            }
        }
        // Paint Flame directly inside the water pool
        engine.paintDisc(8, 17, 1, MaterialType.FIRE)
        engine.step()

        assertTrue(
            "Painting Flame inside Water should boil water into Steam",
            countMaterial(engine, MaterialType.STEAM) > 0
        )
    }

    @Test
    fun steamCondensesQuicklyBackToWater() {
        val engine = FluidEngine(width = 16, height = 24)
        engine.ambientTempC = 22f
        val idx = 3 * 16 + 8
        engine.types[idx] = MaterialType.STEAM.id
        engine.temps[idx] = 140f
        engine.life[idx] = 80

        // Should condense back to water within ~25-40 ticks (~1-2 seconds), NOT minutes!
        repeat(40) { engine.step() }

        assertTrue(
            "Steam should condense back to Water within a few seconds",
            countMaterial(engine, MaterialType.WATER) >= 1
        )
    }

    @Test
    fun rotatingGravityVectorMovesFluidsSideways() {
        val engine = FluidEngine(width = 16, height = 16)
        engine.paintDisc(8, 8, 1, MaterialType.WATER)
        // Tilt phone 90 degrees right: gravity points toward +X
        engine.gravityX = 1.0f
        engine.gravityY = 0.0f

        repeat(20) { engine.step() }

        var waterX = 0
        var waterCount = 0
        for (y in 0 until engine.height) {
            for (x in 0 until engine.width) {
                if (engine.types[y * engine.width + x] == MaterialType.WATER.id) {
                    waterX += x
                    waterCount++
                }
            }
        }
        assertTrue(waterCount > 0)
        val avgX = waterX.toFloat() / waterCount
        assertTrue("Water should flow toward right wall when phone tilts right (avgX=$avgX)", avgX > 11f)
    }

    @Test
    fun oilsBurnSlowlyTopDownAndDoNotVanishInstantly() {
        val engine = FluidEngine(width = 16, height = 24)
        for (y in 8..20) {
            engine.types[y * 16 + 5] = MaterialType.BASALT.id
            engine.types[y * 16 + 10] = MaterialType.BASALT.id
        }
        for (x in 5..10) {
            engine.types[20 * 16 + x] = MaterialType.BASALT.id
        }
        for (y in 14..19) {
            for (x in 6..9) {
                val idx = y * 16 + x
                engine.types[idx] = MaterialType.DIESEL.id
                engine.temps[idx] = MaterialType.DIESEL.defaultTempC
                engine.life[idx] = 100
            }
        }
        for (x in 6..9) {
            val fIdx = 13 * 16 + x
            engine.types[fIdx] = MaterialType.FIRE.id
            engine.temps[fIdx] = 900f
            engine.life[fIdx] = 30
        }

        repeat(35) { engine.step() }

        val remainingDiesel = countMaterial(engine, MaterialType.DIESEL)
        assertTrue(
            "Diesel should burn slowly top-to-bottom (remaining=$remainingDiesel)",
            remainingDiesel >= 18
        )
        for (x in 6..9) {
            assertTrue("Bottom submerged diesel should not burn without air", !engine.burning[19 * 16 + x])
        }
    }

    @Test
    fun miscibleOilsSwirlAndMixHeavily() {
        val engine = FluidEngine(width = 16, height = 24)
        for (y in 8..20) {
            engine.types[y * 16 + 4] = MaterialType.GLASS.id
            engine.types[y * 16 + 11] = MaterialType.GLASS.id
        }
        for (x in 4..11) {
            engine.types[20 * 16 + x] = MaterialType.GLASS.id
        }
        for (y in 14..19) {
            for (x in 5..7) {
                engine.types[y * 16 + x] = MaterialType.KEROSENE.id
                engine.temps[y * 16 + x] = 22f
                engine.vx[y * 16 + x] = 1.4f
            }
            for (x in 8..10) {
                engine.types[y * 16 + x] = MaterialType.PETROL.id
                engine.temps[y * 16 + x] = 22f
                engine.vx[y * 16 + x] = -1.4f
            }
        }

        repeat(35) { engine.step() }

        var keroOnRight = 0
        var petrolOnLeft = 0
        for (y in 14..19) {
            for (x in 8..10) {
                if (engine.types[y * 16 + x] == MaterialType.KEROSENE.id) keroOnRight++
            }
            for (x in 5..7) {
                if (engine.types[y * 16 + x] == MaterialType.PETROL.id) petrolOnLeft++
            }
        }
        assertTrue(
            "Miscible oils should mix heavily across the chamber (keroOnRight=$keroOnRight, petrolOnLeft=$petrolOnLeft)",
            keroOnRight > 0 && petrolOnLeft > 0
        )
    }

    @Test
    fun hypergolicHydrazineAndLoxIgniteOnContact() {
        val engine = FluidEngine(width = 16, height = 16)
        val hIdx = 8 * 16 + 7
        val loxIdx = 8 * 16 + 8
        engine.types[hIdx] = MaterialType.HYDRAZINE.id
        engine.temps[hIdx] = 22f
        engine.types[loxIdx] = MaterialType.LOX.id
        engine.temps[loxIdx] = -183f

        engine.step()
        assertTrue(
            "Hydrazine + LOX should hypergolically ignite into Rocket Plume",
            countMaterial(engine, MaterialType.ROCKET_PLUME) >= 1
        )
    }

    @Test
    fun thermalStabilityWithMercuryTorchAndSuperfluidHelium() {
        val engine = FluidEngine(width = 16, height = 16)
        engine.paintDisc(6, 8, 2, MaterialType.MERCURY)
        engine.paintDisc(9, 8, 1, MaterialType.TORCH)
        engine.paintDisc(4, 8, 1, MaterialType.STEEL)
        engine.paintDisc(6, 5, 1, MaterialType.SUPERFLUID_HE)

        repeat(400) { engine.step() }

        assertTrue("Average temp must remain finite", engine.averageTempC.isFinite())
        assertTrue("Max temp must remain finite", engine.maxTempC.isFinite())
        for (i in 0 until engine.size) {
            assertTrue("Cell temp $i must stay finite", engine.temps[i].isFinite())
        }
    }

    @Test
    fun paintLineReturnsExactAddedFluidPixelCountWithoutDoubleCounting() {
        val engine = FluidEngine(width = 24, height = 24)
        val addedFirst = engine.paintLine(8, 8, 8, 8, radius = 1, material = MaterialType.WATER)
        // Radius 1 disc has 5 pixels: (0,0), (-1,0), (1,0), (0,-1), (0,1)
        assertTrue("Expected 5 pixels for radius 1 disc, got $addedFirst", addedFirst == 5)
        // Painting the same spot again should add 0 new pixels
        val addedDuplicate = engine.paintDisc(8, 8, radius = 1, material = MaterialType.WATER)
        assertTrue("Expected 0 duplicate pixels, got $addedDuplicate", addedDuplicate == 0)
        // Total liquid count matches
        engine.step()
        assertTrue("Liquid count should be 5, got ${engine.liquidParticleCount}", engine.liquidParticleCount == 5)
    }

    @Test
    fun methanolAndNitromethaneEmitDistinctFuelColoredFlames() {
        val methanolEngine = FluidEngine(width = 16, height = 24)
        val nitroEngine = FluidEngine(width = 16, height = 24)

        fun setupFuelPool(eng: FluidEngine, fuel: MaterialType) {
            for (y in 12..20) {
                eng.types[y * 16 + 5] = MaterialType.BASALT.id
                eng.types[y * 16 + 10] = MaterialType.BASALT.id
            }
            for (x in 5..10) eng.types[20 * 16 + x] = MaterialType.BASALT.id
            for (y in 16..19) {
                for (x in 6..9) {
                    val idx = y * 16 + x
                    eng.types[idx] = fuel.id
                    eng.temps[idx] = fuel.autoIgnitionC!! + 40f
                    eng.life[idx] = 100
                }
            }
        }

        setupFuelPool(methanolEngine, MaterialType.METHANOL)
        setupFuelPool(nitroEngine, MaterialType.NITROMETHANE)

        repeat(6) {
            methanolEngine.step()
            nitroEngine.step()
        }
        methanolEngine.renderPixels()
        nitroEngine.renderPixels()

        var methanolBlueFlameFound = false
        var nitroYellowWhiteFlameFound = false
        for (y in 0 until methanolEngine.height) {
            for (x in 0 until methanolEngine.width) {
                val i = y * methanolEngine.width + x
                if (methanolEngine.types[i] == MaterialType.FIRE.id && methanolEngine.flameStyle[i].toInt() == 1) {
                    val argb = methanolEngine.getRenderedCellArgb(x, y)
                    val b = argb and 0xFF
                    val r = (argb shr 16) and 0xFF
                    if (b >= r) methanolBlueFlameFound = true
                }
                if (nitroEngine.types[i] == MaterialType.FIRE.id && nitroEngine.flameStyle[i].toInt() == 6) {
                    val argb = nitroEngine.getRenderedCellArgb(x, y)
                    val r = (argb shr 16) and 0xFF
                    val g = (argb shr 8) and 0xFF
                    if (r > 180 && g > 140) nitroYellowWhiteFlameFound = true
                }
            }
        }
        assertTrue("Methanol should emit blue flame (style 1)", methanolBlueFlameFound)
        assertTrue("Nitromethane should emit bright yellow-white flame (style 6)", nitroYellowWhiteFlameFound)
    }

    @Test
    fun heatedLiquidRisesByThermalConvection() {
        val engine = FluidEngine(width = 16, height = 24)
        for (y in 8..20) {
            engine.types[y * 16 + 5] = MaterialType.BASALT.id
            engine.types[y * 16 + 10] = MaterialType.BASALT.id
        }
        for (x in 5..10) engine.types[20 * 16 + x] = MaterialType.BASALT.id

        for (y in 12..19) {
            for (x in 6..9) {
                val idx = y * 16 + x
                engine.types[idx] = MaterialType.WATER.id
                // Bottom rows hot (88°C), top rows cool (20°C)
                engine.temps[idx] = if (y >= 17) 88f else 20f
            }
        }

        repeat(20) { engine.step() }

        val topTemp = (12..14).flatMap { y -> (6..9).map { x -> engine.temps[y * 16 + x] } }.average()
        assertTrue("Top water temperature ($topTemp) should warm significantly via thermal convection", topTemp > 32.0)
    }

    @Test
    fun pouredDropletFallsCohesivelyInAirThenSplatsOnFloor() {
        val engine = FluidEngine(width = 32, height = 40)
        // Spawn a radius-2 water drop near the top center (x=16, y=4)
        engine.paintDisc(16, 4, radius = 2, material = MaterialType.WATER)

        // After 5 ticks in mid-air, all cells should remain tightly cohesive around x=16
        repeat(5) { engine.step() }
        var maxAirSpread = 0
        for (y in 0 until 25) {
            for (x in 0 until engine.width) {
                if (engine.types[y * engine.width + x] == MaterialType.WATER.id) {
                    val dist = kotlin.math.abs(x - 16)
                    if (dist > maxAirSpread) maxAirSpread = dist
                }
            }
        }
        assertTrue("Falling droplet should stay cohesive in air (maxAirSpread=$maxAirSpread)", maxAirSpread <= 3)

        // Continue until it hits the chamber floor and splats outward
        repeat(30) { engine.step() }
        var floorSpread = 0
        for (x in 0 until engine.width) {
            if (engine.types[(engine.height - 1) * engine.width + x] == MaterialType.WATER.id) {
                val dist = kotlin.math.abs(x - 16)
                if (dist > floorSpread) floorSpread = dist
            }
        }
        assertTrue("Droplet should splat and spread outward after hitting floor (floorSpread=$floorSpread)", floorSpread >= 4)
    }

    @Test
    fun fluidVolumeFormattingUsesMlBelow1000AndLitersAtOrAbove1000() {
        assertTrue(com.example.ui.components.formatFluidVolume(250) == "250 mL")
        assertTrue(com.example.ui.components.formatFluidVolume(750) == "750 mL")
        assertTrue(com.example.ui.components.formatFluidVolume(1000) == "1.00L")
        assertTrue(com.example.ui.components.formatFluidVolume(1250) == "1.25L")
    }

    @Test
    fun threeXSubPixelRendererRoundsDropletsAndFillsConcaveWaveMeniscus() {
        val engine = FluidEngine(width = 12, height = 12)
        // Isolated single water droplet at (5, 5)
        engine.types[5 * 12 + 5] = MaterialType.WATER.id
        // Stair-step pool at (2, 9), (2, 10), (3, 10) -> (3, 9) is empty concave corner!
        engine.types[9 * 12 + 2] = MaterialType.WATER.id
        engine.types[10 * 12 + 2] = MaterialType.WATER.id
        engine.types[10 * 12 + 3] = MaterialType.WATER.id

        engine.renderPixels()

        val rw = engine.renderWidth
        // Center sub-pixel of isolated droplet is bright blue, outer corner sub-pixel is black (rounded, not boxy)
        val centerDrop = engine.pixelBuffer[(5 * 3 + 1) * rw + (5 * 3 + 1)]
        val cornerDrop = engine.pixelBuffer[(5 * 3) * rw + (5 * 3)]
        assertTrue("Isolated droplet center must be colored blue", (centerDrop and 0xFF) > 100)
        assertTrue("Isolated droplet corner must be rounded to black", cornerDrop == 0xFF000000.toInt())

        // Concave wave corner at EMPTY cell (3, 9) bottom-left sub-pixel (sx=0, sy=2) should have smooth meniscus fillet!
        val meniscusFillet = engine.pixelBuffer[(9 * 3 + 2) * rw + (3 * 3)]
        assertTrue("Concave wave corner should receive smooth meniscus fillet", (meniscusFillet and 0xFF) > 60)
    }
}
