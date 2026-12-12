package com.example

import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.FluidEngine
import com.example.simulation.MaterialType
import com.example.simulation.MiscibilityGroup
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
    fun twoXSubPixelRendererRoundsCornersAndFillsConcaveWaveMeniscus() {
        val engine = FluidEngine(width = 12, height = 12)
        // Stair-step pool at (2, 9), (2, 10), (3, 10) -> (3, 9) is empty concave corner!
        engine.types[9 * 12 + 2] = MaterialType.WATER.id
        engine.types[10 * 12 + 2] = MaterialType.WATER.id
        engine.types[10 * 12 + 3] = MaterialType.WATER.id

        engine.renderPixels()

        val rw = engine.renderWidth
        val s = FluidEngine.RENDER_SCALE
        // Outer top-right corner of stair cell (2, 9) is rounded to pure black (crisp edge, zero fog)
        val outerCorner = engine.pixelBuffer[(9 * s) * rw + (2 * s + 1)]
        val innerBody = engine.pixelBuffer[(9 * s + 1) * rw + (2 * s)]
        assertTrue("Outer stair corner should be rounded to black", outerCorner == 0xFF000000.toInt())
        assertTrue("Inner stair body should be colored blue", (innerBody and 0xFF) > 100)

        // Concave wave corner at EMPTY cell (3, 9) bottom-left sub-pixel (sx=0, sy=1) gets smooth meniscus fillet
        val meniscusFillet = engine.pixelBuffer[(9 * s + 1) * rw + (3 * s)]
        assertTrue("Concave wave corner should receive smooth meniscus fillet", (meniscusFillet and 0xFF) > 100)
    }

    @Test
    fun firePaintedDirectlyInsideKeroseneAndDieselIgnitesReliably() {
        val engine = FluidEngine(width = 20, height = 24)
        for (y in 12..21) {
            engine.types[y * 20 + 4] = MaterialType.BASALT.id
            engine.types[y * 20 + 15] = MaterialType.BASALT.id
        }
        for (x in 4..15) engine.types[21 * 20 + x] = MaterialType.BASALT.id

        for (y in 15..20) {
            for (x in 5..14) {
                val idx = y * 20 + x
                engine.types[idx] = if (x < 10) MaterialType.KEROSENE.id else MaterialType.DIESEL.id
                engine.temps[idx] = 22f
                engine.life[idx] = 100
            }
        }

        // Put FIRE directly inside the submerged oil pools
        engine.paintDisc(7, 18, 1, MaterialType.FIRE)
        engine.paintDisc(12, 18, 1, MaterialType.FIRE)

        repeat(8) { engine.step() }

        val fireCount = countMaterial(engine, MaterialType.FIRE)
        val anyBurning = (0 until engine.size).any { engine.burning[it] }
        assertTrue("Putting fire directly inside Kerosene/Diesel must ignite oils (fire=$fireCount, burning=$anyBurning)", fireCount > 0 || anyBurning)
    }

    @Test
    fun sandFormsGranularPowderConeWhileWaterLevelsFlat() {
        val sandEngine = FluidEngine(width = 24, height = 24)
        val waterEngine = FluidEngine(width = 24, height = 24)

        sandEngine.paintDisc(12, 8, radius = 3, material = MaterialType.SAND)
        waterEngine.paintDisc(12, 8, radius = 3, material = MaterialType.WATER)

        repeat(45) {
            sandEngine.step()
            waterEngine.step()
        }

        // Water spreads flat along the bottom row
        var waterBottomSpread = 0
        for (x in 0 until waterEngine.width) {
            if (waterEngine.types[23 * waterEngine.width + x] == MaterialType.WATER.id) {
                waterBottomSpread++
            }
        }

        // Sand stays stacked taller near x=12 instead of flattening to 1 row
        var sandColumnAtCenter = 0
        for (y in 0 until sandEngine.height) {
            if (sandEngine.types[y * sandEngine.width + 12] == MaterialType.SAND.id) {
                sandColumnAtCenter++
            }
        }
        assertTrue("Water should spread wide and level flat (bottomSpread=$waterBottomSpread)", waterBottomSpread >= 10)
        assertTrue("Sand should stack in a granular cone at center (centerHeight=$sandColumnAtCenter)", sandColumnAtCenter >= 2)
    }

    @Test
    fun spawnDropCellPlacesFluidInVacuumAndCustomFuelOverridesWork() {
        val engine = FluidEngine(width = 16, height = 16)
        assertTrue(engine.spawnDropCell(8, 3, MaterialType.JET_FUEL, initVx = 0.1f, initVy = 0.8f))
        assertTrue(engine.types[3 * 16 + 8] == MaterialType.JET_FUEL.id)

        val previousSpec = CustomFuelRegistry.getSpec(43)!!
        try {
            val custom = CustomFuelSpec(
                slotId = 43,
                name = "AeroHyper",
                formula = "AH-99",
                baseColor = 0xFF00BCD4.toInt(),
                accentColor = 0xFF80DEEA.toInt(),
                density = 1.45f,
                viscosity = 2,
                flashPointC = 10f,
                autoIgnitionC = 190f,
                boilingPointC = 130f,
                combustionTempC = 1900f,
                burnRatePerTick = 0.25f,
                flameColorStyle = 3,
                miscibility = MiscibilityGroup.AMPHIPHILIC,
                producesSmoke = false,
                isOxidizer = true
            )
            CustomFuelRegistry.updateSpec(null, custom)
            assertTrue(MaterialType.CUSTOM_FUEL_1.effectiveDisplayName() == "AeroHyper")
            assertTrue(MaterialType.CUSTOM_FUEL_1.effectiveDensity() == 1.45f)
            assertTrue(MaterialType.CUSTOM_FUEL_1.effectiveFlameColorStyle() == 3.toByte())
        } finally {
            CustomFuelRegistry.updateSpec(null, previousSpec)
        }
    }

    @Test
    fun allPowderRecipesSumTo100AndPowdersHaveGranularPhase() {
        val powders = listOf(
            MaterialType.ALUMINUM_DUST,
            MaterialType.MAGNESIUM_GRAIN,
            MaterialType.SAND,
            MaterialType.SULFUR_POWDER,
            MaterialType.CHARCOAL_DUST,
            MaterialType.OXIDISER_SALT,
            MaterialType.BLAST_POWDER,
            MaterialType.SPARKLER_DUST,
            MaterialType.IRON_OXIDE,
            MaterialType.THERMITE,
            MaterialType.FLASH_POWDER,
            MaterialType.COPPER_SALT,
            MaterialType.SMOKE_FLARE
        )
        for (p in powders) {
            assertTrue("${p.name} should be POWDER phase", p.phase == com.example.simulation.PhaseState.POWDER)
        }
        for (recipe in com.example.simulation.PowderRecipeRegistry.recipes) {
            val totalPct = recipe.ingredients.sumOf { it.ratioPercent }
            assertTrue("Recipe ${recipe.name} ratios should sum to 100%, got $totalPct", totalPct == 100)
        }
    }

    @Test
    fun sandFusesIntoGlassUnderExtremeHeat() {
        val engine = FluidEngine(width = 16, height = 16)
        val idx = 10 * 16 + 8
        engine.types[idx] = MaterialType.SAND.id
        engine.temps[idx] = 1600f
        engine.types[11 * 16 + 8] = MaterialType.BASALT.id
        engine.temps[11 * 16 + 8] = 1600f

        engine.step()

        assertTrue(
            "Sand at 1600°C should fuse into Glass",
            countMaterial(engine, MaterialType.GLASS) >= 1
        )
    }

    @Test
    fun sparklerDustSpraysBallisticSparksInsteadOfBlastingPile() {
        val engine = FluidEngine(width = 24, height = 28)
        for (x in 8..15) {
            engine.types[24 * 24 + x] = MaterialType.BASALT.id
        }
        for (y in 21..23) {
            for (x in 10..13) {
                val idx = y * 24 + x
                engine.types[idx] = MaterialType.SPARKLER_DUST.id
                engine.temps[idx] = if (y == 21) 520f else 22f
                engine.life[idx] = 100
            }
        }
        engine.paintDisc(11, 20, 1, MaterialType.FIRE)

        var sawSparks = false
        repeat(15) {
            engine.step()
            if (countMaterial(engine, MaterialType.SPARK) > 0) {
                sawSparks = true
            }
        }
        assertTrue("Sparkler Dust should spray ballistic SPARK particles when ignited", sawSparks)
        assertTrue("Sparkler Dust should burn smoothly as a fountain rather than vanishing in 1 tick", countMaterial(engine, MaterialType.SPARKLER_DUST) >= 4)
    }

    @Test
    fun blastPowderDetonatesDryWithShockwaveAndStaysInertWhenWet() {
        // 1. Dry Blast Powder triggers shockwave + sparks
        val dryEngine = FluidEngine(width = 24, height = 24)
        for (x in 6..17) dryEngine.types[20 * 24 + x] = MaterialType.BASALT.id
        for (x in 10..13) {
            val idx = 19 * 24 + x
            dryEngine.types[idx] = MaterialType.BLAST_POWDER.id
            dryEngine.temps[idx] = 480f
            dryEngine.life[idx] = 100
        }
        // Place nearby loose sand to observe shockwave impulse
        val sandIdx = 18 * 24 + 8
        dryEngine.types[sandIdx] = MaterialType.SAND.id
        dryEngine.temps[sandIdx] = 22f
        dryEngine.life[sandIdx] = 100

        var sawReaction = false
        repeat(18) {
            dryEngine.step()
            if (countMaterial(dryEngine, MaterialType.SPARK) > 0 || countMaterial(dryEngine, MaterialType.FIRE) > 0) {
                sawReaction = true
            }
        }
        assertTrue("Dry Blast Powder should ignite and release sparks/fire", sawReaction)
        assertTrue("Dry Blast Powder pile should be consumed cleanly", countMaterial(dryEngine, MaterialType.BLAST_POWDER) < 4)

        // 2. Wet Blast Powder (adjacent to Water inside a basin) stays inert
        val wetEngine = FluidEngine(width = 16, height = 16)
        for (y in 9..12) {
            wetEngine.types[y * 16 + 5] = MaterialType.BASALT.id
            wetEngine.types[y * 16 + 10] = MaterialType.BASALT.id
        }
        for (x in 5..10) wetEngine.types[12 * 16 + x] = MaterialType.BASALT.id
        val bpIdx = 11 * 16 + 7
        wetEngine.types[bpIdx] = MaterialType.BLAST_POWDER.id
        wetEngine.temps[bpIdx] = 320f
        wetEngine.life[bpIdx] = 100
        wetEngine.types[11 * 16 + 8] = MaterialType.WATER.id
        wetEngine.temps[11 * 16 + 8] = 22f
        wetEngine.types[11 * 16 + 6] = MaterialType.WATER.id
        wetEngine.temps[11 * 16 + 6] = 22f

        repeat(6) { wetEngine.step() }
        assertTrue("Wet Blast Powder adjacent to water must not ignite", !wetEngine.burning[bpIdx])
    }

    @Test
    fun magnesiumGrainBurnsWithIntenseWhiteGlow() {
        val engine = FluidEngine(width = 20, height = 24)
        for (x in 6..13) engine.types[20 * 20 + x] = MaterialType.BASALT.id
        for (y in 18..19) {
            for (x in 9..10) {
                val idx = y * 20 + x
                engine.types[idx] = MaterialType.MAGNESIUM_GRAIN.id
                engine.temps[idx] = 700f
                engine.life[idx] = 100
            }
        }

        var sawWhiteGlowStyle = false
        repeat(12) {
            engine.step()
            for (i in 0 until engine.size) {
                val m = engine.types[i]
                if ((m == MaterialType.FIRE.id || m == MaterialType.SPARK.id) && engine.flameStyle[i].toInt() == 7) {
                    sawWhiteGlowStyle = true
                }
            }
        }
        assertTrue("Magnesium Grain must reach intense heat (>2000°C)", engine.maxTempC >= 2000f)
        assertTrue("Magnesium Grain must emit intense white-glow fire/sparks (style 7)", sawWhiteGlowStyle)
    }

    @Test
    fun powderCraftingCombinesBaseIngredientsIntoBlastPowderAndThermite() {
        val engine = FluidEngine(width = 16, height = 16)
        engine.autoCraftEnabled = true
        for (x in 4..12) engine.types[12 * 16 + x] = MaterialType.BASALT.id

        // Place Oxidiser Salt + Charcoal Dust + Sulfur Powder settled together
        engine.types[11 * 16 + 5] = MaterialType.OXIDISER_SALT.id
        engine.types[11 * 16 + 6] = MaterialType.CHARCOAL_DUST.id
        engine.types[11 * 16 + 7] = MaterialType.SULFUR_POWDER.id
        for (x in 5..7) {
            engine.life[11 * 16 + x] = 84
            engine.temps[11 * 16 + x] = 22f
        }

        // Place Iron Oxide + Aluminum Dust separately on the right
        engine.types[11 * 16 + 10] = MaterialType.IRON_OXIDE.id
        engine.types[11 * 16 + 11] = MaterialType.ALUMINUM_DUST.id
        for (x in 10..11) {
            engine.life[11 * 16 + x] = 84
            engine.temps[11 * 16 + x] = 22f
        }

        repeat(20) { engine.step() }

        assertTrue(
            "Oxidiser + Charcoal + Sulfur should craft into Blast Powder",
            countMaterial(engine, MaterialType.BLAST_POWDER) >= 1
        )
        assertTrue(
            "Iron Oxide + Aluminum Dust should craft into Thermite",
            countMaterial(engine, MaterialType.THERMITE) >= 1
        )
    }

    @Test
    fun lightPowdersFloatUpwardThroughDenserWaterByBuoyancy() {
        val engine = FluidEngine(width = 16, height = 24)
        for (y in 8..20) {
            engine.types[y * 16 + 5] = MaterialType.BASALT.id
            engine.types[y * 16 + 10] = MaterialType.BASALT.id
        }
        for (x in 5..10) engine.types[20 * 16 + x] = MaterialType.BASALT.id

        for (y in 12..19) {
            for (x in 6..9) {
                val idx = y * 16 + x
                val isBottomCharcoal = y >= 18
                engine.types[idx] = if (isBottomCharcoal) MaterialType.CHARCOAL_DUST.id else MaterialType.WATER.id
                engine.temps[idx] = 22f
                engine.life[idx] = 100
            }
        }

        repeat(60) { engine.step() }

        var charcoalY = 0
        var charcoalCount = 0
        var waterY = 0
        var waterCount = 0
        for (y in 0 until engine.height) {
            for (x in 0 until engine.width) {
                when (engine.types[y * engine.width + x]) {
                    MaterialType.CHARCOAL_DUST.id -> { charcoalY += y; charcoalCount++ }
                    MaterialType.WATER.id -> { waterY += y; waterCount++ }
                }
            }
        }
        assertTrue(charcoalCount > 0 && waterCount > 0)
        val avgCharcoalY = charcoalY.toFloat() / charcoalCount
        val avgWaterY = waterY.toFloat() / waterCount
        assertTrue("Buoyant Charcoal Dust ($avgCharcoalY) should float above Water ($avgWaterY)", avgCharcoalY < avgWaterY)
    }

    @Test
    fun everyFlammableMaterialHasFourDigitFlameabilityCodeAndPhysicalOrdering() {
        val codeRegex = Regex("^\\d{2}/\\d{2}$")
        var flammableCount = 0
        for (mat in MaterialType.paletteMaterials) {
            val code = mat.effectiveFlameabilityCode()
            val xx = mat.effectiveFlameabilityBurnXX()
            val yy = mat.effectiveFlameabilityHeatYY()
            if (mat.isFlammable()) {
                flammableCount++
                assertTrue("${mat.name} must have XX/YY code, got $code", code != null && codeRegex.matches(code))
                assertTrue("${mat.name} XX must be in 1..99, got $xx", xx != null && xx in 1..99)
                assertTrue("${mat.name} YY must be in 1..99, got $yy", yy != null && yy in 1..99)
                val formatted = "${xx.toString().padStart(2, '0')}/${yy.toString().padStart(2, '0')}"
                assertTrue("${mat.name} code ($code) must match XX/YY ($formatted)", code == formatted)
            } else {
                assertTrue("Non-flammable ${mat.name} must return null Flameability code", code == null && xx == null && yy == null)
            }
        }
        assertTrue("Expected at least 30 flammable materials, got $flammableCount", flammableCount >= 30)

        assertTrue(
            "Blast Powder XX must exceed Kerosene XX",
            MaterialType.BLAST_POWDER.effectiveFlameabilityBurnXX()!! > MaterialType.KEROSENE.effectiveFlameabilityBurnXX()!!
        )
        assertTrue(
            "Thermite YY must exceed Petrol YY",
            MaterialType.THERMITE.effectiveFlameabilityHeatYY()!! > MaterialType.PETROL.effectiveFlameabilityHeatYY()!!
        )
    }

    @Test
    fun helpContextMatchesAllFlameabilityRatingsAndReadmeFile() {
        val help = com.example.simulation.HelpContextProvider.FULL_HELP_CONTEXT
        assertTrue("Help context must contain Flameability explanation", help.contains("Flameability XX/YY"))
        assertTrue("Help context must document .fluds import/export", help.contains(".fluds"))

        for (mat in MaterialType.paletteMaterials) {
            val name = mat.effectiveDisplayName()
            val formula = mat.effectiveFormula()
            assertTrue(
                "Help context must include $name",
                help.contains("**$name**")
            )
            val code = mat.effectiveFlameabilityCode()
            if (code != null) {
                val expectedEntry = "**$name** (`$formula`) — `Flameability $code`"
                assertTrue(
                    "Help context must list exact Flameability $code for $name",
                    help.contains(expectedEntry)
                )
            }
        }

        val readmeFile = listOf(java.io.File("README.md"), java.io.File("../README.md")).firstOrNull { it.exists() }
        assertTrue("README.md must exist at repository root", readmeFile != null)
        val readmeText = readmeFile!!.readText()
        if (readmeText != help) {
            val minLen = kotlin.math.min(readmeText.length, help.length)
            var diffIdx = (0 until minLen).firstOrNull { readmeText[it] != help[it] } ?: minLen
            val rClip = readmeText.substring((diffIdx - 20).coerceAtLeast(0), (diffIdx + 30).coerceAtMost(readmeText.length))
            val hClip = help.substring((diffIdx - 20).coerceAtLeast(0), (diffIdx + 30).coerceAtMost(help.length))
            org.junit.Assert.fail("README(${readmeText.length}) != help(${help.length}) at $diffIdx: README='$rClip' vs HELP='$hClip'")
        }
    }

    @Test
    fun brushSizeScaleHas50StrictlyIncreasingLevelsFrom250MlTo50Liters() {
        val scale = com.example.simulation.BrushSizeScale
        assertTrue(scale.volumeMlForLevel(1) == 250)
        assertTrue(scale.volumeMlForLevel(50) == 50_000)
        assertTrue(scale.labelForLevel(1) == "1/50 • 250 mL")
        assertTrue(scale.labelForLevel(50) == "50/50 • 50.0L")
        assertTrue(scale.labelForLevel(30).startsWith("30/50"))

        var prev = 0
        for (lvl in 1..50) {
            val vol = scale.volumeMlForLevel(lvl)
            assertTrue("Level $lvl ($vol mL) must strictly exceed previous ($prev mL)", vol > prev)
            prev = vol
        }

        val smallEngine = FluidEngine(width = 32, height = 32)
        val addedMin = smallEngine.paintDisc(16, 16, scale.radiusCellsForLevel(1), MaterialType.WATER)
        assertTrue("Level 1 (250 mL) should paint 1 px, got $addedMin", addedMin == 1)

        val largeEngine = FluidEngine(width = 32, height = 32)
        val addedMax = largeEngine.paintDisc(16, 16, scale.radiusCellsForLevel(50), MaterialType.WATER)
        assertTrue("Level 50 (50.0L) should paint ~225 px, got $addedMax", addedMax in 215..235)
    }
}


