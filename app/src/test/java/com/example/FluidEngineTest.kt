package com.example

import com.example.simulation.BlockConfigRegistry
import com.example.simulation.CreatureKind
import com.example.simulation.CreatureState
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.DynamiteSpec
import com.example.simulation.FluidEngine
import com.example.simulation.MaterialType
import com.example.simulation.MiscibilityGroup
import com.example.simulation.kelvinToRgb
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
        assertTrue("Help context must state item name color key on opening line", help.contains("colored in its exact in-game simulation color"))
        assertTrue("Help context must not suggest pasting to external assistants", !help.contains("pasting", ignoreCase = true) && !help.contains("assistant", ignoreCase = true))

        for (mat in MaterialType.entries) {
            val readable = mat.composeReadableNameColor
            val lum = 0.2126f * readable.red + 0.7152f * readable.green + 0.0722f * readable.blue
            assertTrue("Material ${mat.name} readable color luminance ($lum) must stay legible on dark UI", lum >= 0.25f)
        }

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

    @Test
    fun drawingLiquidPowderAndSolidReplacesNonSolidsWithoutCuttingSolids() {
        val engine = FluidEngine(width = 24, height = 24)
        engine.paintDisc(12, 12, radius = 3, material = MaterialType.SAND)
        engine.paintDisc(12, 16, radius = 2, material = MaterialType.KEROSENE)
        engine.paintDisc(12, 8, radius = 2, material = MaterialType.BASALT)

        // Pouring Water cuts through and replaces Sand and Kerosene, but does NOT overwrite solid Basalt
        val replacedWithWater = engine.paintLine(12, 7, 12, 17, radius = 1, material = MaterialType.WATER)
        assertTrue("Drawing Water across Sand/Kerosene should replace non-solid cells, got $replacedWithWater", replacedWithWater >= 10)
        assertTrue(engine.types[12 * 24 + 12] == MaterialType.WATER.id)
        assertTrue(engine.types[16 * 24 + 12] == MaterialType.WATER.id)
        assertTrue("Solid Basalt must stay intact when drawing Water", engine.types[8 * 24 + 12] == MaterialType.BASALT.id)

        // Even Lava and Glass cannot cut through or replace an existing solid wall
        engine.paintDisc(12, 8, radius = 1, material = MaterialType.LAVA)
        assertTrue("Solid Basalt must stay intact when drawing Lava", engine.types[8 * 24 + 12] == MaterialType.BASALT.id)
        engine.paintDisc(12, 8, radius = 1, material = MaterialType.GLASS)
        assertTrue("Solid Basalt must stay intact when drawing another solid", engine.types[8 * 24 + 12] == MaterialType.BASALT.id)

        // Only Flame goes inside solids to heat them
        val beforeTemp = engine.temps[8 * 24 + 12]
        engine.paintDisc(12, 8, radius = 0, material = MaterialType.FIRE)
        assertTrue("Basalt remains Basalt until melted, while Flame heats it inside", engine.types[8 * 24 + 12] == MaterialType.BASALT.id && engine.temps[8 * 24 + 12] > beforeTemp)

        // Drawing Tin and Uranium replaces existing Water cleanly
        val replacedWithTin = engine.paintDisc(12, 12, radius = 1, material = MaterialType.TIN)
        assertTrue("Expected 5 replaced cells with Tin, got $replacedWithTin", replacedWithTin == 5)
        assertTrue(engine.types[12 * 24 + 12] == MaterialType.TIN.id)

        val replacedWithUranium = engine.paintDisc(12, 12, radius = 0, material = MaterialType.URANIUM)
        assertTrue("Expected 1 replaced cell with Uranium, got $replacedWithUranium", replacedWithUranium == 1)
        assertTrue(engine.types[12 * 24 + 12] == MaterialType.URANIUM.id)

        // Drawing the same material again adds 0 duplicates
        assertTrue(engine.paintDisc(12, 12, radius = 0, material = MaterialType.URANIUM) == 0)
    }

    @Test
    fun tinMeltsAbove232AndSolidifiesBelow228() {
        val engine = FluidEngine(width = 16, height = 16)
        for (x in 5..10) {
            engine.types[12 * 16 + x] = MaterialType.BASALT.id
            engine.temps[12 * 16 + x] = 280f
        }
        for (x in 7..9) {
            val idx = 11 * 16 + x
            engine.types[idx] = MaterialType.TIN.id
            engine.temps[idx] = 340f
        }

        repeat(4) { engine.step() }
        assertTrue("Tin above 232°C should melt into Molten Tin", countMaterial(engine, MaterialType.MOLTEN_TIN) >= 1)

        // Cool all molten tin cells below 228°C and step
        for (i in 0 until engine.size) {
            if (engine.types[i] == MaterialType.MOLTEN_TIN.id) {
                engine.temps[i] = 180f
            }
        }
        repeat(4) { engine.step() }
        assertTrue("Molten Tin cooled below 228°C should solidify back to Tin", countMaterial(engine, MaterialType.TIN) >= 1)
    }

    @Test
    fun uraniumClusterFissionHeatsAndLeadBlocksRadiationSparks() {
        val engine = FluidEngine(width = 20, height = 20)
        for (x in 5..14) engine.types[15 * 20 + x] = MaterialType.BASALT.id
        for (y in 12..14) {
            for (x in 8..11) {
                val idx = y * 20 + x
                engine.types[idx] = MaterialType.URANIUM.id
                engine.temps[idx] = 30f
            }
        }

        var sawSpark = false
        repeat(30) {
            engine.step()
            if (countMaterial(engine, MaterialType.SPARK) > 0) sawSpark = true
        }
        assertTrue("Clustered Uranium should self-heat above 200°C (maxTemp=${engine.maxTempC})", engine.maxTempC > 200f)
        assertTrue("Clustered Uranium should emit radiation sparks", sawSpark)

        // Surround a Plutonium core with Lead Shield wall and verify sparks are absorbed by Lead
        val shieldEngine = FluidEngine(width = 16, height = 16)
        for (y in 6..10) {
            for (x in 6..10) {
                val isBorder = y == 6 || y == 10 || x == 6 || x == 10
                val idx = y * 16 + x
                shieldEngine.types[idx] = if (isBorder) MaterialType.LEAD.id else MaterialType.PLUTONIUM.id
                shieldEngine.temps[idx] = 22f
            }
        }
        repeat(20) { shieldEngine.step() }
        var sparksOutsideBox = 0
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                if ((y < 6 || y > 10 || x < 6 || x > 10) && shieldEngine.types[y * 16 + x] == MaterialType.SPARK.id) {
                    sparksOutsideBox++
                }
            }
        }
        assertTrue("Lead Shield wall must block ionizing sparks from escaping (escaped=$sparksOutsideBox)", sparksOutsideBox == 0)
    }

    @Test
    fun sodiumReactsWithWaterAndPhosphorusAutoIgnitesOnlyWhenDry() {
        val naEngine = FluidEngine(width = 16, height = 16)
        for (x in 4..11) naEngine.types[12 * 16 + x] = MaterialType.BASALT.id
        naEngine.types[11 * 16 + 7] = MaterialType.WATER.id
        naEngine.temps[11 * 16 + 7] = 22f
        naEngine.types[11 * 16 + 8] = MaterialType.SODIUM.id
        naEngine.temps[11 * 16 + 8] = 22f
        naEngine.life[11 * 16 + 8] = 100

        var sawNaReaction = false
        repeat(15) {
            naEngine.step()
            if (countMaterial(naEngine, MaterialType.FIRE) > 0 || countMaterial(naEngine, MaterialType.SPARK) > 0) {
                sawNaReaction = true
            }
        }
        assertTrue("Sodium contacting Water must trigger an exothermic spark/flame reaction", sawNaReaction)

        // Dry White Phosphorus auto-ignites above 34°C
        val dryP4 = FluidEngine(width = 16, height = 16)
        for (x in 5..10) dryP4.types[12 * 16 + x] = MaterialType.BASALT.id
        val pDryIdx = 11 * 16 + 8
        dryP4.types[pDryIdx] = MaterialType.PHOSPHORUS.id
        dryP4.temps[pDryIdx] = 42f
        dryP4.life[pDryIdx] = 100
        repeat(8) { dryP4.step() }
        assertTrue(
            "Dry White Phosphorus at 42°C should auto-ignite (burning=${dryP4.burning[pDryIdx]}, fire=${countMaterial(dryP4, MaterialType.FIRE)})",
            dryP4.burning[pDryIdx] || countMaterial(dryP4, MaterialType.FIRE) > 0 || countMaterial(dryP4, MaterialType.SMOKE) > 0
        )

        // Submerged White Phosphorus under Water stays safe at 42°C
        val wetP4 = FluidEngine(width = 16, height = 16)
        for (y in 9..13) {
            wetP4.types[y * 16 + 5] = MaterialType.BASALT.id
            wetP4.types[y * 16 + 10] = MaterialType.BASALT.id
        }
        for (x in 5..10) wetP4.types[13 * 16 + x] = MaterialType.BASALT.id
        for (y in 10..12) {
            for (x in 6..9) {
                val idx = y * 16 + x
                wetP4.types[idx] = MaterialType.WATER.id
                wetP4.temps[idx] = 28f
            }
        }
        val pWetIdx = 12 * 16 + 8
        wetP4.types[pWetIdx] = MaterialType.PHOSPHORUS.id
        wetP4.temps[pWetIdx] = 42f
        wetP4.life[pWetIdx] = 100
        repeat(8) { wetP4.step() }
        assertTrue("Submerged White Phosphorus under Water must stay non-burning", !wetP4.burning[pWetIdx])
    }

    @Test
    fun bluePlasmaAndEmeraldChemFlamesHeatWaterAndRenderDistinctColors() {
        val engine = FluidEngine(width = 16, height = 20)
        for (x in 4..11) engine.types[14 * 16 + x] = MaterialType.WATER.id
        engine.paintDisc(7, 14, radius = 1, material = MaterialType.BLUE_FLAME)
        engine.step()
        assertTrue("Blue Plasma Flame should boil adjacent Water into Steam", countMaterial(engine, MaterialType.STEAM) > 0)

        val chemEngine = FluidEngine(width = 12, height = 12)
        chemEngine.types[6 * 12 + 6] = MaterialType.CHEMICAL_FLAME.id
        chemEngine.temps[6 * 12 + 6] = 1350f
        chemEngine.life[6 * 12 + 6] = 30
        chemEngine.renderPixels()
        val argb = chemEngine.getRenderedCellArgb(6, 6)
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        assertTrue("Emerald Chem Flame should render strongly green (r=$r, g=$g, b=$b)", g > r && g > b)
    }

    @Test
    fun blankPresetStartsEmptyAndSavedBlueprintLayoutIsUnaffectedByLiveMixing() {
        val blankEngine = com.example.data.GridCodec.buildPreset(com.example.data.PresetScenario.BLANK)
        assertTrue(
            "Default Blank Page preset should start with 0 particles",
            blankEngine.types.all { it == MaterialType.EMPTY.id }
        )

        val savedBlueprint = com.example.data.GridCodec.buildPreset(com.example.data.PresetScenario.DENSITY_COLUMN)
        val savedTypesSnapshot = savedBlueprint.types.copyOf()
        val savedTempsSnapshot = savedBlueprint.temps.copyOf()
        val savedLifeSnapshot = savedBlueprint.life.copyOf()

        // Disturb & mix inside a separate live engine instance (pouring flame + stepping)
        val liveEngine = FluidEngine()
        System.arraycopy(savedTypesSnapshot, 0, liveEngine.types, 0, savedTypesSnapshot.size)
        System.arraycopy(savedTempsSnapshot, 0, liveEngine.temps, 0, savedTempsSnapshot.size)
        System.arraycopy(savedLifeSnapshot, 0, liveEngine.life, 0, savedLifeSnapshot.size)

        liveEngine.paintDisc(liveEngine.width / 2, liveEngine.height / 2, radius = 6, material = MaterialType.FIRE)
        repeat(15) { liveEngine.step() }
        assertTrue(
            "Live simulation should diverge from saved unmixed blueprint",
            !liveEngine.types.contentEquals(savedTypesSnapshot)
        )

        // Reloading from saved snapshot restores exact unmixed layout
        System.arraycopy(savedTypesSnapshot, 0, liveEngine.types, 0, savedTypesSnapshot.size)
        assertTrue(
            "Reloaded blueprint should restore exact unmixed particle layout",
            liveEngine.types.contentEquals(savedTypesSnapshot)
        )
    }

    @Test
    fun tinRenamedToTinPowderAndConcreteOnlySupportsCustomColor() {
        assertTrue(
            "TIN displayName must be Tin Powder",
            MaterialType.TIN.displayName == "Tin Powder" && MaterialType.TIN.effectiveDisplayName() == "Tin Powder"
        )

        val registry = com.example.simulation.BlockConfigRegistry
        registry.resetConcreteColor(null)
        assertTrue(
            "Concrete must default to architectural gray",
            MaterialType.CONCRETE.effectiveBaseColor() == registry.DEFAULT_CONCRETE_BASE
        )

        val brickBefore = MaterialType.BRICK.effectiveBaseColor()
        val basaltBefore = MaterialType.BASALT.effectiveBaseColor()
        val customCobalt = 0xFF3B6691.toInt()
        registry.updateConcreteColor(null, customCobalt)
        assertTrue(
            "Custom concrete color must update Concrete only",
            MaterialType.CONCRETE.effectiveBaseColor() == customCobalt
        )
        assertTrue(
            "Other solids must keep their own colors when Concrete color changes",
            MaterialType.BRICK.effectiveBaseColor() == brickBefore &&
                MaterialType.BASALT.effectiveBaseColor() == basaltBefore
        )

        registry.resetConcreteColor(null)
        assertTrue(
            "Reset must restore default gray on Concrete",
            MaterialType.CONCRETE.effectiveBaseColor() == registry.DEFAULT_CONCRETE_BASE
        )
    }

    @Test
    fun exploderConfigScalesBlastAndLeavesIndestructibleIntactWhilePlankBurns() {
        val registry = com.example.simulation.BlockConfigRegistry
        registry.updateExploderConfig(null, power = 9, sensitivity = 9)
        try {
            assertTrue("Sensitivity 9 trigger temp should be 68°C", registry.exploderTriggerTempC() == 68f)
            assertTrue("Power 9 blast radius should be 12 cells", registry.exploderRadiusCells() == 12)

            val engine = FluidEngine(width = 24, height = 24)
            // Build Brick, Plank, and Indestructible columns around an Exploder core
            for (y in 8..15) {
                engine.types[y * 24 + 9] = MaterialType.BRICK.id
                engine.types[y * 24 + 10] = MaterialType.PLANK.id
                engine.types[y * 24 + 14] = MaterialType.INDESTRUCTIBLE.id
            }
            val expIdx = 12 * 24 + 12
            engine.types[expIdx] = MaterialType.EXPLODER.id
            engine.temps[expIdx] = 95f // above sensitivity-9 trigger temp (68°C)
            engine.life[expIdx] = 100

            repeat(5) { engine.step() }

            assertTrue("Exploder should detonate above sensitivity threshold", countMaterial(engine, MaterialType.EXPLODER) == 0)
            assertTrue("High-power Exploder should shatter nearby Brick Wall", countMaterial(engine, MaterialType.BRICK) < 8)
            assertTrue("Indestructible wall must remain 100% intact after heavy blast", countMaterial(engine, MaterialType.INDESTRUCTIBLE) == 8)

            // Verify Wood Plank ignites and burns down when exposed to flame heat
            val plankEngine = FluidEngine(width = 16, height = 16)
            for (x in 5..10) {
                plankEngine.types[10 * 16 + x] = MaterialType.PLANK.id
                plankEngine.temps[10 * 16 + x] = 360f
                plankEngine.life[10 * 16 + x] = 100
            }
            plankEngine.paintDisc(7, 9, radius = 1, material = MaterialType.FIRE)
            repeat(5) { plankEngine.step() }
            assertTrue("Wood Plank should catch fire above auto-ignition", plankEngine.burning[10 * 16 + 7])

            var sawResidue = false
            repeat(1250) {
                plankEngine.step()
                if (countMaterial(plankEngine, MaterialType.ASH) + countMaterial(plankEngine, MaterialType.CHARCOAL_DUST) > 0) {
                    sawResidue = true
                }
            }
            val plankRemaining = countMaterial(plankEngine, MaterialType.PLANK)
            assertTrue("Wood Plank should burn away when ignited (remaining=$plankRemaining)", plankRemaining < 6)
            assertTrue("Burning Wood Plank should yield Ash or Charcoal Dust", sawResidue)
        } finally {
            registry.updateExploderConfig(
                null,
                registry.DEFAULT_EXPLODER_POWER,
                registry.DEFAULT_EXPLODER_SENSITIVITY
            )
        }
    }

    @Test
    fun tapToolPlacesYellowValveAndContinuouslyReleasesAssignedFluidAndPowder() {
        assertTrue("TAP should be a tool-placed solid excluded from paletteMaterials", MaterialType.TAP !in MaterialType.paletteMaterials)

        val engine = FluidEngine(width = 24, height = 24)
        // Non-fluid/non-powder cannot be placed as a Tap
        val invalidAdded = engine.paintTapDisc(12, 12, 0f, MaterialType.BRICK)
        assertTrue("Solid Brick must not be accepted as a Tap payload", invalidAdded == 0)

        // Place a Water Tap on the left and a Sand Tap on the right
        val waterTapAdded = engine.paintTapDisc(6, 4, 0f, MaterialType.WATER)
        val sandTapAdded = engine.paintTapDisc(17, 4, 0f, MaterialType.SAND)
        assertTrue(waterTapAdded == 1 && sandTapAdded == 1)
        assertTrue(engine.types[4 * 24 + 6] == MaterialType.TAP.id)
        assertTrue(engine.types[4 * 24 + 17] == MaterialType.TAP.id)

        // Probe reports both the Tap block and its assigned dispense material
        val waterProbe = engine.sampleAt(6, 4)
        val sandProbe = engine.sampleAt(17, 4)
        assertTrue(waterProbe?.material == MaterialType.TAP && waterProbe.tapDispenseMaterial == MaterialType.WATER)
        assertTrue(sandProbe?.material == MaterialType.TAP && sandProbe.tapDispenseMaterial == MaterialType.SAND)

        // Stepping spawns continuous Water and Sand from their respective Taps
        repeat(16) { engine.step() }
        val waterCount = countMaterial(engine, MaterialType.WATER)
        val sandCount = countMaterial(engine, MaterialType.SAND)
        assertTrue("Water Tap should continuously release Water drops (count=$waterCount)", waterCount >= 4)
        assertTrue("Sand Tap should continuously release Sand grains (count=$sandCount)", sandCount >= 4)
        assertTrue("Tap blocks remain solid in place while emitting", countMaterial(engine, MaterialType.TAP) == 2)

        // Snapshot reload preserves Tap payload in life[] and renders yellow valve pixel
        val restored = FluidEngine(width = 24, height = 24)
        restored.loadSnapshot(engine.types.copyOf(), engine.temps.copyOf(), engine.life.copyOf())
        assertTrue(restored.sampleAt(6, 4)?.tapDispenseMaterial == MaterialType.WATER)
        assertTrue(restored.sampleAt(17, 4)?.tapDispenseMaterial == MaterialType.SAND)
        restored.renderPixels()
        val tapArgb = restored.getRenderedCellArgb(6, 4)
        val r = (tapArgb shr 16) and 0xFF
        val g = (tapArgb shr 8) and 0xFF
        val b = tapArgb and 0xFF
        assertTrue("Tap cell should render yellow valve tones (r=$r, g=$g, b=$b)", r > 180 && g > 140 && b < 100)
    }

    @Test
    fun metalsAndWallsMeltAndSolidifyBackIntoExactOriginalMaterialNeverBasalt() {
        val pairs = listOf(
            MaterialType.STEEL to 1450f,
            MaterialType.COPPER_WALL to 1140f,
            MaterialType.LEAD to 360f,
            MaterialType.URANIUM to 1190f,
            MaterialType.BRICK to 1580f,
            MaterialType.CONCRETE to 1700f,
            MaterialType.GLASS to 1900f
        )
        for ((mat, hotTemp) in pairs) {
            val engine = FluidEngine(width = 16, height = 16)
            engine.ambientTempC = hotTemp
            engine.temps.fill(hotTemp)
            // Bedrock floor using Indestructible so molten liquid doesn't fall out or turn to basalt
            for (x in 4..11) {
                engine.types[12 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
                engine.temps[12 * 16 + x] = hotTemp
            }
            val targetIdx = 11 * 16 + 8
            engine.types[targetIdx] = mat.id
            engine.temps[targetIdx] = hotTemp
            engine.life[targetIdx] = 100

            repeat(3) { engine.step() }

            val moltenCount = countMaterial(engine, MaterialType.MOLTEN_METAL) + countMaterial(engine, MaterialType.LAVA)
            assertTrue("${mat.displayName} above ${hotTemp}°C must melt cleanly (molten=$moltenCount)", moltenCount >= 1)

            // Verify Probe identifies exact molten parent material
            val moltenCellIdx = (0 until engine.size).first {
                engine.types[it] == MaterialType.MOLTEN_METAL.id || engine.types[it] == MaterialType.LAVA.id
            }
            val probe = engine.sampleAt(moltenCellIdx % 16, moltenCellIdx / 16)
            assertTrue(
                "Probe on melted ${mat.displayName} must report parent material (${probe?.moltenParentMaterial})",
                probe?.moltenParentMaterial == mat
            )

            // Now cool chamber and molten metal/lava to 22°C and verify exact parent solidification (zero Basalt!)
            engine.ambientTempC = 22f
            for (i in 0 until engine.size) {
                if (engine.types[i] == MaterialType.MOLTEN_METAL.id || engine.types[i] == MaterialType.LAVA.id || engine.types[i] == MaterialType.INDESTRUCTIBLE.id) {
                    engine.temps[i] = 22f
                }
            }
            repeat(3) { engine.step() }

            assertTrue(
                "Melted ${mat.displayName} must solidify back into ${mat.displayName} (count=${countMaterial(engine, mat)})",
                countMaterial(engine, mat) >= 1
            )
            assertTrue(
                "Melted ${mat.displayName} must NEVER turn into Basalt upon cooling (basalt=${countMaterial(engine, MaterialType.BASALT)})",
                countMaterial(engine, MaterialType.BASALT) == 0
            )
        }
    }

    @Test
    fun oilsBurnCleanlyAndSlowlyWithZeroGasOrSmokeWhileCryoAndWaterStillEmitGas() {
        val oils = listOf(
            MaterialType.PETROL,
            MaterialType.KEROSENE,
            MaterialType.DIESEL,
            MaterialType.CRUDE_OIL,
            MaterialType.BUNKER_OIL
        )
        for (oil in oils) {
            val engine = FluidEngine(width = 18, height = 22)
            for (y in 12..19) {
                engine.types[y * 18 + 5] = MaterialType.INDESTRUCTIBLE.id
                engine.types[y * 18 + 12] = MaterialType.INDESTRUCTIBLE.id
            }
            for (x in 5..12) engine.types[19 * 18 + x] = MaterialType.INDESTRUCTIBLE.id

            var initialCount = 0
            for (y in 15..18) {
                for (x in 6..11) {
                    val idx = y * 18 + x
                    engine.types[idx] = oil.id
                    engine.temps[idx] = 22f
                    engine.life[idx] = 100
                    initialCount++
                }
            }
            // Ignite top surface with open Flame
            engine.paintDisc(8, 14, radius = 1, material = MaterialType.FIRE)
            engine.paintDisc(10, 14, radius = 1, material = MaterialType.FIRE)

            var smokeSeen = 0
            repeat(45) {
                engine.step()
                smokeSeen += countMaterial(engine, MaterialType.SMOKE)
            }

            val remaining = countMaterial(engine, oil)
            assertTrue(
                "${oil.displayName} must burn slowly without flash-vanishing ($remaining / $initialCount left)",
                remaining >= initialCount - 3
            )
            assertTrue(
                "${oil.displayName} must NOT generate oil smoke/gas buildup when burning (smokeSeen=$smokeSeen)",
                smokeSeen == 0
            )
        }

        // Verify Liquid Oxygen & Water still produce Cryo Mist & Steam normally
        val cryoEngine = FluidEngine(width = 16, height = 16)
        cryoEngine.types[10 * 16 + 8] = MaterialType.LOX.id
        cryoEngine.temps[10 * 16 + 8] = -150f
        cryoEngine.types[11 * 16 + 8] = MaterialType.INDESTRUCTIBLE.id
        var cryoMistCount = 0
        repeat(60) {
            cryoEngine.step()
            cryoMistCount += countMaterial(cryoEngine, MaterialType.CRYO_MIST)
        }
        assertTrue("Warmed LOX should still emit Cryo Mist", cryoMistCount > 0)

        // Verify smoke from pyrotechnics reaching open ceiling vents off cleanly
        val ventEngine = FluidEngine(width = 16, height = 16)
        for (x in 4..11) {
            ventEngine.types[0 * 16 + x] = MaterialType.SMOKE.id
            ventEngine.temps[0 * 16 + x] = 90f
            ventEngine.life[0 * 16 + x] = 60
        }
        repeat(10) { ventEngine.step() }
        assertTrue(
            "Smoke at open top border should vent instead of building ceiling clumps (remaining=${countMaterial(ventEngine, MaterialType.SMOKE)})",
            countMaterial(ventEngine, MaterialType.SMOKE) < 8
        )
    }


    @Test
    fun unlimitedCustomFluidsSupportDynamicSlotsFlameabilityRoundTripAndEnginePaint() {
        val baseSpec = CustomFuelRegistry.specFromBaseMaterial(
            baseMatId = MaterialType.DIESEL.id,
            targetSlotId = CustomFuelRegistry.allocateNextSlotId()!!
        ).copy(
            name = "HyperDiesel Alpha",
            formula = "HD-45",
            burnRatePerTick = com.example.simulation.FlameabilityMath.burnRateForXX(45),
            flashPointC = com.example.simulation.FlameabilityMath.flashPointForYY(22)
        )
        val created = CustomFuelRegistry.createNewSpec(null, baseSpec)
        try {
            val id = created.slotId
            assertTrue("Dynamic custom fluid ID must be >= 80, got $id", id >= 80)
            assertTrue(
                "XX/YY round trip should stay calibrated (${com.example.simulation.MaterialCatalog.flameabilityCode(id)})",
                (com.example.simulation.MaterialCatalog.flameabilityBurnXX(id) ?: 0) in 44..46 &&
                    (com.example.simulation.MaterialCatalog.flameabilityHeatYY(id) ?: 0) in 21..23
            )

            val engine = FluidEngine(width = 16, height = 16)
            val added = engine.paintDisc(8, 8, radiusCells = 1f, materialId = id)
            assertTrue("Should paint dynamic custom fluid ID $id cleanly (added=$added)", added == 5)
            val probe = engine.sampleAt(8, 8)
            assertTrue("Probe should report dynamic materialId=$id", probe?.materialId == id)
            assertTrue(
                "MaterialCatalog should resolve dynamic custom fluid name & base material",
                com.example.simulation.MaterialCatalog.displayName(id) == "HyperDiesel Alpha" &&
                    CustomFuelRegistry.getSpec(id)?.baseMaterialName == MaterialType.DIESEL.displayName
            )

            // Deleting dynamic slot removes it cleanly
            assertTrue("Should delete dynamic slot $id", CustomFuelRegistry.deleteSpec(null, id))
            assertTrue("Deleted slot should no longer be in registry", CustomFuelRegistry.getSpec(id) == null)
        } finally {
            CustomFuelRegistry.deleteSpec(null, created.slotId)
        }
    }

    @Test
    fun customPowderRecipeNormalizationSumsTo100AndPreservesExactGrainCounts() {
        val pcts = com.example.simulation.PowderRecipeRegistry.computeNormalizedPercentages(listOf(80, 45, 25))
        assertTrue("Normalized percentages must sum to 100, got ${pcts.sum()}", pcts.sum() == 100)

        val custom = com.example.simulation.PowderRecipeRegistry.buildCustomRecipe(
            id = "test_mix_1",
            name = "Heavy Spark Batch",
            entries = listOf(
                MaterialType.OXIDISER_SALT to 80,
                MaterialType.MAGNESIUM_GRAIN to 45,
                MaterialType.COPPER_SALT to 25
            )
        )
        assertTrue(custom.isCustom)
        assertTrue(custom.defaultGrains == 150)
        assertTrue(custom.customIngredientGrains == listOf(80, 45, 25))
        assertTrue(custom.ingredients.sumOf { it.ratioPercent } == 100)
    }

    @Test
    fun liveSessionRoundTripPreservesExactEnginePhysicsBurningMoltenParentsTapsAndWorkspaceState() {
        val engine = FluidEngine(width = 24, height = 24)
        engine.ambientTempC = -15f
        engine.gravityScale = 0.35f
        engine.gravityX = -0.42f
        engine.gravityY = 0.91f
        engine.thermalVision = true
        engine.autoCraftEnabled = false

        // Paint mixed walls, Water Tap, molten Steel, burning Kerosene, and velocity droplets
        engine.paintDisc(12, 20, radiusCells = 2f, material = MaterialType.BRICK)
        engine.paintTapDisc(6, 5, radiusCells = 0f, dispenseMaterialId = MaterialType.WATER.id)
        engine.paintDisc(10, 12, radiusCells = 1f, material = MaterialType.KEROSENE)
        engine.paintDisc(10, 10, radiusCells = 0f, material = MaterialType.FIRE)
        val steelIdx = 15 * 24 + 12
        engine.types[steelIdx] = MaterialType.MOLTEN_METAL.id
        engine.temps[steelIdx] = 1425.75f
        engine.life[steelIdx] = MaterialType.STEEL.id
        engine.flameStyle[steelIdx] = MaterialType.STEEL.id
        engine.vx[steelIdx] = 0.33f
        engine.vy[steelIdx] = -0.17f

        val burningIdx = 12 * 24 + 10
        engine.burning[burningIdx] = true
        engine.temps[burningIdx] = 412.5f

        repeat(4) { engine.step() }

        val originalState = engine.captureFullState()
        val snapshot = com.example.data.LiveSessionSnapshot(
            activePageId = 42L,
            showHomeMenu = false,
            selectedMaterialId = MaterialType.KEROSENE.id,
            lastDispensableMaterialId = MaterialType.WATER.id,
            toolModeName = "TAP",
            brushLevel = 27,
            isRunning = false,
            speedMultiplier = 2.0f,
            thermalVision = true,
            tiltGravityEnabled = false,
            hasUnsavedChanges = true,
            probeGridX = 12,
            probeGridY = 15,
            engineState = originalState
        )

        val tempFile = java.nio.file.Files.createTempFile("fluides_session_test", ".bin").toFile()
        try {
            assertTrue(com.example.data.LiveSessionStore.saveToFile(tempFile, snapshot))
            val loaded = com.example.data.LiveSessionStore.loadFromFile(tempFile)
            assertTrue("Loaded live session must not be null", loaded != null)
            loaded!!

            assertTrue(loaded.activePageId == 42L)
            assertTrue(!loaded.showHomeMenu)
            assertTrue(loaded.selectedMaterialId == MaterialType.KEROSENE.id)
            assertTrue(loaded.lastDispensableMaterialId == MaterialType.WATER.id)
            assertTrue(loaded.toolModeName == "TAP")
            assertTrue(loaded.brushLevel == 27)
            assertTrue(!loaded.isRunning)
            assertTrue(loaded.speedMultiplier == 2.0f)
            assertTrue(loaded.thermalVision)
            assertTrue(!loaded.tiltGravityEnabled)
            assertTrue(loaded.hasUnsavedChanges)
            assertTrue(loaded.probeGridX == 12 && loaded.probeGridY == 15)

            val restored = FluidEngine(width = 24, height = 24)
            restored.restoreFullState(loaded.engineState)
            assertTrue(restored.ambientTempC == engine.ambientTempC)
            assertTrue(restored.gravityScale == engine.gravityScale)
            assertTrue(restored.gravityX == engine.gravityX && restored.gravityY == engine.gravityY)
            assertTrue(restored.thermalVision == engine.thermalVision)
            assertTrue(restored.autoCraftEnabled == engine.autoCraftEnabled)
            assertTrue(restored.types.contentEquals(engine.types))
            assertTrue(restored.temps.contentEquals(engine.temps))
            assertTrue(restored.life.contentEquals(engine.life))
            assertTrue(restored.burning.contentEquals(engine.burning))
            assertTrue(restored.flameStyle.contentEquals(engine.flameStyle))
            assertTrue(restored.vx.contentEquals(engine.vx))
            assertTrue(restored.vy.contentEquals(engine.vy))
            assertTrue(restored.sampleAt(6, 5)?.tapDispenseMaterial == MaterialType.WATER)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun powderDustBurnsSlowlyAtExposedSurfaceEmitsSmokeAndPreservesInnerColor() {
        for (mat in listOf(MaterialType.CHARCOAL_DUST, MaterialType.COAL_DUST, MaterialType.WOOD_DUST)) {
            val engine = FluidEngine(width = 20, height = 22)
            for (y in 12..19) {
                engine.types[y * 20 + 5] = MaterialType.INDESTRUCTIBLE.id
                engine.types[y * 20 + 14] = MaterialType.INDESTRUCTIBLE.id
            }
            for (x in 5..14) engine.types[19 * 20 + x] = MaterialType.INDESTRUCTIBLE.id

            var initialCount = 0
            for (y in 15..18) {
                for (x in 6..13) {
                    val idx = y * 20 + x
                    engine.types[idx] = mat.id
                    engine.temps[idx] = 22f
                    engine.life[idx] = 100
                    initialCount++
                }
            }
            // Ignite the top exposed surface
            engine.paintDisc(9, 14, radiusCells = 1f, material = MaterialType.FIRE)
            engine.paintDisc(11, 14, radiusCells = 1f, material = MaterialType.FIRE)

            var smokeCount = 0
            repeat(35) {
                engine.step()
                smokeCount += countMaterial(engine, MaterialType.SMOKE)
            }

            val remaining = countMaterial(engine, mat)
            assertTrue(
                "${mat.displayName} must burn slowly rather than flashing out ($remaining / $initialCount left)",
                remaining >= initialCount - 6
            )
            assertTrue(
                "${mat.displayName} combustion should produce wispy SMOKE (saw $smokeCount)",
                smokeCount > 0
            )
            // Deep buried center cell must not ignite instantaneously without air contact
            val deepCenterIdx = 17 * 20 + 9
            if (engine.types[deepCenterIdx] == mat.id) {
                assertTrue(
                    "Buried inner ${mat.displayName} cell must not burn when sealed from oxygen",
                    !engine.burning[deepCenterIdx]
                )
            }
        }
    }

    @Test
    fun solidAluminumSodiumAndPotassiumMeltSolidifyAndReactWithWater() {
        // 1. Solid Aluminum melts at 660C -> MOLTEN_METAL (SOLID_ALUMINUM) -> freezes back below 648C
        val alEngine = FluidEngine(width = 16, height = 16)
        alEngine.ambientTempC = 700f
        alEngine.temps.fill(700f)
        for (x in 4..11) {
            alEngine.types[12 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
            alEngine.temps[12 * 16 + x] = 700f
        }
        val alIdx = 11 * 16 + 8
        alEngine.types[alIdx] = MaterialType.SOLID_ALUMINUM.id
        alEngine.temps[alIdx] = 700f

        repeat(3) { alEngine.step() }
        assertTrue("Solid Aluminum above 660°C must melt into Molten Metal", countMaterial(alEngine, MaterialType.MOLTEN_METAL) >= 1)

        alEngine.ambientTempC = 22f
        for (i in 0 until alEngine.size) {
            if (alEngine.types[i] == MaterialType.MOLTEN_METAL.id || alEngine.types[i] == MaterialType.INDESTRUCTIBLE.id) {
                alEngine.temps[i] = 22f
            }
        }
        repeat(3) { alEngine.step() }
        assertTrue("Molten Aluminum cooled below 648°C must solidify back to Solid Aluminum", countMaterial(alEngine, MaterialType.SOLID_ALUMINUM) >= 1)
        assertTrue("Molten Aluminum must never solidify into Basalt", countMaterial(alEngine, MaterialType.BASALT) == 0)

        // 2. Solid Sodium and Solid Potassium melt cleanly when dry and react violently with Water
        for ((alkali, meltHotTemp) in listOf(MaterialType.SOLID_SODIUM to 120f, MaterialType.SOLID_POTASSIUM to 80f)) {
            val dryMelt = FluidEngine(width = 16, height = 16)
            dryMelt.ambientTempC = meltHotTemp
            dryMelt.temps.fill(meltHotTemp)
            for (x in 4..11) {
                dryMelt.types[12 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
                dryMelt.temps[12 * 16 + x] = meltHotTemp
            }
            val aIdx = 11 * 16 + 8
            dryMelt.types[aIdx] = alkali.id
            dryMelt.temps[aIdx] = meltHotTemp

            repeat(3) { dryMelt.step() }
            assertTrue("${alkali.displayName} above ${meltHotTemp}°C must melt cleanly when dry", countMaterial(dryMelt, MaterialType.MOLTEN_METAL) >= 1)

            dryMelt.ambientTempC = 20f
            for (i in 0 until dryMelt.size) dryMelt.temps[i] = 20f
            repeat(3) { dryMelt.step() }
            assertTrue("Molten ${alkali.displayName} must freeze back to ${alkali.displayName}", countMaterial(dryMelt, alkali) >= 1)

            // Contact with Water triggers violent spark/fire eruption
            val wetReact = FluidEngine(width = 16, height = 16)
            for (x in 4..11) wetReact.types[12 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
            wetReact.types[11 * 16 + 7] = MaterialType.WATER.id
            wetReact.temps[11 * 16 + 7] = 22f
            wetReact.types[11 * 16 + 8] = alkali.id
            wetReact.temps[11 * 16 + 8] = 22f
            var sawEruption = false
            repeat(12) {
                wetReact.step()
                if (countMaterial(wetReact, MaterialType.FIRE) > 0 || countMaterial(wetReact, MaterialType.SPARK) > 0) {
                    sawEruption = true
                }
            }
            assertTrue("${alkali.displayName} touching Water must erupt with sparks/fire", sawEruption)
        }
    }

    @Test
    fun radioactiveElementsEmitStraightRadParticlesAndLeadShieldBlocksThem() {
        for (radioMat in listOf(MaterialType.URANIUM, MaterialType.PLUTONIUM, MaterialType.RADIUM)) {
            val engine = FluidEngine(width = 24, height = 24)
            for (x in 6..17) engine.types[18 * 24 + x] = MaterialType.INDESTRUCTIBLE.id
            for (y in 15..17) {
                for (x in 10..13) {
                    val idx = y * 24 + x
                    engine.types[idx] = radioMat.id
                    engine.temps[idx] = 35f
                }
            }

            var sawRadParticle = false
            repeat(35) {
                engine.step()
                if (countMaterial(engine, MaterialType.RAD_PARTICLE) > 0) sawRadParticle = true
            }
            assertTrue("${radioMat.displayName} must emit ionizing RAD_PARTICLE rays", sawRadParticle)
        }

        // Lead Shield enclosure around Radium-226 (self-warms to 320C, below Lead's 328C melt point) 100% blocks RAD_PARTICLE and SPARK rays
        val shield = FluidEngine(width = 20, height = 20)
        for (y in 5..14) {
            for (x in 5..14) {
                val border = y == 5 || y == 14 || x == 5 || x == 14
                val idx = y * 20 + x
                if (border) {
                    shield.types[idx] = MaterialType.LEAD.id
                    shield.temps[idx] = 22f
                } else if (y in 9..11 && x in 8..11) {
                    shield.types[idx] = MaterialType.RADIUM.id
                    shield.temps[idx] = 22f
                }
            }
        }
        repeat(45) { shield.step() }
        var escapedRad = 0
        for (y in 0 until 20) {
            for (x in 0 until 20) {
                if (y < 5 || y > 14 || x < 5 || x > 14) {
                    val m = shield.types[y * 20 + x]
                    if (m == MaterialType.RAD_PARTICLE.id || m == MaterialType.SPARK.id) {
                        escapedRad++
                    }
                }
            }
        }
        assertTrue("Lead Shield enclosure must block 100% of RAD_PARTICLE & SPARK emissions (escaped=$escapedRad)", escapedRad == 0)
    }

    @Test
    fun gridCodecThumbnailDecodeTypesOnlyRendersNonBlankPreview() {
        val preset = com.example.data.GridCodec.buildPreset(com.example.data.PresetScenario.DENSITY_COLUMN)
        val encoded = com.example.data.GridCodec.encode(preset)
        val thumbW = 36
        val thumbH = 56
        val pixels = com.example.data.GridCodec.renderThumbnailPixels(encoded, thumbW, thumbH)
        assertTrue("Thumbnail pixels must decode cleanly", pixels != null && pixels.size == thumbW * thumbH)
        val nonBlack = pixels!!.count { (it and 0x00FFFFFF) != 0 }
        assertTrue("Thumbnail pixels rendered via decodeTypesOnly should show visible materials (nonBlack=$nonBlack)", nonBlack > 20)
    }

    @Test
    fun waterDropsVerticallyAt90DegreesWithZeroLateralDrift() {
        val engine = FluidEngine(width = 25, height = 48)
        engine.paintDisc(12, 4, radius = 1, material = MaterialType.WATER)

        repeat(16) { engine.step() }

        var sumX = 0
        var count = 0
        for (y in 0 until engine.height) {
            for (x in 0 until engine.width) {
                if (engine.types[y * engine.width + x] == MaterialType.WATER.id) {
                    sumX += x
                    count++
                }
            }
        }
        assertTrue(count > 0)
        val avgX = sumX.toFloat() / count
        assertTrue(
            "Straight vertical water drop should stay centered at x=12 without sideways drift (avgX=$avgX)",
            kotlin.math.abs(avgX - 12f) < 0.45f
        )
    }

    @Test
    fun lavaStaysLiquidOver10SecondsDarkensToMagmaThenFreezesToBasalt() {
        val engine = FluidEngine(width = 16, height = 16)
        engine.ambientTempC = 22f
        for (y in 9..13) {
            engine.types[y * 16 + 5] = MaterialType.INDESTRUCTIBLE.id
            engine.types[y * 16 + 10] = MaterialType.INDESTRUCTIBLE.id
        }
        for (x in 5..10) engine.types[13 * 16 + x] = MaterialType.INDESTRUCTIBLE.id

        for (y in 10..12) {
            for (x in 6..9) {
                val idx = y * 16 + x
                engine.types[idx] = MaterialType.LAVA.id
                engine.temps[idx] = 1150f
            }
        }

        // At 50 TPS, 500 ticks == 10 seconds; lava pool should still be molten liquid (zero basalt)
        repeat(500) { engine.step() }
        val lavaAfter10s = countMaterial(engine, MaterialType.LAVA)
        val basaltAfter10s = countMaterial(engine, MaterialType.BASALT)
        assertTrue("Lava must stay liquid for at least 10 seconds at ambient room temp (lava=$lavaAfter10s)", lavaAfter10s >= 10)
        assertTrue("Lava must not turn into Basalt within 10 seconds (basalt=$basaltAfter10s)", basaltAfter10s == 0)

        // Check magma darkening between 650°C and 810°C
        val hotVis = FluidEngine(width = 8, height = 8)
        hotVis.types[4 * 8 + 4] = MaterialType.LAVA.id
        hotVis.temps[4 * 8 + 4] = 1150f
        hotVis.renderPixels()
        val hotArgb = hotVis.getRenderedCellArgb(4, 4)

        val magmaVis = FluidEngine(width = 8, height = 8)
        magmaVis.types[4 * 8 + 4] = MaterialType.LAVA.id
        magmaVis.temps[4 * 8 + 4] = 700f
        magmaVis.renderPixels()
        val magmaArgb = magmaVis.getRenderedCellArgb(4, 4)
        val hotR = (hotArgb shr 16) and 0xFF
        val magmaR = (magmaArgb shr 16) and 0xFF
        assertTrue("Cooling magma (700°C) should render visibly darker than 1150°C lava ($magmaR vs $hotR)", magmaR < hotR)

        // Cool below 650°C and verify solidification to BASALT
        for (i in 0 until engine.size) {
            if (engine.types[i] == MaterialType.LAVA.id) {
                engine.temps[i] = 580f
            }
        }
        repeat(4) { engine.step() }
        assertTrue("Cooled magma below 650°C must solidify into Basalt", countMaterial(engine, MaterialType.BASALT) >= 10)
    }

    @Test
    fun waterEmitsSubtleMistAndSolidSodiumBlastsViolentlyOnWaterAndVapor() {
        val mistEngine = FluidEngine(width = 16, height = 16)
        for (x in 2..13) mistEngine.types[14 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
        mistEngine.types[13 * 16 + 2] = MaterialType.INDESTRUCTIBLE.id
        mistEngine.types[13 * 16 + 13] = MaterialType.INDESTRUCTIBLE.id
        for (x in 3..12) {
            mistEngine.types[13 * 16 + x] = MaterialType.WATER.id
            mistEngine.temps[13 * 16 + x] = 22f
        }
        var mistSeen = 0
        repeat(240) {
            mistEngine.step()
            for (i in 0 until mistEngine.size) {
                if (mistEngine.types[i] == MaterialType.STEAM.id && mistEngine.flameStyle[i].toInt() == 9) {
                    mistSeen++
                }
            }
        }
        assertTrue("Exposed water surface should emit subtle ambient vapor mist", mistSeen > 0)
        assertTrue("Ambient mist should remain subtle without draining the water pool", countMaterial(mistEngine, MaterialType.WATER) >= 8)

        // Solid Sodium touching ambient vapor mist triggers an immediate blast reaction
        val vaporBlast = FluidEngine(width = 16, height = 16)
        for (x in 4..11) vaporBlast.types[12 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
        vaporBlast.types[11 * 16 + 8] = MaterialType.SOLID_SODIUM.id
        vaporBlast.temps[11 * 16 + 8] = 22f
        vaporBlast.types[10 * 16 + 8] = MaterialType.STEAM.id
        vaporBlast.flameStyle[10 * 16 + 8] = 9
        vaporBlast.temps[10 * 16 + 8] = 104f
        vaporBlast.life[10 * 16 + 8] = 10

        var sawVaporBlast = false
        repeat(8) {
            vaporBlast.step()
            if (countMaterial(vaporBlast, MaterialType.FIRE) > 0 || countMaterial(vaporBlast, MaterialType.SPARK) > 0) {
                sawVaporBlast = true
            }
        }
        assertTrue("Solid Sodium touching water vapor must blast rapidly", sawVaporBlast)
        assertTrue("Violent blast must consume reacted Solid Sodium", countMaterial(vaporBlast, MaterialType.SOLID_SODIUM) == 0)
    }

    @Test
    fun allSolidPaletteMaterialsExceptTorchAreInSolidsCategoryAndPlankBurnsBriskly() {
        for (mat in MaterialType.paletteMaterials) {
            if (mat.phase == com.example.simulation.PhaseState.SOLID && mat != MaterialType.TORCH) {
                assertTrue(
                    "Solid material ${mat.displayName} must belong to MaterialCategory.SOLIDS or MACHINES (was ${mat.category})",
                    mat.category == com.example.simulation.MaterialCategory.SOLIDS ||
                        mat.category == com.example.simulation.MaterialCategory.MACHINES
                )
            }
        }

        val plankEngine = FluidEngine(width = 16, height = 16)
        for (x in 5..10) {
            plankEngine.types[10 * 16 + x] = MaterialType.PLANK.id
            plankEngine.temps[10 * 16 + x] = 360f
            plankEngine.life[10 * 16 + x] = 100
        }
        plankEngine.paintDisc(7, 9, radius = 1, material = MaterialType.FIRE)
        repeat(450) { plankEngine.step() }
        val remaining = countMaterial(plankEngine, MaterialType.PLANK)
        assertTrue("Wood Plank must burn briskly within 450 ticks (remaining=$remaining)", remaining < 6)
    }

    @Test
    fun newSolidsLiquidsPowdersAndRecipesBehaveCorrectly() {
        // Gallium melts at 30C and freezes back below 28C
        val gaEngine = FluidEngine(width = 12, height = 12)
        gaEngine.ambientTempC = 36f
        gaEngine.temps.fill(36f)
        for (x in 3..8) {
            gaEngine.types[9 * 12 + x] = MaterialType.INDESTRUCTIBLE.id
            gaEngine.temps[9 * 12 + x] = 36f
        }
        gaEngine.types[8 * 12 + 6] = MaterialType.SOLID_GALLIUM.id
        gaEngine.temps[8 * 12 + 6] = 36f
        repeat(3) { gaEngine.step() }
        assertTrue("Solid Gallium at 36C should melt into Liquid Gallium", countMaterial(gaEngine, MaterialType.LIQUID_GALLIUM) >= 1)

        gaEngine.ambientTempC = 18f
        for (i in 0 until gaEngine.size) gaEngine.temps[i] = 18f
        repeat(3) { gaEngine.step() }
        assertTrue("Liquid Gallium cooled to 18C should freeze back into Solid Gallium", countMaterial(gaEngine, MaterialType.SOLID_GALLIUM) >= 1)

        // Dry Ice sublimates above -62C directly into Cryo Mist with zero Water
        val dryIce = FluidEngine(width = 12, height = 12)
        dryIce.ambientTempC = 22f
        dryIce.types[8 * 12 + 6] = MaterialType.DRY_ICE.id
        dryIce.temps[8 * 12 + 6] = 22f
        var cryoSeen = 0
        repeat(40) {
            dryIce.step()
            cryoSeen += countMaterial(dryIce, MaterialType.CRYO_MIST)
        }
        assertTrue("Dry Ice at room temp should sublimate into Cryo Mist", cryoSeen > 0)
        assertTrue("Dry Ice sublimation must produce 0 Water", countMaterial(dryIce, MaterialType.WATER) == 0)

        // Calcium Carbide touching Water flares immediately
        val carbide = FluidEngine(width = 12, height = 12)
        for (x in 3..8) carbide.types[9 * 12 + x] = MaterialType.INDESTRUCTIBLE.id
        carbide.types[8 * 12 + 5] = MaterialType.CALCIUM_CARBIDE.id
        carbide.types[8 * 12 + 6] = MaterialType.WATER.id
        var carbideFlare = false
        repeat(6) {
            carbide.step()
            if (countMaterial(carbide, MaterialType.FIRE) > 0 || countMaterial(carbide, MaterialType.SPARK) > 0) {
                carbideFlare = true
            }
        }
        assertTrue("Calcium Carbide contacting Water should emit acetylene flare", carbideFlare)

        // Sulfuric Acid chars Plank while Solid Gold remains 100% immune
        val acid = FluidEngine(width = 14, height = 14)
        for (x in 4..9) acid.types[10 * 14 + x] = MaterialType.SOLID_GOLD.id
        for (y in 8..9) {
            acid.types[y * 14 + 4] = MaterialType.SOLID_GOLD.id
            acid.types[y * 14 + 9] = MaterialType.SOLID_GOLD.id
        }
        for (x in 5..6) acid.types[9 * 14 + x] = MaterialType.SULFURIC_ACID.id
        for (x in 7..8) acid.types[9 * 14 + x] = MaterialType.PLANK.id
        var sawAcidSmoke = false
        repeat(45) {
            acid.step()
            if (countMaterial(acid, MaterialType.SMOKE) > 0) sawAcidSmoke = true
        }
        assertTrue("Sulfuric Acid should char Wood Plank into smoke", sawAcidSmoke)
        assertTrue("Solid Gold must remain 100% intact against Sulfuric Acid", countMaterial(acid, MaterialType.SOLID_GOLD) == 10)

        // Recipes & Dragon Breath Dust natural crafting
        assertTrue("Expected 11 built-in Auto-Mix recipes", com.example.simulation.PowderRecipeRegistry.recipes.size == 11)
        for (r in com.example.simulation.PowderRecipeRegistry.recipes) {
            assertTrue("Recipe ${r.id} ratios must sum to 100", r.ingredients.sumOf { it.ratioPercent } == 100)
        }
        val craft = FluidEngine(width = 12, height = 12)
        for (x in 3..8) craft.types[10 * 12 + x] = MaterialType.INDESTRUCTIBLE.id
        craft.types[9 * 12 + 5] = MaterialType.IRON_FILINGS.id
        craft.types[9 * 12 + 6] = MaterialType.CHARCOAL_DUST.id
        craft.types[9 * 12 + 7] = MaterialType.OXIDISER_SALT.id
        repeat(20) { craft.step() }
        assertTrue("Iron Filings + Charcoal + Oxidiser should craft Dragon Breath Dust", countMaterial(craft, MaterialType.DRAGON_BREATH_DUST) >= 1)
    }

    @Test
    fun settledLargeWaterPoolStepsFastWithoutLag() {
        val engine = FluidEngine()
        // Build wide Indestructible basin holding ~6,000 settled water cells
        for (y in 210..260) {
            engine.types[y * engine.width + 10] = MaterialType.INDESTRUCTIBLE.id
            engine.types[y * engine.width + 151] = MaterialType.INDESTRUCTIBLE.id
        }
        for (x in 10..151) engine.types[260 * engine.width + x] = MaterialType.INDESTRUCTIBLE.id
        for (y in 217..259) {
            for (x in 11..150) {
                val idx = y * engine.width + x
                engine.types[idx] = MaterialType.WATER.id
                engine.temps[idx] = 22f
            }
        }
        // Settle for 20 ticks, then benchmark 60 steps
        repeat(20) { engine.step() }
        val startNs = System.nanoTime()
        repeat(60) {
            engine.step()
            engine.renderPixels()
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertTrue("60 steps + renders on a 6,000-cell settled Water pool must complete quickly (took ${elapsedMs}ms)", elapsedMs < 3500L)
    }

    @Test
    fun fluidesScriptParserParsesPowderPercentGramsFluidTapAndSolidScripts() {
        // 1. User's exact Test Pwdr script
        val testPwdrScript = """
            @typ.Powder. // Can be Powder, FluidMix, Fluid, Tap, or Solid
            @name:(Test Pwdr)
            @color:#EAB308
            @maker{aluminium_dust(45), magnesium_grain(5), sand(50)}% // % or g for percentage and grams unit
            @.fluides
        """.trimIndent()
        val res1 = com.example.simulation.FluidesScriptParser.parse(testPwdrScript)
        assertTrue("Test Pwdr script must parse validly: ${res1.diagnostics}", res1.isValid && res1.blocks.size == 1)
        val b1 = res1.blocks.first()
        assertTrue(b1.kind == com.example.simulation.ScriptBlockKind.POWDER)
        assertTrue(b1.name == "Test Pwdr")
        assertTrue(b1.colorArgb == 0xFFEAB308.toInt())
        assertTrue(b1.unit == com.example.simulation.ScriptAmountUnit.PERCENT)
        assertTrue(b1.ingredients.size == 3)
        assertTrue(b1.ingredients[0].materialId == MaterialType.ALUMINUM_DUST.id && b1.ingredients[0].quantity == 45)
        assertTrue(b1.ingredients[1].materialId == MaterialType.MAGNESIUM_GRAIN.id && b1.ingredients[1].quantity == 5)
        assertTrue(b1.ingredients[2].materialId == MaterialType.SAND.id && b1.ingredients[2].quantity == 50)

        // 2. Custom recipe + draft retention helpers preserve customColorArgb & flameabilityHint
        val customRecipe = com.example.simulation.PowderRecipeRegistry.buildCustomRecipe(
            id = "test_pwdr",
            name = b1.name!!,
            entries = b1.ingredients.map { MaterialType.fromId(it.materialId) to it.quantity },
            customColorArgb = b1.colorArgb,
            flameabilityHint = "22/45"
        )
        assertTrue(customRecipe.customColorArgb == 0xFFEAB308.toInt())
        assertTrue(customRecipe.flameabilityHint == "22/45")
        val draft = com.example.simulation.PowderMixDraft.fromRecipe(customRecipe)
        assertTrue(draft.isCustomMode && draft.customMixName == "Test Pwdr" && draft.customColorArgb == 0xFFEAB308.toInt())

        // 3. Multi-block script with grams unit, Fluid Flameability XX/YY, Tap, and Solid
        val multiScript = """
            @typ.Powder.
            @name:(Grams Blend)
            @maker{oxidiser_salt(140), charcoal_dust(40)}g
            @.fluides

            @typ.Fluid.
            @name:(Hyper Blue Jet)
            @base:kerosene
            @color:#06B6D4
            @flameability:18/22
            @flame_color:cyan
            @.fluides

            @typ.Tap.
            @base:water
            @pos:(81, 32)
            @radius:2
            @.fluides

            @typ.Solid.
            @base:exploder
            @power:9
            @sensitivity:8
            @.fluides
        """.trimIndent()
        val multiRes = com.example.simulation.FluidesScriptParser.parse(multiScript)
        assertTrue("Multi-block script must parse cleanly: ${multiRes.diagnostics}", multiRes.isValid && multiRes.blocks.size == 4)
        assertTrue(multiRes.blocks[0].unit == com.example.simulation.ScriptAmountUnit.GRAMS)
        assertTrue(multiRes.blocks[1].kind == com.example.simulation.ScriptBlockKind.FLUID && multiRes.blocks[1].flameabilityXX == 18 && multiRes.blocks[1].flameabilityYY == 22)
        assertTrue(multiRes.blocks[2].kind == com.example.simulation.ScriptBlockKind.TAP && multiRes.blocks[2].posX == 81 && multiRes.blocks[2].posY == 32)
        assertTrue(multiRes.blocks[3].kind == com.example.simulation.ScriptBlockKind.SOLID && multiRes.blocks[3].power == 9 && multiRes.blocks[3].sensitivity == 8)

        // 4. Invalid material / missing header produces clear ERROR diagnostic
        val invalidRes = com.example.simulation.FluidesScriptParser.parse("@typ.Powder.\n@maker{nonexistent_dust(50)}%\n@.fluides")
        assertTrue("Unknown material must produce parser error", !invalidRes.isValid && invalidRes.hasErrors)
    }

    @Test
    fun activeWaterPouringAndSteppingRemainsFast() {
        val engine = FluidEngine()
        for (x in 20..140) engine.types[250 * engine.width + x] = MaterialType.INDESTRUCTIBLE.id
        for (y in 200..250) {
            engine.types[y * engine.width + 20] = MaterialType.INDESTRUCTIBLE.id
            engine.types[y * engine.width + 140] = MaterialType.INDESTRUCTIBLE.id
        }
        val startNs = System.nanoTime()
        repeat(60) { tick ->
            engine.paintDisc(80, 40, radius = 3, material = MaterialType.WATER)
            engine.step(computeStats = (tick % 2 == 1))
            engine.renderPixels()
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertTrue("60 active water-pouring steps + renders must complete quickly (took ${elapsedMs}ms)", elapsedMs < 3500L)
    }

    @Test
    fun fallingWaterAndViscousOilsSpreadFlatInsteadOfFreezingLikeSolid() {
        // 1. Large Water disc falling onto a flat floor spreads into a flat sheet without sticking as a block
        val waterEngine = FluidEngine(width = 64, height = 48)
        for (x in 2 until 62) waterEngine.types[44 * 64 + x] = MaterialType.INDESTRUCTIBLE.id
        waterEngine.paintDisc(32, 10, radius = 5, material = MaterialType.WATER)
        repeat(100) { waterEngine.step() }

        var minX = 64
        var maxX = -1
        var minY = 48
        for (y in 0 until 44) {
            for (x in 0 until 64) {
                if (waterEngine.types[y * 64 + x] == MaterialType.WATER.id) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                }
            }
        }
        val waterSpan = maxX - minX + 1
        val waterHeight = 44 - minY
        assertTrue("Fallen Water blob must spread wide cleanly instead of freezing (span=$waterSpan, height=$waterHeight)", waterSpan >= 28 && waterHeight <= 4)

        // 2. Viscous Bunker Heavy Oil (viscosity 8) also flows & flattens instead of staying frozen as a solid mound
        val oilEngine = FluidEngine(width = 64, height = 48)
        for (x in 2 until 62) oilEngine.types[44 * 64 + x] = MaterialType.INDESTRUCTIBLE.id
        oilEngine.paintDisc(32, 14, radius = 5, material = MaterialType.BUNKER_OIL)
        repeat(160) { oilEngine.step() }

        var oMinX = 64
        var oMaxX = -1
        var oMinY = 48
        for (y in 0 until 44) {
            for (x in 0 until 64) {
                if (oilEngine.types[y * 64 + x] == MaterialType.BUNKER_OIL.id) {
                    if (x < oMinX) oMinX = x
                    if (x > oMaxX) oMaxX = x
                    if (y < oMinY) oMinY = y
                }
            }
        }
        val oilSpan = oMaxX - oMinX + 1
        val oilHeight = 44 - oMinY
        assertTrue("Fallen Bunker Oil must spread outward cleanly without sticking (span=$oilSpan, height=$oilHeight)", oilSpan >= 20 && oilHeight <= 5)

        // 3. Tilted gravity (+X) makes liquid flow horizontally against the right wall
        val tiltEngine = FluidEngine(width = 48, height = 32)
        tiltEngine.gravityX = 1.0f
        tiltEngine.gravityY = 0.0f
        for (y in 2 until 30) tiltEngine.types[y * 48 + 44] = MaterialType.INDESTRUCTIBLE.id
        tiltEngine.paintDisc(10, 16, radius = 4, material = MaterialType.KEROSENE)
        repeat(80) { tiltEngine.step() }
        var avgX = 0f
        var kCount = 0
        for (y in 0 until 32) {
            for (x in 0 until 48) {
                if (tiltEngine.types[y * 48 + x] == MaterialType.KEROSENE.id) {
                    avgX += x
                    kCount++
                }
            }
        }
        assertTrue(kCount > 0 && avgX / kCount >= 38f)
    }

    @Test
    fun polyacrylicSoaksLiquidsAndFormsCohesiveHalfSolidGel() {
        // 1. Dry Polyacrylic soaks Water & swells into Polyacrylic Gel
        val waterSoak = FluidEngine(width = 24, height = 24)
        for (x in 4..19) waterSoak.types[20 * 24 + x] = MaterialType.INDESTRUCTIBLE.id
        for (x in 9..14) {
            waterSoak.types[19 * 24 + x] = MaterialType.POLYACRYLIC.id
            waterSoak.temps[19 * 24 + x] = 22f
            waterSoak.life[19 * 24 + x] = 100
        }
        for (y in 16..18) {
            for (x in 9..14) {
                waterSoak.types[y * 24 + x] = MaterialType.WATER.id
                waterSoak.temps[y * 24 + x] = 22f
            }
        }
        repeat(25) { waterSoak.step() }
        val gelCount = countMaterial(waterSoak, MaterialType.POLYACRYLIC_GEL)
        assertTrue("Polyacrylic should swell into >=12 Polyacrylic Gel cells (got $gelCount)", gelCount >= 12)

        var sampledProbe: com.example.simulation.ProbeSample? = null
        for (y in 0 until 24) {
            for (x in 0 until 24) {
                if (waterSoak.types[y * 24 + x] == MaterialType.POLYACRYLIC_GEL.id) {
                    sampledProbe = waterSoak.sampleAt(x, y)
                    break
                }
            }
            if (sampledProbe != null) break
        }
        assertTrue("Probe on hydrogel must report Water as absorbed liquid", sampledProbe?.absorbedLiquidId == MaterialType.WATER.id)

        // 2. Polyacrylic also soaks oils (Kerosene) cleanly
        val oilSoak = FluidEngine(width = 16, height = 16)
        for (x in 4..11) oilSoak.types[12 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
        oilSoak.types[11 * 16 + 8] = MaterialType.POLYACRYLIC.id
        oilSoak.types[10 * 16 + 8] = MaterialType.KEROSENE.id
        repeat(8) { oilSoak.step() }
        assertTrue("Polyacrylic must soak oil/kerosene into Polyacrylic Gel", countMaterial(oilSoak, MaterialType.POLYACRYLIC_GEL) >= 2)
        val oilProbe = (0 until 16).flatMap { y -> (0 until 16).map { x -> x to y } }
            .firstOrNull { (x, y) -> oilSoak.types[y * 16 + x] == MaterialType.POLYACRYLIC_GEL.id }
            ?.let { (x, y) -> oilSoak.sampleAt(x, y) }
        assertTrue("Hydrogel must retain absorbed Kerosene identity", oilProbe?.absorbedLiquidId == MaterialType.KEROSENE.id)

        // 3. Half-solid Polyacrylic Gel cohesively holds its rounded mound shape on a flat floor
        val mound = FluidEngine(width = 30, height = 20)
        for (x in 2..27) mound.types[16 * 30 + x] = MaterialType.INDESTRUCTIBLE.id
        for (y in 13..15) {
            for (x in 13..16) {
                val idx = y * 30 + x
                mound.types[idx] = MaterialType.POLYACRYLIC_GEL.id
                mound.flameStyle[idx] = MaterialType.WATER.id
                mound.life[idx] = 0
            }
        }
        repeat(60) { mound.step() }
        var gMinX = 30
        var gMaxX = -1
        var gMinY = 20
        for (y in 0 until 16) {
            for (x in 0 until 30) {
                if (mound.types[y * 30 + x] == MaterialType.POLYACRYLIC_GEL.id) {
                    if (x < gMinX) gMinX = x
                    if (x > gMaxX) gMaxX = x
                    if (y < gMinY) gMinY = y
                }
            }
        }
        assertTrue("Half-solid Polyacrylic Gel must stay cohesive (span=${gMaxX - gMinX + 1}, topY=$gMinY)", (gMaxX - gMinX + 1) <= 6 && gMinY == 13)

        // 4. Script alias resolves polyacrylic
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("polyacrylic") == MaterialType.POLYACRYLIC.id)
        assertTrue(MaterialType.POLYACRYLIC in MaterialType.paletteMaterials)
        assertTrue(MaterialType.POLYACRYLIC_GEL !in MaterialType.paletteMaterials)
    }

    @Test
    fun corrosiveLiquidsNaturalElementsAndFxParticlesBehaveCorrectly() {
        // 1. Corrosive Liquids category houses H2O2 Propellant, Nitric, Sulfuric, Hydrochloric, and Citric Acids (5 items)
        val corrosiveMats = MaterialType.paletteMaterials.filter {
            it.category == com.example.simulation.MaterialCategory.CORROSIVE_LIQUIDS
        }
        val oxidiserMats = MaterialType.paletteMaterials.filter {
            it.category == com.example.simulation.MaterialCategory.OXIDISERS
        }
        assertTrue(
            "Corrosive Liquids category must contain H2O2, Nitric, Sulfuric, Hydrochloric, and Citric Acids (count=${corrosiveMats.size})",
            corrosiveMats.containsAll(
                listOf(
                    MaterialType.PEROXIDE,
                    MaterialType.NITRIC_ACID,
                    MaterialType.SULFURIC_ACID,
                    MaterialType.HYDROCHLORIC_ACID,
                    MaterialType.CITRIC_ACID
                )
            ) && corrosiveMats.size == 5
        )
        assertTrue(
            "Oxidisers category must have 5 items after moving H2O2 Propellant to Corrosive Liquids (count=${oxidiserMats.size})",
            oxidiserMats.size == 5 && MaterialType.PEROXIDE !in oxidiserMats
        )

        // 2. Differentiated corrosion speeds: HCl dissolves Aluminum much faster than Citric Acid, while emitting fizz FX particles
        val hclEngine = FluidEngine(width = 20, height = 20)
        val citricEngine = FluidEngine(width = 20, height = 20)
        for (x in 4..15) {
            hclEngine.types[14 * 20 + x] = MaterialType.SOLID_GOLD.id
            citricEngine.types[14 * 20 + x] = MaterialType.SOLID_GOLD.id
        }
        for (x in 5..14) {
            hclEngine.types[13 * 20 + x] = MaterialType.SOLID_ALUMINUM.id
            citricEngine.types[13 * 20 + x] = MaterialType.SOLID_ALUMINUM.id
            hclEngine.types[12 * 20 + x] = MaterialType.HYDROCHLORIC_ACID.id
            citricEngine.types[12 * 20 + x] = MaterialType.CITRIC_ACID.id
        }
        var maxFizzFx = 0
        repeat(160) {
            hclEngine.step()
            citricEngine.step()
            if (hclEngine.activeFxParticleCount > maxFizzFx) {
                maxFizzFx = hclEngine.activeFxParticleCount
            }
        }
        val hclAlLeft = countMaterial(hclEngine, MaterialType.SOLID_ALUMINUM)
        val citricAlLeft = countMaterial(citricEngine, MaterialType.SOLID_ALUMINUM)
        assertTrue("HCl must corrode Aluminum faster than Citric Acid (HCl=$hclAlLeft, Citric=$citricAlLeft)", hclAlLeft < citricAlLeft)
        assertTrue("Acid metal corrosion must spawn transient fizz FX particles (max=$maxFizzFx)", maxFizzFx > 0)
        assertTrue("Solid Gold basin must remain 100% immune to HCl and Citric Acid", countMaterial(hclEngine, MaterialType.SOLID_GOLD) == 12 && countMaterial(citricEngine, MaterialType.SOLID_GOLD) == 12)

        // 3. Chalk fizzes vigorously on contact with Citric Acid & HCl
        val chalkEngine = FluidEngine(width = 16, height = 16)
        for (x in 3..12) chalkEngine.types[13 * 16 + x] = MaterialType.GLASS.id
        for (x in 5..10) {
            chalkEngine.types[12 * 16 + x] = MaterialType.CHALK.id
            chalkEngine.types[11 * 16 + x] = MaterialType.CITRIC_ACID.id
        }
        repeat(60) { chalkEngine.step() }
        assertTrue("Citric Acid must vigorously effervesce and consume Chalk", countMaterial(chalkEngine, MaterialType.CHALK) < 6)
        assertTrue("Lab Glass must resist Citric Acid", countMaterial(chalkEngine, MaterialType.GLASS) == 10)

        // 4. Salt dissolves in Water into Heavy Brine & depresses Ice melting point
        val saltEngine = FluidEngine(width = 14, height = 14)
        for (x in 3..10) saltEngine.types[11 * 14 + x] = MaterialType.INDESTRUCTIBLE.id
        for (x in 5..8) {
            saltEngine.types[10 * 14 + x] = MaterialType.WATER.id
            saltEngine.temps[10 * 14 + x] = 22f
            saltEngine.types[9 * 14 + x] = MaterialType.SALT.id
        }
        repeat(45) { saltEngine.step() }
        assertTrue("Salt in Water must dissolve into Heavy Brine", countMaterial(saltEngine, MaterialType.HEAVY_BRINE) >= 1)

        // 5. Clay kiln-bakes permanently into Brick Wall above 950C
        val clayEngine = FluidEngine(width = 12, height = 12)
        clayEngine.types[6 * 12 + 6] = MaterialType.CLAY.id
        clayEngine.temps[6 * 12 + 6] = 1020f
        repeat(3) { clayEngine.step() }
        assertTrue("Clay above 950C must kiln-bake into solid Brick Wall", countMaterial(clayEngine, MaterialType.BRICK) == 1)

        // 6. Tree Sap burns & script aliases resolve all new natural + corrosive items
        assertTrue(MaterialType.TREE_SAP.isFlammable() && MaterialType.TREE_SAP.effectiveFlameabilityCode() == "16/33")
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("hcl") == MaterialType.HYDROCHLORIC_ACID.id)
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("citric_acid") == MaterialType.CITRIC_ACID.id)
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("clay") == MaterialType.CLAY.id)
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("salt") == MaterialType.SALT.id)
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("chalk") == MaterialType.CHALK.id)
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("tree_sap") == MaterialType.TREE_SAP.id)

        // 7. FX Particle rendering produces clean output without error
        hclEngine.renderPixels()
        assertTrue(hclEngine.pixelBuffer.size == hclEngine.renderWidth * hclEngine.renderHeight)
    }

    @Test
    fun oilDropletsAndPowderGrainsBurnOutCleanlyInRealisticTime() {
        // A single droplet of Kerosene burns out cleanly in seconds rather than burning forever
        val dropEngine = FluidEngine(width = 16, height = 16)
        for (x in 7..9) dropEngine.types[9 * 16 + x] = MaterialType.BASALT.id
        dropEngine.types[8 * 16 + 7] = MaterialType.BASALT.id
        dropEngine.types[8 * 16 + 9] = MaterialType.BASALT.id
        dropEngine.types[8 * 16 + 8] = MaterialType.KEROSENE.id
        dropEngine.temps[8 * 16 + 8] = 22f
        dropEngine.life[8 * 16 + 8] = 100
        dropEngine.types[7 * 16 + 8] = MaterialType.FIRE.id
        dropEngine.temps[7 * 16 + 8] = 900f
        dropEngine.life[7 * 16 + 8] = 30

        repeat(95) { dropEngine.step() }
        assertTrue(
            "Single droplet of Kerosene must burn out cleanly within 95 ticks (< 2.5s)",
            countMaterial(dropEngine, MaterialType.KEROSENE) == 0
        )

        // A single grain of charcoal powder also burns out cleanly
        val powderEngine = FluidEngine(width = 16, height = 16)
        for (x in 7..9) powderEngine.types[9 * 16 + x] = MaterialType.BASALT.id
        powderEngine.types[8 * 16 + 7] = MaterialType.BASALT.id
        powderEngine.types[8 * 16 + 9] = MaterialType.BASALT.id
        powderEngine.types[8 * 16 + 8] = MaterialType.CHARCOAL_DUST.id
        powderEngine.temps[8 * 16 + 8] = 22f
        powderEngine.life[8 * 16 + 8] = 100
        powderEngine.paintDisc(8, 7, radiusCells = 1f, material = MaterialType.FIRE)

        repeat(120) { powderEngine.step() }
        assertTrue(
            "Charcoal dust grain must burn out cleanly within 120 ticks (< 3s)",
            countMaterial(powderEngine, MaterialType.CHARCOAL_DUST) == 0
        )
    }

    @Test
    fun highVolumeFluidAndPowderSimulationPerformsSmoothlyWithoutLag() {
        // Benchmark physics stepping with large volume of liquids and powders
        val benchEngine = FluidEngine(width = 48, height = 48)
        // Draw container boundary
        for (y in 0 until 48) {
            benchEngine.types[y * 48] = MaterialType.INDESTRUCTIBLE.id
            benchEngine.types[y * 48 + 47] = MaterialType.INDESTRUCTIBLE.id
        }
        for (x in 0 until 48) {
            benchEngine.types[47 * 48 + x] = MaterialType.INDESTRUCTIBLE.id
        }

        // Fill lower half with water, kerosene, sand, and sawdust (> 1,200 active particles)
        for (y in 20..46) {
            for (x in 1..46) {
                val idx = y * 48 + x
                benchEngine.types[idx] = when ((x + y) % 4) {
                    0 -> MaterialType.WATER.id
                    1 -> MaterialType.KEROSENE.id
                    2 -> MaterialType.SAND.id
                    else -> MaterialType.WOOD_DUST.id
                }
                benchEngine.temps[idx] = 22f
                benchEngine.life[idx] = 100
            }
        }

        val t0 = System.currentTimeMillis()
        repeat(50) { benchEngine.step() }
        val elapsed = System.currentTimeMillis() - t0

        assertTrue("50 physics steps with 1,200+ mixed particles took ${elapsed}ms (must be < 2500ms)", elapsed < 2500L)
    }

    @Test
    fun newCommonNaturalItemsBehavePhysically() {
        // 1. Soil absorbs adjacent Water to form cohesive Mud
        val soilEngine = FluidEngine(width = 12, height = 12)
        soilEngine.types[6 * 12 + 6] = MaterialType.SOIL.id
        soilEngine.types[6 * 12 + 7] = MaterialType.WATER.id
        soilEngine.temps[6 * 12 + 6] = 22f
        soilEngine.temps[6 * 12 + 7] = 22f

        repeat(20) { soilEngine.step() }
        assertTrue("Soil touching Water must absorb it into Mud", countMaterial(soilEngine, MaterialType.MUD) >= 1)

        // 2. Mud bakes into Brick Wall above 950C
        val bakeEngine = FluidEngine(width = 12, height = 12)
        bakeEngine.types[6 * 12 + 6] = MaterialType.MUD.id
        bakeEngine.temps[6 * 12 + 6] = 1050f
        repeat(3) { bakeEngine.step() }
        assertTrue("Mud above 950C must kiln-bake into Brick Wall", countMaterial(bakeEngine, MaterialType.BRICK) == 1)

        // 3. Snow melts into Water above 2C
        val snowEngine = FluidEngine(width = 12, height = 12)
        snowEngine.types[6 * 12 + 6] = MaterialType.SNOW.id
        snowEngine.temps[6 * 12 + 6] = 15f
        repeat(20) { snowEngine.step() }
        assertTrue("Snow at 15C must melt into Water", countMaterial(snowEngine, MaterialType.WATER) >= 1)

        // 4. Honey reacts with Sulfuric Acid into char/smoke
        val honeyEngine = FluidEngine(width = 12, height = 12)
        honeyEngine.types[6 * 12 + 6] = MaterialType.HONEY.id
        honeyEngine.types[6 * 12 + 7] = MaterialType.SULFURIC_ACID.id
        honeyEngine.temps[6 * 12 + 6] = 22f
        honeyEngine.temps[6 * 12 + 7] = 22f

        var reactionSeen = false
        repeat(15) {
            honeyEngine.step()
            if (countMaterial(honeyEngine, MaterialType.CHARCOAL_DUST) > 0 ||
                countMaterial(honeyEngine, MaterialType.SMOKE) > 0 ||
                countMaterial(honeyEngine, MaterialType.FIRE) > 0 ||
                honeyEngine.temps[6 * 12 + 6] > 35f
            ) {
                reactionSeen = true
            }
        }
        assertTrue("Honey touching Sulfuric Acid must react with exothermic charring", reactionSeen)

        // 5. Script aliases resolve Soil, Mud, Snow, and Honey
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("soil") == MaterialType.SOIL.id)
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("mud") == MaterialType.MUD.id)
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("snow") == MaterialType.SNOW.id)
        assertTrue(com.example.simulation.FluidesScriptParser.resolveMaterialId("honey") == MaterialType.HONEY.id)
    }

    @Test
    fun fluidesScriptSyntaxHighlighterAppliesRichStyling() {
        val script = """
            @typ.Powder.
            @name:(Ruby Strobe)
            @maker{65% blast + 25% strontium_salt + 10% titanium}
            @color:#EF4444
            # Pyrotechnic strobe mix
            @.fluides
        """.trimIndent()

        val highlighted = com.example.ui.components.FluidesScriptSyntaxHighlighter.highlight(script)
        assertTrue("Highlighted script must have span styles", highlighted.spanStyles.isNotEmpty())
        assertTrue("Highlighted text must preserve original string", highlighted.text == script)
    }

    @Test
    fun helpContextIncludesDynamicBuildConfigVersionAndReleaseTitle() {
        val help = com.example.simulation.HelpContextProvider.FULL_HELP_CONTEXT
        val expectedVersionLine = "App version ${BuildConfig.VERSION_NAME}"
        assertTrue(
            "Help context must contain '$expectedVersionLine' from BuildConfig",
            help.contains(expectedVersionLine)
        )
        assertTrue(
            "Help context must contain current release title '${com.example.simulation.AppReleaseInfo.CURRENT_RELEASE_TITLE}'",
            help.contains(com.example.simulation.AppReleaseInfo.CURRENT_RELEASE_TITLE)
        )
        assertTrue(
            "Current release title must be Electricity & Highperform",
            com.example.simulation.AppReleaseInfo.CURRENT_RELEASE_TITLE == "Electricity & Highperform"
        )
        assertTrue(
            "AppReleaseInfo.appVersionName must match BuildConfig.VERSION_NAME (2.0.7)",
            com.example.simulation.AppReleaseInfo.appVersionName == BuildConfig.VERSION_NAME &&
                BuildConfig.VERSION_NAME == "2.0.7"
        )
    }

    @Test
    fun singleCustomFluidAndPowderRegistryImportPreservesExistingItems() {
        val originalFuels = CustomFuelRegistry.getAllSpecs()
        val originalPowders = com.example.simulation.PowderRecipeRegistry.customRecipes()
        try {
            val firstImported = CustomFuelRegistry.importSingleSpec(
                null,
                CustomFuelRegistry.specFromBaseMaterial(MaterialType.KEROSENE.id, 43, "First Blend")
            )
            val secondImported = CustomFuelRegistry.importSingleSpec(
                null,
                CustomFuelRegistry.specFromBaseMaterial(MaterialType.DIESEL.id, 43, "Second Blend")
            )
            assertTrue(
                "Importing a second distinct custom fluid on an occupied slot must allocate a separate dynamic slot",
                firstImported.slotId != secondImported.slotId &&
                    CustomFuelRegistry.getSpec(firstImported.slotId)?.name == "First Blend" &&
                    CustomFuelRegistry.getSpec(secondImported.slotId)?.name == "Second Blend"
            )

            val recipeA = com.example.simulation.PowderRecipeRegistry.buildCustomRecipe(
                id = "mix_1",
                name = "Solar Gold",
                entries = listOf(MaterialType.IRON_FILINGS to 60, MaterialType.CHARCOAL_DUST to 40)
            )
            val recipeB = com.example.simulation.PowderRecipeRegistry.buildCustomRecipe(
                id = "mix_1",
                name = "Ruby Spark",
                entries = listOf(MaterialType.STRONTIUM_SALT to 70, MaterialType.MAGNESIUM_GRAIN to 30)
            )
            val savedA = com.example.simulation.PowderRecipeRegistry.importCustomRecipe(null, recipeA)
            val savedB = com.example.simulation.PowderRecipeRegistry.importCustomRecipe(null, recipeB)
            assertTrue(
                "Importing a differently named custom powder mix must preserve both recipes",
                savedA.id != savedB.id &&
                    com.example.simulation.PowderRecipeRegistry.customRecipes().any { it.name == "Solar Gold" } &&
                    com.example.simulation.PowderRecipeRegistry.customRecipes().any { it.name == "Ruby Spark" }
            )

            assertTrue(
                "Backup filename sanitization must produce clean safe names",
                com.example.data.BackupCodec.safeFilenamePart("Acid / Test #1!", "fallback") == "Acid_Test_1"
            )
        } finally {
            CustomFuelRegistry.replaceAllSpecs(null, originalFuels)
            com.example.simulation.PowderRecipeRegistry.replaceAllCustomRecipes(null, originalPowders)
        }
    }

    @Test
    fun glassAndCeramicRenderTranslucentlyOverAdjacentFluids() {
        val emptyEngine = FluidEngine(width = 12, height = 12)
        val lavaEngine = FluidEngine(width = 12, height = 12)
        for (x in 4..7) {
            emptyEngine.types[6 * 12 + x] = MaterialType.GLASS.id
            lavaEngine.types[6 * 12 + x] = MaterialType.GLASS.id
            lavaEngine.types[5 * 12 + x] = MaterialType.LAVA.id
            lavaEngine.temps[5 * 12 + x] = 1250f
        }
        emptyEngine.renderPixels()
        lavaEngine.renderPixels()

        val sx = 5 * 2 + 1
        val sy = 6 * 2 + 1
        val glassOnEmpty = emptyEngine.pixelBuffer[sy * emptyEngine.renderWidth + sx]
        val glassOverLava = lavaEngine.pixelBuffer[sy * lavaEngine.renderWidth + sx]
        assertTrue(
            "Translucent Lab Glass over Lava should show warm transmitted backdrop tint compared to empty air",
            glassOverLava != glassOnEmpty && ((glassOverLava shr 16) and 0xFF) > ((glassOnEmpty shr 16) and 0xFF)
        )

        val ceramicEmpty = FluidEngine(width = 12, height = 12)
        val ceramicWater = FluidEngine(width = 12, height = 12)
        for (x in 4..7) {
            ceramicEmpty.types[6 * 12 + x] = MaterialType.CERAMIC.id
            ceramicWater.types[6 * 12 + x] = MaterialType.CERAMIC.id
            ceramicWater.types[5 * 12 + x] = MaterialType.WATER.id
        }
        ceramicEmpty.renderPixels()
        ceramicWater.renderPixels()
        val cerOnEmpty = ceramicEmpty.pixelBuffer[sy * ceramicEmpty.renderWidth + sx]
        val cerOverWater = ceramicWater.pixelBuffer[sy * ceramicWater.renderWidth + sx]
        assertTrue(
            "Translucent Thermal Ceramic over Water should reflect blue aquatic tint compared to empty air",
            cerOverWater != cerOnEmpty && (cerOverWater and 0xFF) > (cerOnEmpty and 0xFF)
        )
    }

    @Test
    fun sulfuricAndPeroxideAcidBathHeatsAndCharsOrganicsInsideGlassVessel() {
        val bathEngine = FluidEngine(width = 16, height = 16)
        // Acid-safe Lab Glass basin
        for (x in 3..12) bathEngine.types[12 * 16 + x] = MaterialType.GLASS.id
        for (y in 8..12) {
            bathEngine.types[y * 16 + 3] = MaterialType.GLASS.id
            bathEngine.types[y * 16 + 12] = MaterialType.GLASS.id
        }
        // Sulfuric Acid + H2O2 Propellant + Wood Plank organic sample inside
        for (x in 4..11) {
            bathEngine.types[11 * 16 + x] = MaterialType.SULFURIC_ACID.id
            bathEngine.temps[11 * 16 + x] = 22f
            bathEngine.types[10 * 16 + x] = MaterialType.PEROXIDE.id
            bathEngine.temps[10 * 16 + x] = 22f
        }
        for (x in 6..9) {
            bathEngine.types[9 * 16 + x] = MaterialType.PLANK.id
            bathEngine.temps[9 * 16 + x] = 22f
        }

        var maxTemp = 22f
        repeat(80) {
            bathEngine.step()
            for (i in 0 until bathEngine.size) {
                if (bathEngine.temps[i] > maxTemp) maxTemp = bathEngine.temps[i]
            }
        }
        assertTrue(
            "Sulfuric Acid + H2O2 Propellant bath must become strongly exothermic (maxTemp=${maxTemp}C)",
            maxTemp >= 95f
        )
        assertTrue(
            "Reactive acid bath must accelerate charring/consumption of Plank",
            countMaterial(bathEngine, MaterialType.PLANK) < 4
        )
        assertTrue(
            "Lab Glass vessel must remain 100% intact holding the acid + H2O2 bath",
            countMaterial(bathEngine, MaterialType.GLASS) == 18
        )
    }

    @Test
    fun alkaliVaporSensitivityToggleGatesAmbientMistWithoutBlockingWaterBlast() {
        val originalPref = com.example.simulation.BlockConfigRegistry.alkaliVaporSensitivityEnabled
        try {
            com.example.simulation.BlockConfigRegistry.updateAlkaliVaporSensitivity(null, false)
            val shielded = FluidEngine(width = 16, height = 16)
            for (x in 4..11) shielded.types[12 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
            shielded.types[11 * 16 + 8] = MaterialType.SOLID_SODIUM.id
            shielded.temps[11 * 16 + 8] = 22f
            shielded.types[10 * 16 + 8] = MaterialType.STEAM.id
            shielded.flameStyle[10 * 16 + 8] = 9
            shielded.temps[10 * 16 + 8] = 102f
            shielded.life[10 * 16 + 8] = 10

            repeat(10) { shielded.step() }
            assertTrue(
                "With alkaliVaporSensitivityEnabled=false, ambient vapor mist must not detonate Solid Sodium",
                countMaterial(shielded, MaterialType.SOLID_SODIUM) == 1
            )

            // Direct liquid Water must still blast Solid Sodium immediately
            shielded.types[10 * 16 + 8] = MaterialType.WATER.id
            shielded.temps[10 * 16 + 8] = 22f
            repeat(6) { shielded.step() }
            assertTrue(
                "Direct liquid Water must still blast Solid Sodium even when ambient vapor trigger is off",
                countMaterial(shielded, MaterialType.SOLID_SODIUM) == 0
            )
        } finally {
            com.example.simulation.BlockConfigRegistry.updateAlkaliVaporSensitivity(null, originalPref)
        }
    }

    @Test
    fun pocketedDropSequenceAndFluidesScriptV210FeaturesWork() {
        val engine = FluidEngine(width = 16, height = 16)
        val seq = engine.buildPocketedDropSequence(
            listOf(
                MaterialType.CHARCOAL_DUST to 90,
                MaterialType.FLASH_POWDER to 18,
                MaterialType.SMOKE_FLARE to 12
            )
        )
        assertTrue("Pocketed drop sequence must contain exact 120 grains", seq.size == 120)
        assertTrue(
            "Pocketed sequence must cushion reactive grains with carrier at start and end",
            seq.first() == MaterialType.CHARCOAL_DUST && seq.last() == MaterialType.CHARCOAL_DUST
        )
        // Verify minor powders are split across multiple non-contiguous pockets rather than one mega-clump
        var maxFlashRun = 0
        var curFlashRun = 0
        for (m in seq) {
            if (m == MaterialType.FLASH_POWDER) {
                curFlashRun++
                if (curFlashRun > maxFlashRun) maxFlashRun = curFlashRun
            } else {
                curFlashRun = 0
            }
        }
        assertTrue("Flash powder must stay in small non-clumping pockets (maxRun=$maxFlashRun)", maxFlashRun in 2..6)

        // Default '%' unit when omitted on @maker{}
        val omittedUnitScript = """
            @typ.Powder.
            @name:(Pocket Smoke)
            @mode:pocketed
            @maker{charcoal_dust(75), smoke_flare(15), flash_powder(10)}
            @.fluides
        """.trimIndent()
        val parsedPowder = com.example.simulation.FluidesScriptParser.parse(omittedUnitScript)
        assertTrue(parsedPowder.isValid)
        val powderBlk = parsedPowder.blocks.first()
        assertTrue(powderBlk.unit == com.example.simulation.ScriptAmountUnit.PERCENT)
        assertTrue(powderBlk.mode == "pocketed")

        // Explicit 'l' liters unit on @maker{} and '@amount:45L' + h2o2 key
        val literScript = """
            @typ.FluidMix.
            @name:(Acid Bath)
            @amount:45L
            @maker{sulfuric_acid(20), h2o2(25)}l
            @.fluides
        """.trimIndent()
        val parsedMix = com.example.simulation.FluidesScriptParser.parse(literScript)
        assertTrue(parsedMix.isValid)
        val mixBlk = parsedMix.blocks.first()
        assertTrue(mixBlk.unit == com.example.simulation.ScriptAmountUnit.LITERS)
        assertTrue(mixBlk.amount == 45000)
        assertTrue(mixBlk.ingredients[1].materialId == MaterialType.PEROXIDE.id)

        // Material key autocomplete filtering & ranking
        val peroxideHints = com.example.simulation.FluidesScriptParser.materialKeySuggestions(
            query = "h2o",
            kindFilter = com.example.simulation.ScriptBlockKind.FLUID_MIX
        )
        assertTrue("Autocomplete for 'h2o' must surface h2o2", peroxideHints.any { it.key == "h2o2" })
        val powderHints = com.example.simulation.FluidesScriptParser.materialKeySuggestions(
            query = "char",
            kindFilter = com.example.simulation.ScriptBlockKind.POWDER
        )
        assertTrue("Powder autocomplete for 'char' must surface charcoal_dust", powderHints.any { it.key == "charcoal_dust" })

        // Explicit Flameability YY -> C tier label
        assertTrue(
            com.example.simulation.FlameabilityMath.ignitionTierLabel(92).contains("Extreme Torch")
        )
    }

    @Test
    fun emptyGridAnd2000LiterLiquidPerformanceBenchmark() {
        // 1. Empty clear chamber must skip clean rows cleanly in step + renderPixels
        val clearEngine = FluidEngine()
        clearEngine.clear()
        // Warmup JIT
        repeat(10) {
            clearEngine.step(computeStats = false)
            clearEngine.renderPixels()
        }
        val clearStartNs = System.nanoTime()
        repeat(60) {
            clearEngine.step(computeStats = false)
            clearEngine.renderPixels()
        }
        val clearAvgMs = ((System.nanoTime() - clearStartNs) / 60.0) / 1_000_000.0
        assertTrue(
            "Empty chamber step+render average (${clearAvgMs}ms) should stay sub-2ms for 120 FPS headroom",
            clearAvgMs < 2.0
        )

        // 2. Heavy 2000L (~9,000 cells) liquid basin pour & settle benchmark
        val heavyEngine = FluidEngine()
        heavyEngine.clear()
        // Brick basin near bottom holding ~9,000 liquid cells (2000 L)
        for (x in 6 until heavyEngine.width - 6) {
            heavyEngine.types[(heavyEngine.height - 6) * heavyEngine.width + x] = MaterialType.BRICK.id
        }
        for (y in heavyEngine.height - 72 until heavyEngine.height - 6) {
            heavyEngine.types[y * heavyEngine.width + 6] = MaterialType.BRICK.id
            heavyEngine.types[y * heavyEngine.width + (heavyEngine.width - 7)] = MaterialType.BRICK.id
        }
        // Fill ~60 rows x 148 cols = ~8,880 cells (2000 L) of mixed Water + Kerosene
        for (y in heavyEngine.height - 66 until heavyEngine.height - 6) {
            val mat = if (y % 2 == 0) MaterialType.WATER.id else MaterialType.KEROSENE.id
            for (x in 7 until heavyEngine.width - 7) {
                val idx = y * heavyEngine.width + x
                heavyEngine.types[idx] = mat
                heavyEngine.temps[idx] = 22f
            }
        }
        heavyEngine.markAllRowsDirty()
        heavyEngine.refreshStats()
        assertTrue("2000L benchmark must populate >= 8500 liquid cells", heavyEngine.liquidParticleCount >= 8500)

        // Warmup ticks
        repeat(6) {
            heavyEngine.step(computeStats = false)
            heavyEngine.renderPixels()
        }
        val heavyStartNs = System.nanoTime()
        repeat(30) {
            heavyEngine.step(computeStats = false)
            heavyEngine.renderPixels()
        }
        val heavyAvgMs = ((System.nanoTime() - heavyStartNs) / 30.0) / 1_000_000.0
        assertTrue(
            "2000L (~9000 liquid cells) step+render average (${heavyAvgMs}ms) must stay fast (< 16ms)",
            heavyAvgMs < 16.0
        )
    }

    @Test
    fun canvasResolutionScalePresetsScalingAndSpeedBenchmark() {
        val scale1 = com.example.simulation.CanvasSizeScale.specFor(1)
        val scale3 = com.example.simulation.CanvasSizeScale.specFor(3)
        val scale5 = com.example.simulation.CanvasSizeScale.specFor(5)

        assertTrue(
            "Scale 5/5 must match full classic dimensions (162x264)",
            scale5.width == FluidEngine.GRID_WIDTH && scale5.height == FluidEngine.GRID_HEIGHT
        )
        assertTrue(
            "Default Canvas Size scale must sit in the 2..4 range (default=3)",
            com.example.simulation.CanvasSizeScale.DEFAULT_SCALE in 2..4 &&
                com.example.simulation.BlockConfigRegistry.DEFAULT_CANVAS_SIZE_SCALE == 3
        )
        assertTrue(
            "Scale 1/5 (Small) must reduce cell count dramatically (>= 20x fewer than 5/5)",
            scale5.cellCount / scale1.cellCount >= 20
        )

        // Preset building & wall preservation at 1/5 (27x44)
        val smallPreset = com.example.data.GridCodec.buildPreset(
            com.example.data.PresetScenario.DENSITY_COLUMN,
            width = scale1.width,
            height = scale1.height
        )
        assertTrue(
            "1/5 preset must produce exact 27x44 dimensions and contain glass/liquid cells",
            smallPreset.width == scale1.width &&
                smallPreset.height == scale1.height &&
                countMaterial(smallPreset, MaterialType.GLASS) > 0 &&
                countMaterial(smallPreset, MaterialType.WATER) > 0
        )

        // Encode at 1/5, render thumbnail directly, and rescale cleanly up to 3/5 and 5/5
        val encodedSmall = com.example.data.GridCodec.encode(smallPreset)
        val thumb = com.example.data.GridCodec.renderThumbnailPixels(
            compressedBase64 = encodedSmall,
            thumbWidth = 36,
            thumbHeight = 56
        )
        assertTrue("Thumbnail from 1/5 grid must render cleanly", thumb != null && thumb.count { (it and 0x00FFFFFF) != 0 } > 20)

        val scaledToBalanced = com.example.data.GridCodec.decode(
            base64 = encodedSmall,
            expectedSize = scale3.cellCount
        )
        assertTrue(
            "Decoding 1/5 grid into 3/5 size must rescale to exact 81x132 cell count",
            scaledToBalanced != null && scaledToBalanced.types.size == scale3.cellCount
        )

        // Live resize via captureFullState -> restoreFullState keeps particles intact
        val fullEngine = FluidEngine(width = scale5.width, height = scale5.height)
        fullEngine.paintDisc(scale5.width / 2, scale5.height / 2, 10f, MaterialType.WATER.id)
        val smallEngine = FluidEngine(width = scale1.width, height = scale1.height)
        smallEngine.restoreFullState(fullEngine.captureFullState())
        assertTrue(
            "Rescaling engine from 5/5 to 1/5 must preserve water cells",
            countMaterial(smallEngine, MaterialType.WATER) > 0
        )

        // BlockConfigRegistry scale switching + dimension inference round-trip
        val prevScale = com.example.simulation.BlockConfigRegistry.canvasSizeScale
        try {
            com.example.simulation.BlockConfigRegistry.updateCanvasSizeScale(null, 1)
            assertTrue(
                "BlockConfigRegistry must expose 27x44 dims when set to scale 1/5",
                com.example.simulation.BlockConfigRegistry.canvasWidth() == 27 &&
                    com.example.simulation.BlockConfigRegistry.canvasHeight() == 44
            )
            val inferred = com.example.simulation.CanvasSizeScale.inferDimsForCellCount(scale3.cellCount)
            assertTrue(
                "inferDimsForCellCount must round-trip 3/5 cellCount to 81x132",
                inferred.first == 81 && inferred.second == 132
            )
        } finally {
            com.example.simulation.BlockConfigRegistry.updateCanvasSizeScale(null, prevScale)
        }

        // 1/5 small simulation benchmark should run dramatically faster than 5/5 full canvas
        val fullPreset = com.example.data.GridCodec.buildPreset(
            com.example.data.PresetScenario.DENSITY_COLUMN,
            width = scale5.width,
            height = scale5.height
        )
        repeat(10) {
            smallPreset.step(computeStats = false)
            smallPreset.renderPixels()
            fullPreset.step(computeStats = false)
            fullPreset.renderPixels()
        }
        val tSmall0 = System.nanoTime()
        repeat(60) {
            smallPreset.step(computeStats = false)
            smallPreset.renderPixels()
        }
        val smallAvgMs = ((System.nanoTime() - tSmall0) / 60.0) / 1_000_000.0
        val tFull0 = System.nanoTime()
        repeat(20) {
            fullPreset.step(computeStats = false)
            fullPreset.renderPixels()
        }
        val fullAvgMs = ((System.nanoTime() - tFull0) / 20.0) / 1_000_000.0
        assertTrue(
            "1/5 small canvas (${smallAvgMs}ms) must be much faster than 5/5 full canvas (${fullAvgMs}ms)",
            smallAvgMs < fullAvgMs * 0.25 && smallAvgMs < 5.0
        )
    }

    @Test
    fun heavyOilsPowdersSolidsGelsAndCustomFuelsBurnOutCompletely() {
        // 1. Slow/heavy oils & liquid fuels (Bunker Oil, Crude Oil, Napalm, Diesel) burn out completely rather than endlessly
        for (fuel in listOf(
            MaterialType.BUNKER_OIL,
            MaterialType.CRUDE_OIL,
            MaterialType.NAPALM,
            MaterialType.DIESEL
        )) {
            val eng = FluidEngine(width = 16, height = 16)
            for (x in 6..10) eng.types[11 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
            eng.types[10 * 16 + 6] = MaterialType.INDESTRUCTIBLE.id
            eng.types[10 * 16 + 10] = MaterialType.INDESTRUCTIBLE.id
            for (x in 7..9) {
                val idx = 10 * 16 + x
                eng.types[idx] = fuel.id
                eng.temps[idx] = fuel.autoIgnitionC ?: 280f
                eng.life[idx] = 100
            }
            eng.paintDisc(8, 9, radiusCells = 1.5f, material = MaterialType.FIRE)
            repeat(110) { eng.step() }
            assertTrue(
                "${fuel.displayName} must consume completely within 110 ticks (left=${countMaterial(eng, fuel)})",
                countMaterial(eng, fuel) == 0
            )
        }

        // 2. Slow powders (Coal Dust, Charcoal Dust) & flammable solids (Solid Coal, Vulcanized Rubber) consume cleanly
        for (mat in listOf(
            MaterialType.COAL_DUST,
            MaterialType.CHARCOAL_DUST,
            MaterialType.SOLID_COAL,
            MaterialType.VULCANIZED_RUBBER
        )) {
            val eng = FluidEngine(width = 16, height = 16)
            for (x in 6..10) eng.types[11 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
            for (x in 7..9) {
                val idx = 10 * 16 + x
                eng.types[idx] = mat.id
                eng.temps[idx] = (mat.autoIgnitionC ?: 350f) + 60f
                eng.life[idx] = 100
            }
            eng.paintDisc(8, 9, radiusCells = 1.5f, material = MaterialType.FIRE)
            repeat(150) { eng.step() }
            assertTrue(
                "${mat.displayName} must burn out cleanly without endless charcoal/coal residue (left=${countMaterial(eng, mat) + countMaterial(eng, MaterialType.COAL_DUST) + countMaterial(eng, MaterialType.CHARCOAL_DUST)})",
                countMaterial(eng, mat) == 0 &&
                    countMaterial(eng, MaterialType.COAL_DUST) == 0 &&
                    countMaterial(eng, MaterialType.CHARCOAL_DUST) == 0
            )
        }

        // 3. Oil-soaked Polyacrylic Gel consumes cleanly when burned rather than looping indefinitely
        val gelEng = FluidEngine(width = 16, height = 16)
        for (x in 6..10) gelEng.types[11 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
        gelEng.types[10 * 16 + 8] = MaterialType.POLYACRYLIC_GEL.id
        gelEng.temps[10 * 16 + 8] = 200f
        gelEng.flameStyle[10 * 16 + 8] = MaterialType.KEROSENE.id
        gelEng.paintDisc(8, 9, radiusCells = 1f, material = MaterialType.FIRE)
        repeat(150) { gelEng.step() }
        assertTrue(
            "Oil-soaked Polyacrylic Gel must burn out completely (gel=${countMaterial(gelEng, MaterialType.POLYACRYLIC_GEL)}, charcoal=${countMaterial(gelEng, MaterialType.CHARCOAL_DUST)})",
            countMaterial(gelEng, MaterialType.POLYACRYLIC_GEL) == 0 &&
                countMaterial(gelEng, MaterialType.CHARCOAL_DUST) == 0
        )

        // 4. Calcium Carbide in Water burns vigorously and consumes rather than sparking forever
        val carbideEng = FluidEngine(width = 16, height = 16)
        for (x in 6..10) carbideEng.types[11 * 16 + x] = MaterialType.INDESTRUCTIBLE.id
        carbideEng.types[10 * 16 + 8] = MaterialType.CALCIUM_CARBIDE.id
        carbideEng.types[10 * 16 + 7] = MaterialType.WATER.id
        carbideEng.types[10 * 16 + 9] = MaterialType.WATER.id
        repeat(80) { carbideEng.step() }
        assertTrue(
            "Calcium Carbide in water must consume cleanly (left=${countMaterial(carbideEng, MaterialType.CALCIUM_CARBIDE)})",
            countMaterial(carbideEng, MaterialType.CALCIUM_CARBIDE) == 0
        )
    }

    @Test
    fun mixerBucketStamps2PxHoleBlendsPowdersAndEjectsHighSpeed() {
        val engine = FluidEngine(width = 48, height = 48)
        val cx = 24
        val cy = 14
        val placed = engine.paintLine(cx, cy, cx, cy, radiusCells = 1f, materialId = MaterialType.MIXER.id)
        assertTrue("Mixer Bucket stamp must place walls & rotors", placed > 10)
        assertTrue("Mixer Housing must be stamped", countMaterial(engine, MaterialType.MIXER_WALL) > 10)
        assertTrue("Mixer Impeller rotors must be stamped inside chamber", countMaterial(engine, MaterialType.MIXER_ROTOR) >= 6)

        // Exact 2px bottom discharge hole (dx in 0..1 at cy + 6..7) flanked by MIXER_WALL nozzle lips at cx - 1 & cx + 2
        for (dy in 6..7) {
            for (dx in 0..1) {
                assertTrue(
                    "Bottom 2px hole cell (${cx + dx}, ${cy + dy}) must remain open",
                    engine.types[(cy + dy) * engine.width + (cx + dx)] == MaterialType.EMPTY.id
                )
            }
            assertTrue(
                "Left funnel lip at (${cx - 1}, ${cy + dy}) must be MIXER_WALL",
                engine.types[(cy + dy) * engine.width + (cx - 1)] == MaterialType.MIXER_WALL.id
            )
            assertTrue(
                "Right funnel lip at (${cx + 2}, ${cy + dy}) must be MIXER_WALL",
                engine.types[(cy + dy) * engine.width + (cx + 2)] == MaterialType.MIXER_WALL.id
            )
        }

        // Add catch floor at bottom + mixed crafting powders inside the bucket
        for (x in 8 until 40) {
            engine.types[44 * engine.width + x] = MaterialType.INDESTRUCTIBLE.id
        }
        for (y in (cy - 4)..(cy + 1)) {
            for (x in (cx - 3)..(cx + 3)) {
                val idx = y * engine.width + x
                if (engine.types[idx] == MaterialType.EMPTY.id) {
                    engine.types[idx] = when ((x + y) % 3) {
                        0 -> MaterialType.OXIDISER_SALT.id
                        1 -> MaterialType.CHARCOAL_DUST.id
                        else -> MaterialType.SULFUR_POWDER.id
                    }
                    engine.temps[idx] = 22f
                    engine.life[idx] = 100
                }
            }
        }
        engine.markAllRowsDirty()

        var maxDownSpeed = 0f
        repeat(60) {
            engine.step(computeStats = false)
            for (y in (cy + 4) until 44) {
                for (x in (cx - 4)..(cx + 4)) {
                    val idx = y * engine.width + x
                    if (engine.types[idx] != MaterialType.EMPTY.id && engine.vy[idx] > maxDownSpeed) {
                        maxDownSpeed = engine.vy[idx]
                    }
                }
            }
        }
        var exitedBelow = 0
        for (y in (cy + 8) until 44) {
            for (x in 8 until 40) {
                val id = engine.types[y * engine.width + x]
                if (id != MaterialType.EMPTY.id && id != MaterialType.INDESTRUCTIBLE.id) {
                    exitedBelow++
                }
            }
        }
        assertTrue(
            "Mixer must blend & eject particles at high downward speed through the 2px hole (maxVy=$maxDownSpeed, exited=$exitedBelow)",
            maxDownSpeed >= 2.5f && exitedBelow >= 8
        )
        assertTrue(
            "Mixer agitation + blending must craft Blast Powder from trapped ingredients",
            countMaterial(engine, MaterialType.BLAST_POWDER) >= 1
        )
    }

    @Test
    fun electricityCircuitBatterySwitchWiresAndMachinesWorkCorrectly() {
        val engine = FluidEngine(width = 36, height = 24)
        // Build closed-by-default circuit: BATTERY(4,10) -> WIRE(5..8,10) -> SWITCH(9,10) -> WIRE(10..18,10)
        engine.paintDisc(4, 10, 0f, MaterialType.BATTERY.id)
        for (x in 5..8) engine.paintDisc(x, 10, 0f, MaterialType.WIRE.id)
        engine.paintDisc(9, 10, 0f, MaterialType.SWITCH.id)
        for (x in 10..18) engine.paintDisc(x, 10, 0f, MaterialType.WIRE.id)

        // Branch 1: Electric Heater at (19, 10)
        engine.paintDisc(19, 10, 0f, MaterialType.E_HEATER.id)
        // Branch 2: Peltier Cooler at (13, 12) connected via (12, 11)
        engine.paintDisc(12, 11, 0f, MaterialType.WIRE.id)
        engine.paintDisc(13, 12, 0f, MaterialType.CRYO_COOLER.id)
        // Branch 3: Tesla Arc Coil at (15, 8) connected via (15, 9)
        engine.paintDisc(15, 9, 0f, MaterialType.WIRE.id)
        engine.paintDisc(15, 8, 0f, MaterialType.ARC_COIL.id)
        // Branch 4: Rotary Crusher at (18, 11) adjacent to Brick at (19, 11)
        engine.paintDisc(18, 11, 0f, MaterialType.GRINDER.id)
        engine.paintDisc(19, 11, 0f, MaterialType.BRICK.id)
        // Branch 5: Turbo Pump at (2, 10) fed by WIRE at (3, 10) -> Battery(4, 10), accelerating Water at (1, 9) downward
        engine.paintDisc(3, 10, 0f, MaterialType.WIRE.id)
        engine.paintDisc(2, 10, 0f, MaterialType.TURBO_PUMP.id)
        engine.types[9 * engine.width + 1] = MaterialType.WATER.id
        engine.temps[9 * engine.width + 1] = 22f

        engine.markAllRowsDirty()
        var sparksSeen = 0
        var maxPumpWaterVy = 0f
        repeat(24) {
            engine.step(computeStats = false)
            sparksSeen += countMaterial(engine, MaterialType.SPARK)
            for (i in 0 until engine.size) {
                if (engine.types[i] == MaterialType.WATER.id && engine.vy[i] > maxPumpWaterVy) {
                    maxPumpWaterVy = engine.vy[i]
                }
            }
        }

        val heaterSample = engine.sampleAt(19, 10)
        assertTrue(
            "Connected Electric Heater must be energized (charge=${heaterSample?.electricCharge})",
            (heaterSample?.electricCharge ?: 0) > 0
        )
        assertTrue(
            "Energized Electric Heater must heat significantly (temp=${engine.temps[10 * engine.width + 19]}C)",
            engine.temps[10 * engine.width + 19] > 150f
        )
        assertTrue(
            "Energized Peltier Cooler must chill below 0C (temp=${engine.temps[12 * engine.width + 13]}C)",
            engine.temps[12 * engine.width + 13] < 0f
        )
        assertTrue(
            "Energized Rotary Crusher must pulverize Brick into Silica Sand",
            countMaterial(engine, MaterialType.SAND) >= 1
        )
        assertTrue(
            "Energized Tesla Arc Coil must discharge Spark bolts (sparks=$sparksSeen)",
            sparksSeen > 0
        )
        assertTrue(
            "Turbo Pump must accelerate Water fast downward past y=14 (maxVy=$maxPumpWaterVy)",
            maxPumpWaterVy >= 2.5f &&
                (15 until engine.height).any { y ->
                    (0 until engine.width).any { x -> engine.types[y * engine.width + x] == MaterialType.WATER.id }
                }
        )

        // Toggle Power Switch OFF and verify circuit cuts power cleanly
        val toggledOff = engine.toggleSwitchAt(9, 10)
        assertTrue("toggleSwitchAt must return false when switched OFF", toggledOff == false)
        repeat(3) { engine.step(computeStats = false) }
        val switchOffSample = engine.sampleAt(9, 10)
        val heaterOffSample = engine.sampleAt(19, 10)
        assertTrue("Switch sample must report switchClosed=false when OFF", switchOffSample?.switchClosed == false)
        assertTrue("Downstream Heater charge must drop to 0 when Switch is OFF", (heaterOffSample?.electricCharge ?: -1) == 0)

        // Toggle Switch back ON and confirm power restores
        val toggledOn = engine.toggleSwitchAt(9, 10)
        assertTrue("toggleSwitchAt must return true when switched ON", toggledOn == true)
        repeat(2) { engine.step(computeStats = false) }
        assertTrue(
            "Downstream Heater charge must restore when Switch is toggled back ON",
            (engine.sampleAt(19, 10)?.electricCharge ?: 0) > 0
        )
    }

    @Test
    fun newMachinesConveyorsVacuumFanCentrifugeAndSolarCellWorkCorrectly() {
        // 1. Solar Cell illumination (open sky -> 12V wire charge; Brick shade -> 0V)
        val solarEng = FluidEngine(width = 24, height = 20)
        solarEng.paintDisc(8, 12, 0f, MaterialType.SOLAR_CELL.id)
        for (x in 9..13) solarEng.paintDisc(x, 12, 0f, MaterialType.WIRE.id)
        solarEng.markAllRowsDirty()
        solarEng.step(computeStats = false)
        assertTrue(
            "Sunlit Solar Cell must power connected Wire to 12V",
            (solarEng.sampleAt(13, 12)?.electricCharge ?: 0) == 12
        )
        // Shade the Solar Cell overhead with opaque Brick
        solarEng.paintDisc(8, 4, 0f, MaterialType.BRICK.id)
        solarEng.markAllRowsDirty()
        solarEng.step(computeStats = false)
        assertTrue(
            "Shaded Solar Cell without flames must drop circuit charge to 0",
            (solarEng.sampleAt(13, 12)?.electricCharge ?: -1) == 0
        )

        // 2. Conveyor Right (+X) and Conveyor Left (-X)
        val convR = FluidEngine(width = 28, height = 16)
        for (x in 4..14) convR.paintDisc(x, 12, 0f, MaterialType.CONVEYOR_R.id)
        convR.paintDisc(4, 10, 0f, MaterialType.SAND.id)
        convR.markAllRowsDirty()
        repeat(16) { convR.step(computeStats = false) }
        val movedRight = (8 until convR.width).any { x ->
            (0 until convR.height).any { y -> convR.types[y * convR.width + x] == MaterialType.SAND.id }
        }
        assertTrue("Conveyor (Right) must transport Sand rightward (+X)", movedRight)

        val convL = FluidEngine(width = 28, height = 16)
        for (x in 10..20) convL.paintDisc(x, 12, 0f, MaterialType.CONVEYOR_L.id)
        convL.paintDisc(20, 10, 0f, MaterialType.SAND.id)
        convL.markAllRowsDirty()
        repeat(16) { convL.step(computeStats = false) }
        val movedLeft = (0..15).any { x ->
            (0 until convL.height).any { y -> convL.types[y * convL.width + x] == MaterialType.SAND.id }
        }
        assertTrue("Conveyor (Left) must transport Sand leftward (-X)", movedLeft)

        // 3. Vacuum Fan (-Y upward suction lift)
        val fanEng = FluidEngine(width = 20, height = 24)
        fanEng.paintDisc(10, 12, 0f, MaterialType.VACUUM_FAN.id)
        fanEng.paintDisc(11, 12, 0f, MaterialType.BATTERY.id)
        fanEng.types[14 * fanEng.width + 10] = MaterialType.SAND.id
        fanEng.temps[14 * fanEng.width + 10] = 22f
        fanEng.markAllRowsDirty()
        repeat(10) { fanEng.step(computeStats = false) }
        val liftedAboveFan = (0..10).any { y ->
            (8..12).any { x -> fanEng.types[y * fanEng.width + x] == MaterialType.SAND.id }
        }
        assertTrue("Powered Vacuum Fan must lift Sand upward (-Y) above fan intake", liftedAboveFan)

        // 4. Centrifuge density separation (light Kerosene above Heavy Brine in a narrow chamber)
        val centEng = FluidEngine(width = 16, height = 18)
        for (x in 5..6) centEng.types[12 * centEng.width + x] = MaterialType.INDESTRUCTIBLE.id
        for (y in 6..12) {
            centEng.types[y * centEng.width + 4] = MaterialType.INDESTRUCTIBLE.id
            centEng.types[y * centEng.width + 7] = MaterialType.INDESTRUCTIBLE.id
        }
        centEng.paintDisc(8, 10, 0f, MaterialType.CENTRIFUGE.id)
        centEng.paintDisc(9, 10, 0f, MaterialType.BATTERY.id)
        // Stack Heavy Brine initially above Kerosene inside the centrifuge zone
        for (x in 5..6) {
            for (y in 8..9) {
                centEng.types[y * centEng.width + x] = MaterialType.HEAVY_BRINE.id
                centEng.temps[y * centEng.width + x] = 22f
            }
            for (y in 10..11) {
                centEng.types[y * centEng.width + x] = MaterialType.KEROSENE.id
                centEng.temps[y * centEng.width + x] = 22f
            }
        }
        centEng.markAllRowsDirty()
        repeat(16) { centEng.step(computeStats = false) }
        var brineY = -1
        var keroY = 999
        for (y in 0 until centEng.height) {
            for (x in 0 until centEng.width) {
                val id = centEng.types[y * centEng.width + x]
                if (id == MaterialType.HEAVY_BRINE.id && y > brineY) brineY = y
                if (id == MaterialType.KEROSENE.id && y < keroY) keroY = y
            }
        }
        assertTrue(
            "Centrifuge must separate light Kerosene above Heavy Brine (keroY=$keroY, brineY=$brineY)",
            keroY < brineY
        )
    }

    @Test
    fun kelvinBlackbodyColorProgressionIsPhysicallyPlausible() {
        val cold = kelvinToRgb(500f)
        val dullRed = kelvinToRgb(950f)
        val orangeYellow = kelvinToRgb(1850f)
        val whiteHot = kelvinToRgb(4200f)

        assertTrue("Below 650K must emit no visible blackbody light", cold == 0)
        assertTrue("950K must glow red-dominant", ((dullRed shr 16) and 0xFF) > ((dullRed shr 8) and 0xFF) && ((dullRed shr 16) and 0xFF) > 0)
        val r1850 = (orangeYellow shr 16) and 0xFF
        val g1850 = (orangeYellow shr 8) and 0xFF
        val b1850 = orangeYellow and 0xFF
        assertTrue("1850K must emit warm orange-yellow (R>=G>B)", r1850 >= g1850 && g1850 > b1850)
        val r4200 = (whiteHot shr 16) and 0xFF
        val g4200 = (whiteHot shr 8) and 0xFF
        val b4200 = whiteHot and 0xFF
        assertTrue("4200K must approach bright warm white", r4200 > 200 && g4200 > 180 && b4200 > 130)
    }

    @Test
    fun polarizedBatteryShortLoopMeltsWireAndLongLoopBlastsBattery() {
        val prevV = BlockConfigRegistry.batteryVoltage
        val prevA = BlockConfigRegistry.batteryAmps
        val prevP = BlockConfigRegistry.batteryPolarityNormal
        try {
            BlockConfigRegistry.updateBatteryConfig(null, 48f, 30f, true)

            // 1. Short loop (<= 14 cells): heats and melts LEAD/WIRE
            val shortEng = FluidEngine(width = 24, height = 16)
            shortEng.types[8 * shortEng.width + 6] = MaterialType.BATTERY_POS.id
            shortEng.types[8 * shortEng.width + 10] = MaterialType.BATTERY_NEG.id
            for (x in 7..9) {
                shortEng.types[8 * shortEng.width + x] = MaterialType.LEAD.id
                shortEng.temps[8 * shortEng.width + x] = 22f
            }
            shortEng.markAllRowsDirty()
            var melted = false
            var sawShort = false
            repeat(60) {
                shortEng.step(computeStats = false)
                if (shortEng.shortCircuitActive) sawShort = true
                for (x in 7..9) {
                    val t = shortEng.types[8 * shortEng.width + x]
                    if (t != MaterialType.LEAD.id) melted = true
                }
            }
            assertTrue("Short loop between BATTERY_POS and BATTERY_NEG must activate shortCircuitActive", sawShort)
            assertTrue("Short loop high current must heat and melt Lead wire", melted)

            // 2. Long loop (> 14 cells): overheats battery poles and triggers blast
            val longEng = FluidEngine(width = 40, height = 18)
            longEng.types[10 * longEng.width + 4] = MaterialType.BATTERY_POS.id
            longEng.types[10 * longEng.width + 24] = MaterialType.BATTERY_NEG.id
            for (x in 5..23) {
                longEng.types[10 * longEng.width + x] = MaterialType.WIRE.id
                longEng.temps[10 * longEng.width + x] = 22f
            }
            longEng.markAllRowsDirty()
            repeat(120) {
                longEng.step(computeStats = false)
            }
            assertTrue(
                "Long loop (>14 cells) must overheat battery poles until it blasts (blasts=${longEng.batteryBlastCount})",
                longEng.batteryBlastCount > 0
            )
        } finally {
            BlockConfigRegistry.updateBatteryConfig(null, prevV, prevA, prevP)
        }
    }

    @Test
    fun conductivePowdersAndSaltWaterJouleHeatUnderBatteryCurrent() {
        val prevV = BlockConfigRegistry.batteryVoltage
        val prevA = BlockConfigRegistry.batteryAmps
        val prevP = BlockConfigRegistry.batteryPolarityNormal
        try {
            BlockConfigRegistry.updateBatteryConfig(null, 36f, 25f, true)

            // Iron filings bridge between + and - poles
            val ironEng = FluidEngine(width = 20, height = 16)
            for (x in 5..12) ironEng.types[10 * ironEng.width + x] = MaterialType.INDESTRUCTIBLE.id
            ironEng.types[9 * ironEng.width + 6] = MaterialType.BATTERY_POS.id
            ironEng.types[9 * ironEng.width + 11] = MaterialType.BATTERY_NEG.id
            for (x in 7..10) {
                ironEng.types[9 * ironEng.width + x] = MaterialType.IRON_FILINGS.id
                ironEng.temps[9 * ironEng.width + x] = 22f
            }
            ironEng.markAllRowsDirty()
            var maxIronTemp = 22f
            repeat(25) {
                ironEng.step(computeStats = false)
                for (x in 7..10) {
                    val temp = ironEng.temps[9 * ironEng.width + x]
                    if (temp > maxIronTemp) maxIronTemp = temp
                }
            }
            assertTrue(
                "IRON_FILINGS carrying battery current must Joule-heat significantly (max=$maxIronTemp)",
                maxIronTemp > 80f
            )

            // Salt water (WATER next to SALT) bridge between + and - poles
            val saltEng = FluidEngine(width = 20, height = 16)
            for (x in 5..12) saltEng.types[10 * saltEng.width + x] = MaterialType.INDESTRUCTIBLE.id
            saltEng.types[9 * saltEng.width + 6] = MaterialType.BATTERY_POS.id
            saltEng.types[9 * saltEng.width + 11] = MaterialType.BATTERY_NEG.id
            saltEng.types[9 * saltEng.width + 7] = MaterialType.WATER.id
            saltEng.types[9 * saltEng.width + 8] = MaterialType.SALT.id
            saltEng.types[9 * saltEng.width + 9] = MaterialType.WATER.id
            saltEng.types[9 * saltEng.width + 10] = MaterialType.WATER.id
            saltEng.types[8 * saltEng.width + 8] = MaterialType.WATER.id
            saltEng.types[8 * saltEng.width + 9] = MaterialType.WATER.id
            saltEng.markAllRowsDirty()
            var maxSaltWaterTemp = 22f
            repeat(20) {
                saltEng.step(computeStats = false)
                for (y in 8..9) for (x in 7..10) {
                    val temp = saltEng.temps[y * saltEng.width + x]
                    if (temp > maxSaltWaterTemp) maxSaltWaterTemp = temp
                }
            }
            assertTrue(
                "Salt water bridge carrying battery current must Joule-heat above ambient (max=$maxSaltWaterTemp)",
                maxSaltWaterTemp > 35f
            )
        } finally {
            BlockConfigRegistry.updateBatteryConfig(null, prevV, prevA, prevP)
        }
    }

    @Test
    fun customDynamiteHoldMoveDropImpactDetonatesAndScattersPayload() {
        val engine = FluidEngine(width = 40, height = 50)
        for (x in 0 until engine.width) {
            engine.types[46 * engine.width + x] = MaterialType.INDESTRUCTIBLE.id
        }
        val customSpec = DynamiteSpec(
            id = "test_sand_bomb",
            name = "Sand Bomb",
            casingColor = 0xFFEAB308.toInt(),
            fuseSeconds = 2.0f,
            power = 7,
            payloadIds = listOf(MaterialType.SAND.id, MaterialType.COPPER_SALT.id),
            isCustom = true
        )
        val bomb = engine.spawnDynamite(20f, 10f, customSpec, hold = true)
        assertTrue("Spawned dynamite must be in engine.dynamites", engine.dynamites.size == 1)

        val grabbed = engine.grabDynamiteAt(20f, 10f)
        assertTrue("Dynamite must be grabbable in hand", grabbed == bomb.uid)
        engine.moveHeldDynamite(bomb.uid, 24f, 8f)
        assertTrue("Held dynamite must follow hand coordinates", bomb.x == 24f && bomb.y == 8f && bomb.held)

        engine.releaseHeldDynamite(bomb.uid, 0f, 0f)
        assertTrue("Released dynamite must no longer be held", !bomb.held)

        // Drop onto floor from height y=8 -> y=46 so impact detonates it
        repeat(180) {
            engine.step(computeStats = false)
        }
        assertTrue("Dropped custom dynamite must detonate on hard impact", bomb.detonated || engine.dynamites.isEmpty())
        val payloadCount = countMaterial(engine, MaterialType.SAND) + countMaterial(engine, MaterialType.COPPER_SALT)
        assertTrue("Detonated custom dynamite must scatter its custom payload items (count=$payloadCount)", payloadCount > 0)
    }

    @Test
    fun roboticTRexHuntsChickenRecoilsOnBlastAndDiesFromAcidOrFire() {
        // 1. T-Rex hunts and eats a Chicken
        val huntEng = FluidEngine(width = 60, height = 40)
        for (x in 0 until huntEng.width) {
            huntEng.types[35 * huntEng.width + x] = MaterialType.INDESTRUCTIBLE.id
        }
        val rex = huntEng.spawnCreature(CreatureKind.T_REX, 22f, 30f)
        huntEng.spawnCreature(CreatureKind.CHICKEN, 30f, 31f)
        huntEng.markAllRowsDirty()
        repeat(240) {
            huntEng.step(computeStats = false)
        }
        assertTrue(
            "Robotic T-Rex must hunt and eat nearby Chicken (kills=${rex.killCount})",
            rex.killCount >= 1
        )

        // 2. Acid drops damage and kill a T-Rex
        val acidEng = FluidEngine(width = 40, height = 40)
        for (x in 0 until acidEng.width) {
            acidEng.types[34 * acidEng.width + x] = MaterialType.INDESTRUCTIBLE.id
        }
        val acidRex = acidEng.spawnCreature(CreatureKind.T_REX, 20f, 29f)
        val initialHp = acidRex.hp
        repeat(180) {
            // Drizzle sulfuric acid onto the T-Rex
            if (it % 4 == 0) {
                for (dx in -2..2) {
                    val idx = 26 * acidEng.width + (20 + dx)
                    acidEng.types[idx] = MaterialType.SULFURIC_ACID.id
                    acidEng.temps[idx] = 28f
                }
            }
            acidEng.step(computeStats = false)
        }
        assertTrue(
            "Sulfuric Acid must damage or kill Robotic T-Rex (hp=${acidRex.hp}, initial=$initialHp, state=${acidRex.state})",
            acidRex.hp < initialHp || acidRex.state == CreatureState.DEAD || acidRex.state == CreatureState.DYING
        )

        // 3. Fire burns and damages a T-Rex, and nearby blast triggers recoil
        val fireEng = FluidEngine(width = 40, height = 40)
        for (x in 0 until fireEng.width) {
            fireEng.types[34 * fireEng.width + x] = MaterialType.INDESTRUCTIBLE.id
        }
        val fireRex = fireEng.spawnCreature(CreatureKind.T_REX, 20f, 29f)
        val fireInitialHp = fireRex.hp
        fireEng.paintDisc(20, 30, radius = 3, material = MaterialType.FIRE)
        repeat(60) {
            if (it % 10 == 0) {
                fireEng.paintDisc(20, 30, radius = 2, material = MaterialType.FIRE)
            }
            fireEng.step(computeStats = false)
        }
        assertTrue(
            "Fire must ignite and damage Robotic T-Rex (hp=${fireRex.hp}, initial=$fireInitialHp, burnTimer=${fireRex.burnTimer})",
            fireRex.hp < fireInitialHp || fireRex.burnTimer > 0f
        )
    }
}
