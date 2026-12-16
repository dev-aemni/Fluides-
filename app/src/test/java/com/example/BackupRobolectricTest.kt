package com.example

import com.example.data.BackupCodec
import com.example.data.GridCodec
import com.example.data.ParsedImportPayload
import com.example.data.PresetScenario
import com.example.data.SimulationPageEntity
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.MaterialType
import com.example.simulation.MiscibilityGroup
import com.example.simulation.PowderRecipeRegistry
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupRobolectricTest {

    @Test
    fun singleCustomFluidAndPowderExportImportRoundTrips() {
        val fuel = CustomFuelSpec(
            slotId = 117,
            name = "Backup Nitro Fuel",
            formula = "BNF-7",
            baseColor = 0xFF06B6D4.toInt(),
            accentColor = 0xFF67E8F9.toInt(),
            density = 0.92f,
            viscosity = 3,
            flashPointC = 14f,
            autoIgnitionC = 195f,
            boilingPointC = 145f,
            combustionTempC = 2150f,
            burnRatePerTick = 0.42f,
            flameColorStyle = 3,
            miscibility = MiscibilityGroup.AMPHIPHILIC,
            producesSmoke = false,
            isOxidizer = true,
            isCustomized = true,
            isFlammable = true,
            defaultTempC = 22f,
            specificHeat = 2.2f,
            thermalConductivity = 0.19f,
            freezingPointC = -35f,
            isRocketPropellant = true,
            baseMaterialName = "Nitromethane"
        )

        val fluidJson = BackupCodec.exportSingleCustomFluid(fuel)
        val parsedFluid = BackupCodec.parseAnyImport(fluidJson)
        assertTrue(
            "Single fluid export must parse as SingleCustomFluid",
            parsedFluid is ParsedImportPayload.SingleCustomFluid &&
                parsedFluid.spec.name == "Backup Nitro Fuel" &&
                parsedFluid.spec.formula == "BNF-7" &&
                parsedFluid.spec.isOxidizer &&
                abs(parsedFluid.spec.density - 0.92f) < 0.01f
        )

        val powder = PowderRecipeRegistry.buildCustomRecipe(
            id = "custom_test_mix_1",
            name = "Crimson Titanium Spark",
            entries = listOf(
                MaterialType.STRONTIUM_SALT to 90,
                MaterialType.TITANIUM_POWDER to 60,
                MaterialType.OXIDISER_SALT to 50
            ),
            customColorArgb = 0xFFEF4444.toInt(),
            flameabilityHint = "31/44"
        )
        val powderJson = BackupCodec.exportSingleCustomPowder(powder)
        val parsedPowder = BackupCodec.parseAnyImport(powderJson)
        assertTrue(
            "Single powder export must parse as SingleCustomPowder",
            parsedPowder is ParsedImportPayload.SingleCustomPowder &&
                parsedPowder.recipe.name == "Crimson Titanium Spark" &&
                parsedPowder.recipe.ingredients.size == 3 &&
                parsedPowder.recipe.flameabilityHint == "31/44"
        )
    }

    @Test
    fun fullAppMetadataBackupExportImportRoundTrips() {
        val engine = GridCodec.buildPreset(PresetScenario.HYPERGOLIC_TANK)
        val page = SimulationPageEntity(
            id = 7L,
            name = "Hypergolic Test",
            notes = "Full backup verification chamber",
            ambientTempC = 18f,
            gravityScale = 1.0f,
            gridWidth = engine.width,
            gridHeight = engine.height,
            compressedGridBase64 = GridCodec.encode(engine),
            particleCount = 120,
            createdAt = 1000L,
            updatedAt = 2000L
        )
        val customPowder = PowderRecipeRegistry.buildCustomRecipe(
            id = "custom_backup_powder",
            name = "Gold Ember Mix",
            entries = listOf(MaterialType.IRON_FILINGS to 80, MaterialType.CHARCOAL_DUST to 40)
        )
        val blockConfigJson = JSONObject().apply {
            put("concreteBaseColor", 0xFF3B6691.toInt())
            put("concreteAccentColor", 0xFF6495C2.toInt())
            put("exploderPower", 8)
            put("exploderSensitivity", 9)
        }
        val draftsJson = JSONObject().apply {
            put("scriptDraftText", "@typ.Powder.\n@name:(Saved)\n@maker{sand(50), salt(50)}%\n@.fluides")
        }

        val fullJson = BackupCodec.exportFullAppMetadata(
            pages = listOf(page),
            activePageName = "Hypergolic Test",
            customFuels = CustomFuelRegistry.getAllSpecs(),
            customPowders = listOf(customPowder),
            blockConfigJson = blockConfigJson,
            labDraftsJson = draftsJson,
            defaultBlankPageSeeded = true
        )

        val parsed = BackupCodec.parseAnyImport(fullJson)
        assertTrue(
            "Full metadata export must parse as FullMetadataBackup",
            parsed is ParsedImportPayload.FullMetadataBackup
        )
        val backup = (parsed as ParsedImportPayload.FullMetadataBackup).backup
        assertTrue("Active page name must round-trip", backup.activePageName == "Hypergolic Test")
        assertTrue("Pages must round-trip", backup.pages.size == 1 && backup.pages.first().name == "Hypergolic Test")
        assertTrue("Custom powders must round-trip", backup.customPowders.size == 1 && backup.customPowders.first().name == "Gold Ember Mix")
        assertTrue("Custom fuels must round-trip", backup.customFuels.size == CustomFuelRegistry.getAllSpecs().size)
        assertTrue("Block config exploder power must round-trip", backup.blockConfigJson?.optInt("exploderPower") == 8)
        assertTrue("Lab drafts script text must round-trip", backup.labDraftsJson?.optString("scriptDraftText")?.contains("@name:(Saved)") == true)
    }
}
