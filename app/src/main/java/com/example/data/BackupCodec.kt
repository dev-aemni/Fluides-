package com.example.data

import android.content.Context
import com.example.simulation.AppReleaseInfo
import com.example.simulation.BlockConfigRegistry
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.FluidEngine
import com.example.simulation.MixerDraftsStore
import com.example.simulation.PowderRecipe
import com.example.simulation.PowderRecipeRegistry
import org.json.JSONArray
import org.json.JSONObject

data class FullAppMetadataBackup(
    val appVersion: String,
    val releaseTitle: String,
    val exportedAt: Long,
    val activePageName: String?,
    val customFuels: List<CustomFuelSpec>,
    val customPowders: List<PowderRecipe>,
    val blockConfigJson: JSONObject?,
    val labDraftsJson: JSONObject?,
    val defaultBlankPageSeeded: Boolean,
    val pages: List<SimulationPageEntity>
)

sealed interface ParsedImportPayload {
    data class SingleCustomFluid(val spec: CustomFuelSpec) : ParsedImportPayload
    data class SingleCustomPowder(val recipe: PowderRecipe) : ParsedImportPayload
    data class SingleFludsProject(val page: SimulationPageEntity) : ParsedImportPayload
    data class FullMetadataBackup(val backup: FullAppMetadataBackup) : ParsedImportPayload
}

object BackupCodec {
    const val FORMAT_SINGLE_FLUID = "fluides-custom-fluid-v1"
    const val TYPE_SINGLE_FLUID = "fluides_custom_fluid"

    const val FORMAT_SINGLE_POWDER = "fluides-custom-powder-v1"
    const val TYPE_SINGLE_POWDER = "fluides_custom_powder"

    const val FORMAT_FULL_BACKUP = "fluides-app-backup-v1"
    const val TYPE_FULL_BACKUP = "fluides_app_backup"

    fun safeFilenamePart(raw: String, fallback: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            .trim('_')
            .ifBlank { fallback }

    fun exportSingleCustomFluid(spec: CustomFuelSpec): String {
        val obj = JSONObject()
        obj.put("format", FORMAT_SINGLE_FLUID)
        obj.put("type", TYPE_SINGLE_FLUID)
        obj.put("appVersion", AppReleaseInfo.appVersionName)
        obj.put("releaseTitle", AppReleaseInfo.CURRENT_RELEASE_TITLE)
        obj.put("exportedAt", System.currentTimeMillis())
        obj.put("fluid", CustomFuelRegistry.specToJsonObject(spec.copy(isCustomized = true)))
        return obj.toString(2)
    }

    fun exportSingleCustomPowder(recipe: PowderRecipe): String {
        val obj = JSONObject()
        obj.put("format", FORMAT_SINGLE_POWDER)
        obj.put("type", TYPE_SINGLE_POWDER)
        obj.put("appVersion", AppReleaseInfo.appVersionName)
        obj.put("releaseTitle", AppReleaseInfo.CURRENT_RELEASE_TITLE)
        obj.put("exportedAt", System.currentTimeMillis())
        obj.put("powder", PowderRecipeRegistry.recipeToJsonObject(recipe.copy(isCustom = true)))
        return obj.toString(2)
    }

    fun exportFullAppMetadata(
        pages: List<SimulationPageEntity>,
        activePageName: String?,
        customFuels: List<CustomFuelSpec>,
        customPowders: List<PowderRecipe>,
        blockConfigJson: JSONObject,
        labDraftsJson: JSONObject,
        defaultBlankPageSeeded: Boolean = true
    ): String {
        val root = JSONObject()
        root.put("format", FORMAT_FULL_BACKUP)
        root.put("type", TYPE_FULL_BACKUP)
        root.put("appVersion", AppReleaseInfo.appVersionName)
        root.put("releaseTitle", AppReleaseInfo.CURRENT_RELEASE_TITLE)
        root.put("exportedAt", System.currentTimeMillis())
        if (!activePageName.isNullOrBlank()) {
            root.put("activePageName", activePageName)
        }
        root.put("customFuels", CustomFuelRegistry.serializeSpecsToJsonArray(customFuels))
        root.put("customPowders", PowderRecipeRegistry.serializeCustomRecipesToJsonArray(customPowders))
        root.put("blockConfig", blockConfigJson)
        root.put("labDrafts", labDraftsJson)
        root.put("appPrefs", JSONObject().apply {
            put("default_blank_page_v1", defaultBlankPageSeeded)
        })

        val pagesArr = JSONArray()
        pages.forEach { page ->
            pagesArr.put(pageToJsonObject(page))
        }
        root.put("pages", pagesArr)
        return root.toString(2)
    }

    fun exportFullAppMetadata(
        context: Context,
        pages: List<SimulationPageEntity>,
        activePageName: String?
    ): String {
        val appPrefs = context.getSharedPreferences("fluides_app_prefs", Context.MODE_PRIVATE)
        return exportFullAppMetadata(
            pages = pages,
            activePageName = activePageName,
            customFuels = CustomFuelRegistry.getAllSpecs(),
            customPowders = PowderRecipeRegistry.customRecipes(),
            blockConfigJson = BlockConfigRegistry.toJsonObject(),
            labDraftsJson = MixerDraftsStore.exportAllToJsonObject(context),
            defaultBlankPageSeeded = appPrefs.getBoolean("default_blank_page_v1", true)
        )
    }

    fun parseSingleCustomFluid(rawText: String): CustomFuelSpec? {
        if (rawText.isBlank()) return null
        return try {
            val obj = JSONObject(rawText.trim())
            val format = obj.optString("format", "")
            val type = obj.optString("type", "")
            val fluidObj = when {
                format.startsWith("fluides-custom-fluid") || type == TYPE_SINGLE_FLUID -> obj.optJSONObject("fluid")
                obj.has("fluid") && obj.optJSONObject("fluid") != null -> obj.optJSONObject("fluid")
                obj.has("density") && obj.has("burnRatePerTick") -> obj
                else -> null
            } ?: return null
            CustomFuelRegistry.specFromJsonObject(fluidObj)
        } catch (_: Exception) {
            null
        }
    }

    fun parseSingleCustomPowder(rawText: String): PowderRecipe? {
        if (rawText.isBlank()) return null
        return try {
            val obj = JSONObject(rawText.trim())
            val format = obj.optString("format", "")
            val type = obj.optString("type", "")
            val powderObj = when {
                format.startsWith("fluides-custom-powder") || type == TYPE_SINGLE_POWDER -> obj.optJSONObject("powder")
                obj.has("powder") && obj.optJSONObject("powder") != null -> obj.optJSONObject("powder")
                obj.has("ingredients") && !obj.has("pages") && !obj.has("format") -> obj
                else -> null
            } ?: return null
            PowderRecipeRegistry.recipeFromJsonObject(powderObj)
        } catch (_: Exception) {
            null
        }
    }

    fun parseFullAppMetadata(rawText: String): FullAppMetadataBackup? {
        if (rawText.isBlank()) return null
        return try {
            val root = JSONObject(rawText.trim())
            val format = root.optString("format", "")
            val type = root.optString("type", "")
            if (!format.startsWith("fluides-app-backup") && type != TYPE_FULL_BACKUP) {
                return null
            }

            val customFuels = mutableListOf<CustomFuelSpec>()
            val fuelsArr = root.optJSONArray("customFuels")
            if (fuelsArr != null) {
                for (i in 0 until fuelsArr.length()) {
                    val fuelObj = fuelsArr.optJSONObject(i) ?: continue
                    val spec = CustomFuelRegistry.specFromJsonObject(fuelObj)
                    if (spec != null) customFuels += spec
                }
            }

            val customPowders = mutableListOf<PowderRecipe>()
            val powdersArr = root.optJSONArray("customPowders")
            if (powdersArr != null) {
                for (i in 0 until powdersArr.length()) {
                    val pObj = powdersArr.optJSONObject(i) ?: continue
                    val recipe = PowderRecipeRegistry.recipeFromJsonObject(pObj)
                    if (recipe != null) customPowders += recipe
                }
            }

            val pages = mutableListOf<SimulationPageEntity>()
            val pagesArr = root.optJSONArray("pages")
            if (pagesArr != null) {
                for (i in 0 until pagesArr.length()) {
                    val pageObj = pagesArr.optJSONObject(i) ?: continue
                    val entity = pageFromJsonObject(pageObj)
                    if (entity != null) pages += entity
                }
            }

            val appPrefsObj = root.optJSONObject("appPrefs")
            FullAppMetadataBackup(
                appVersion = root.optString("appVersion", AppReleaseInfo.appVersionName),
                releaseTitle = root.optString("releaseTitle", AppReleaseInfo.CURRENT_RELEASE_TITLE),
                exportedAt = root.optLong("exportedAt", System.currentTimeMillis()),
                activePageName = root.optString("activePageName", "").ifBlank { null },
                customFuels = customFuels,
                customPowders = customPowders,
                blockConfigJson = root.optJSONObject("blockConfig"),
                labDraftsJson = root.optJSONObject("labDrafts"),
                defaultBlankPageSeeded = appPrefsObj?.optBoolean("default_blank_page_v1", true) ?: true,
                pages = pages
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseAnyImport(rawText: String, context: Context? = null): ParsedImportPayload? {
        parseFullAppMetadata(rawText)?.let { return ParsedImportPayload.FullMetadataBackup(it) }
        parseSingleCustomFluid(rawText)?.let { return ParsedImportPayload.SingleCustomFluid(it) }
        parseSingleCustomPowder(rawText)?.let { return ParsedImportPayload.SingleCustomPowder(it) }
        GridCodec.importFluds(rawText, context)?.let { return ParsedImportPayload.SingleFludsProject(it) }
        return null
    }

    private fun pageToJsonObject(page: SimulationPageEntity): JSONObject = JSONObject().apply {
        put("name", page.name)
        put("notes", page.notes)
        put("ambientTempC", page.ambientTempC.toDouble())
        put("gravityScale", page.gravityScale.toDouble())
        put("gridWidth", page.gridWidth)
        put("gridHeight", page.gridHeight)
        put("compressedGridBase64", page.compressedGridBase64)
        put("particleCount", page.particleCount)
        put("createdAt", page.createdAt)
        put("updatedAt", page.updatedAt)
    }

    private fun pageFromJsonObject(obj: JSONObject): SimulationPageEntity? {
        val compressed = obj.optString("compressedGridBase64", "")
        if (compressed.isBlank()) return null
        val savedW = obj.optInt("gridWidth", 0)
        val savedH = obj.optInt("gridHeight", 0)
        val rawInfo = GridCodec.decodeTypesRaw(compressed, savedW, savedH) ?: return null
        val (targetW, targetH) = rawInfo.second
        val decoded = GridCodec.decode(
            base64 = compressed,
            expectedSize = targetW * targetH,
            srcWidth = savedW,
            srcHeight = savedH,
            dstWidth = targetW,
            dstHeight = targetH
        ) ?: return null
        val normalizedBase64 = if (savedW == targetW && savedH == targetH) {
            compressed
        } else {
            val eng = FluidEngine(width = targetW, height = targetH)
            eng.loadSnapshot(decoded.types, decoded.temps, decoded.life)
            GridCodec.encode(eng)
        }
        val now = System.currentTimeMillis()
        val occupied = decoded.types.count { it.toInt() != 0 }
        return SimulationPageEntity(
            name = obj.optString("name", "Restored Chamber").trim().ifBlank { "Restored Chamber" },
            notes = obj.optString("notes", "").trim(),
            ambientTempC = obj.optDouble("ambientTempC", 22.0).toFloat().coerceIn(-200f, 300f),
            gravityScale = obj.optDouble("gravityScale", 1.0).toFloat().coerceIn(-2.0f, 2.0f),
            gridWidth = targetW,
            gridHeight = targetH,
            compressedGridBase64 = normalizedBase64,
            particleCount = occupied,
            createdAt = obj.optLong("createdAt", now),
            updatedAt = obj.optLong("updatedAt", now)
        )
    }
}
