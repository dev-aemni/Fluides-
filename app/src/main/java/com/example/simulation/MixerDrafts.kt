package com.example.simulation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

data class AutoPourDraftEntry(
    val materialId: Byte,
    val amountMl: Int
)

data class AutoPourDraft(
    val items: List<AutoPourDraftEntry> = listOf(
        AutoPourDraftEntry(MaterialType.KEROSENE.id, 15000),
        AutoPourDraftEntry(MaterialType.PETROL.id, 15000)
    ),
    val preBlended: Boolean = true
)

data class CustomFuelDraft(
    val activeSlotId: Byte = 43,
    val creatingNew: Boolean = false,
    val spec: CustomFuelSpec = CustomFuelRegistry.getSpec(43) ?: CustomFuelRegistry.getAllSpecs().first()
)

enum class PowderDispenseMode(val label: String, val scriptKey: String) {
    CRAFT("Blend & Craft", "craft"),
    RAW("Raw Ratio Grains", "raw"),
    POCKETED("Pocketed Layers", "pocketed")
}

data class PowderMixDraft(
    val selectedRecipeId: String = PowderRecipeRegistry.recipes.first().id,
    val isCustomMode: Boolean = false,
    val customMixName: String = "My Powder Mix",
    val customColorArgb: Int? = null,
    val flameabilityHint: String? = null,
    val autoCraftOnMix: Boolean = true,
    val dispenseMode: PowderDispenseMode = if (autoCraftOnMix) PowderDispenseMode.CRAFT else PowderDispenseMode.RAW,
    val ingredients: List<Pair<MaterialType, Int>> = defaultPowderIngredients()
) {
    companion object {
        fun defaultPowderIngredients(): List<Pair<MaterialType, Int>> {
            val first = PowderRecipeRegistry.recipes.first()
            return first.ingredients.mapIndexed { idx, ing ->
                val count = first.customIngredientGrains?.getOrNull(idx)
                    ?: ((first.defaultGrains * ing.ratioPercent) / 100f).roundToInt().coerceAtLeast(5)
                ing.material to count
            }
        }

        fun fromRecipe(recipe: PowderRecipe): PowderMixDraft {
            val entries = recipe.ingredients.mapIndexed { idx, ing ->
                val count = recipe.customIngredientGrains?.getOrNull(idx)
                    ?: ((recipe.defaultGrains * ing.ratioPercent) / 100f).roundToInt().coerceAtLeast(5)
                ing.material to count
            }
            return PowderMixDraft(
                selectedRecipeId = recipe.id,
                isCustomMode = recipe.isCustom,
                customMixName = recipe.name,
                customColorArgb = recipe.customColorArgb,
                flameabilityHint = recipe.flameabilityHint,
                autoCraftOnMix = true,
                dispenseMode = PowderDispenseMode.CRAFT,
                ingredients = entries
            )
        }
    }
}

data class SavedFluidesScript(
    val id: String,
    val name: String,
    val scriptText: String,
    val updatedAt: Long = System.currentTimeMillis()
)

data class PersistedLabDrafts(
    val autoPourDraft: AutoPourDraft = AutoPourDraft(),
    val customFuelDraft: CustomFuelDraft = CustomFuelDraft(),
    val powderMixDraft: PowderMixDraft = PowderMixDraft(),
    val scriptDraftText: String = FluidesScriptSamples.DEFAULT_SCRIPT,
    val savedScripts: List<SavedFluidesScript> = emptyList()
)

object MixerDraftsStore {
    private const val PREFS_NAME = "fluides_mixer_drafts"
    private const val KEY_AUTO_POUR = "draft_auto_pour_json"
    private const val KEY_CUSTOM_FUEL = "draft_custom_fuel_json"
    private const val KEY_POWDER_MIX = "draft_powder_mix_json"
    private const val KEY_SCRIPT_TEXT = "draft_fluides_script_text"
    private const val KEY_SAVED_SCRIPTS = "saved_fluides_scripts_json"

    fun loadAll(context: Context): PersistedLabDrafts {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val autoPour = prefs.getString(KEY_AUTO_POUR, null)
            ?.let(::decodeAutoPourDraft)
            ?: AutoPourDraft()
        val customFuel = prefs.getString(KEY_CUSTOM_FUEL, null)
            ?.let(::decodeCustomFuelDraft)
            ?: CustomFuelDraft(
                activeSlotId = CustomFuelRegistry.getAllSpecs().first().slotId,
                creatingNew = false,
                spec = CustomFuelRegistry.getAllSpecs().first()
            )
        val powderMix = prefs.getString(KEY_POWDER_MIX, null)
            ?.let(::decodePowderMixDraft)
            ?: PowderMixDraft()
        val scriptText = prefs.getString(KEY_SCRIPT_TEXT, null)
            ?.takeIf { it.isNotBlank() }
            ?: FluidesScriptSamples.DEFAULT_SCRIPT
        val savedScripts = prefs.getString(KEY_SAVED_SCRIPTS, null)
            ?.let(::decodeSavedScripts)
            ?: emptyList()
        return PersistedLabDrafts(
            autoPourDraft = autoPour,
            customFuelDraft = customFuel,
            powderMixDraft = powderMix,
            scriptDraftText = scriptText,
            savedScripts = savedScripts
        )
    }

    fun saveAutoPourDraft(context: Context, draft: AutoPourDraft) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AUTO_POUR, encodeAutoPourDraft(draft))
            .apply()
    }

    fun saveCustomFuelDraft(context: Context, draft: CustomFuelDraft) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_FUEL, encodeCustomFuelDraft(draft))
            .apply()
    }

    fun savePowderMixDraft(context: Context, draft: PowderMixDraft) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_POWDER_MIX, encodePowderMixDraft(draft))
            .apply()
    }

    fun saveScriptDraftText(context: Context, text: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SCRIPT_TEXT, text)
            .apply()
    }

    fun saveScriptsList(context: Context, scripts: List<SavedFluidesScript>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_SCRIPTS, encodeSavedScripts(scripts))
            .apply()
    }

    fun exportAllToJsonObject(context: Context): JSONObject {
        val all = loadAll(context)
        return JSONObject().apply {
            put("autoPourDraft", JSONObject(encodeAutoPourDraft(all.autoPourDraft)))
            put("customFuelDraft", JSONObject(encodeCustomFuelDraft(all.customFuelDraft)))
            put("powderMixDraft", JSONObject(encodePowderMixDraft(all.powderMixDraft)))
            put("scriptDraftText", all.scriptDraftText)
            put("savedScripts", JSONArray(encodeSavedScripts(all.savedScripts)))
        }
    }

    fun restoreAllFromJsonObject(context: Context, obj: JSONObject): PersistedLabDrafts {
        val autoPour = obj.optJSONObject("autoPourDraft")
            ?.toString()
            ?.let(::decodeAutoPourDraft)
            ?: AutoPourDraft()
        val customFuel = obj.optJSONObject("customFuelDraft")
            ?.toString()
            ?.let(::decodeCustomFuelDraft)
            ?: CustomFuelDraft(
                activeSlotId = CustomFuelRegistry.getAllSpecs().first().slotId,
                creatingNew = false,
                spec = CustomFuelRegistry.getAllSpecs().first()
            )
        val powderMix = obj.optJSONObject("powderMixDraft")
            ?.toString()
            ?.let(::decodePowderMixDraft)
            ?: PowderMixDraft()
        val scriptText = obj.optString("scriptDraftText", FluidesScriptSamples.DEFAULT_SCRIPT)
            .ifBlank { FluidesScriptSamples.DEFAULT_SCRIPT }
        val savedScripts = obj.optJSONArray("savedScripts")
            ?.toString()
            ?.let(::decodeSavedScripts)
            ?: emptyList()
        saveAutoPourDraft(context, autoPour)
        saveCustomFuelDraft(context, customFuel)
        savePowderMixDraft(context, powderMix)
        saveScriptDraftText(context, scriptText)
        saveScriptsList(context, savedScripts)
        return PersistedLabDrafts(
            autoPourDraft = autoPour,
            customFuelDraft = customFuel,
            powderMixDraft = powderMix,
            scriptDraftText = scriptText,
            savedScripts = savedScripts
        )
    }

    fun encodeAutoPourDraft(draft: AutoPourDraft): String {
        val obj = JSONObject()
        obj.put("preBlended", draft.preBlended)
        val arr = JSONArray()
        draft.items.forEach { item ->
            arr.put(JSONObject().apply {
                put("materialId", item.materialId.toInt())
                put("amountMl", item.amountMl)
            })
        }
        obj.put("items", arr)
        return obj.toString()
    }

    fun decodeAutoPourDraft(raw: String): AutoPourDraft? = try {
        val obj = JSONObject(raw)
        val preBlended = obj.optBoolean("preBlended", true)
        val arr = obj.optJSONArray("items") ?: return null
        val items = mutableListOf<AutoPourDraftEntry>()
        for (i in 0 until arr.length()) {
            val itemObj = arr.getJSONObject(i)
            val matId = itemObj.optInt("materialId", MaterialType.KEROSENE.id.toInt()).toByte()
            val amount = itemObj.optInt("amountMl", 5000).coerceIn(250, 60000)
            if (MaterialCatalog.phase(matId) == PhaseState.LIQUID) {
                items += AutoPourDraftEntry(matId, amount)
            }
        }
        if (items.isEmpty()) AutoPourDraft(preBlended = preBlended)
        else AutoPourDraft(items = items, preBlended = preBlended)
    } catch (_: Exception) {
        null
    }

    fun encodeCustomFuelDraft(draft: CustomFuelDraft): String {
        val obj = JSONObject()
        obj.put("activeSlotId", draft.activeSlotId.toInt())
        obj.put("creatingNew", draft.creatingNew)
        val s = draft.spec
        val specObj = JSONObject().apply {
            put("slotId", s.slotId.toInt())
            put("name", s.name)
            put("formula", s.formula)
            put("baseColor", s.baseColor)
            put("accentColor", s.accentColor)
            put("density", s.density.toDouble())
            put("viscosity", s.viscosity)
            put("flashPointC", s.flashPointC.toDouble())
            put("autoIgnitionC", s.autoIgnitionC.toDouble())
            put("boilingPointC", s.boilingPointC.toDouble())
            put("combustionTempC", s.combustionTempC.toDouble())
            put("burnRatePerTick", s.burnRatePerTick.toDouble())
            put("flameColorStyle", s.flameColorStyle.toInt())
            put("miscibility", s.miscibility.name)
            put("producesSmoke", s.producesSmoke)
            put("isOxidizer", s.isOxidizer)
            put("isCustomized", s.isCustomized)
            put("isFlammable", s.isFlammable)
            put("defaultTempC", s.defaultTempC.toDouble())
            put("specificHeat", s.specificHeat.toDouble())
            put("thermalConductivity", s.thermalConductivity.toDouble())
            if (s.freezingPointC != null) put("freezingPointC", s.freezingPointC.toDouble()) else put("freezingPointC", JSONObject.NULL)
            put("isRocketPropellant", s.isRocketPropellant)
            if (s.baseMaterialName != null) put("baseMaterialName", s.baseMaterialName)
        }
        obj.put("spec", specObj)
        return obj.toString()
    }

    fun decodeCustomFuelDraft(raw: String): CustomFuelDraft? = try {
        val obj = JSONObject(raw)
        val activeSlotId = obj.optInt("activeSlotId", 43).toByte()
        val creatingNew = obj.optBoolean("creatingNew", false)
        val specObj = obj.optJSONObject("spec") ?: return null
        val fallback = CustomFuelRegistry.getSpec(activeSlotId) ?: CustomFuelRegistry.getAllSpecs().first()
        val spec = CustomFuelSpec(
            slotId = specObj.optInt("slotId", activeSlotId.toInt()).toByte(),
            name = specObj.optString("name", fallback.name),
            formula = specObj.optString("formula", fallback.formula),
            baseColor = specObj.optInt("baseColor", fallback.baseColor),
            accentColor = specObj.optInt("accentColor", fallback.accentColor),
            density = specObj.optDouble("density", fallback.density.toDouble()).toFloat(),
            viscosity = specObj.optInt("viscosity", fallback.viscosity).coerceIn(1, 10),
            flashPointC = specObj.optDouble("flashPointC", fallback.flashPointC.toDouble()).toFloat(),
            autoIgnitionC = specObj.optDouble("autoIgnitionC", fallback.autoIgnitionC.toDouble()).toFloat(),
            boilingPointC = specObj.optDouble("boilingPointC", fallback.boilingPointC.toDouble()).toFloat(),
            combustionTempC = specObj.optDouble("combustionTempC", fallback.combustionTempC.toDouble()).toFloat(),
            burnRatePerTick = specObj.optDouble("burnRatePerTick", fallback.burnRatePerTick.toDouble()).toFloat(),
            flameColorStyle = specObj.optInt("flameColorStyle", fallback.flameColorStyle.toInt()).toByte(),
            miscibility = runCatching {
                MiscibilityGroup.valueOf(specObj.optString("miscibility", fallback.miscibility.name))
            }.getOrDefault(fallback.miscibility),
            producesSmoke = specObj.optBoolean("producesSmoke", fallback.producesSmoke),
            isOxidizer = specObj.optBoolean("isOxidizer", fallback.isOxidizer),
            isCustomized = specObj.optBoolean("isCustomized", fallback.isCustomized),
            isFlammable = specObj.optBoolean("isFlammable", fallback.isFlammable),
            defaultTempC = specObj.optDouble("defaultTempC", fallback.defaultTempC.toDouble()).toFloat(),
            specificHeat = specObj.optDouble("specificHeat", fallback.specificHeat.toDouble()).toFloat(),
            thermalConductivity = specObj.optDouble("thermalConductivity", fallback.thermalConductivity.toDouble()).toFloat(),
            freezingPointC = if (specObj.has("freezingPointC") && !specObj.isNull("freezingPointC")) {
                specObj.optDouble("freezingPointC", -40.0).toFloat()
            } else fallback.freezingPointC,
            isRocketPropellant = specObj.optBoolean("isRocketPropellant", fallback.isRocketPropellant),
            baseMaterialName = if (specObj.has("baseMaterialName") && !specObj.isNull("baseMaterialName")) {
                specObj.optString("baseMaterialName", "").ifBlank { null }
            } else fallback.baseMaterialName
        )
        CustomFuelDraft(activeSlotId = activeSlotId, creatingNew = creatingNew, spec = spec)
    } catch (_: Exception) {
        null
    }

    fun encodePowderMixDraft(draft: PowderMixDraft): String {
        val obj = JSONObject()
        obj.put("selectedRecipeId", draft.selectedRecipeId)
        obj.put("isCustomMode", draft.isCustomMode)
        obj.put("customMixName", draft.customMixName)
        if (draft.customColorArgb != null) obj.put("customColorArgb", draft.customColorArgb)
        if (draft.flameabilityHint != null) obj.put("flameabilityHint", draft.flameabilityHint)
        obj.put("autoCraftOnMix", draft.dispenseMode == PowderDispenseMode.CRAFT)
        obj.put("dispenseMode", draft.dispenseMode.name)
        val arr = JSONArray()
        draft.ingredients.forEach { (mat, grains) ->
            arr.put(JSONObject().apply {
                put("materialId", mat.id.toInt())
                put("grains", grains)
            })
        }
        obj.put("ingredients", arr)
        return obj.toString()
    }

    fun decodePowderMixDraft(raw: String): PowderMixDraft? = try {
        val obj = JSONObject(raw)
        val selectedId = obj.optString("selectedRecipeId", PowderRecipeRegistry.recipes.first().id)
        val isCustom = obj.optBoolean("isCustomMode", false)
        val customName = obj.optString("customMixName", "My Powder Mix")
        val customColor = if (obj.has("customColorArgb") && !obj.isNull("customColorArgb")) {
            obj.optInt("customColorArgb")
        } else null
        val flameHint = if (obj.has("flameabilityHint") && !obj.isNull("flameabilityHint")) {
            obj.optString("flameabilityHint", "").ifBlank { null }
        } else null
        val autoCraft = obj.optBoolean("autoCraftOnMix", true)
        val mode = runCatching {
            val rawMode = obj.optString("dispenseMode", "")
            if (rawMode.isNotBlank()) PowderDispenseMode.valueOf(rawMode)
            else if (autoCraft) PowderDispenseMode.CRAFT else PowderDispenseMode.RAW
        }.getOrDefault(if (autoCraft) PowderDispenseMode.CRAFT else PowderDispenseMode.RAW)
        val arr = obj.optJSONArray("ingredients") ?: return null
        val ingredients = mutableListOf<Pair<MaterialType, Int>>()
        for (i in 0 until arr.length()) {
            val ingObj = arr.getJSONObject(i)
            val mat = MaterialType.fromId(ingObj.optInt("materialId", 0).toByte())
            val grains = ingObj.optInt("grains", 40).coerceIn(1, 2000)
            if (mat.phase == PhaseState.POWDER) {
                ingredients += mat to grains
            }
        }
        if (ingredients.isEmpty()) return null
        PowderMixDraft(
            selectedRecipeId = selectedId,
            isCustomMode = isCustom,
            customMixName = customName,
            customColorArgb = customColor,
            flameabilityHint = flameHint,
            autoCraftOnMix = mode == PowderDispenseMode.CRAFT,
            dispenseMode = mode,
            ingredients = ingredients
        )
    } catch (_: Exception) {
        null
    }

    fun encodeSavedScripts(list: List<SavedFluidesScript>): String {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("scriptText", s.scriptText)
                put("updatedAt", s.updatedAt)
            })
        }
        return arr.toString()
    }

    fun decodeSavedScripts(raw: String): List<SavedFluidesScript> = try {
        val arr = JSONArray(raw)
        val out = mutableListOf<SavedFluidesScript>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val id = obj.optString("id", "").ifBlank { continue }
            val name = obj.optString("name", "Script")
            val text = obj.optString("scriptText", "")
            val updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            if (text.isNotBlank()) {
                out += SavedFluidesScript(id = id, name = name, scriptText = text, updatedAt = updatedAt)
            }
        }
        out
    } catch (_: Exception) {
        emptyList()
    }
}
