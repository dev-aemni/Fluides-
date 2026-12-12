package com.example.simulation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class CustomFuelSpec(
    val slotId: Byte,
    val name: String,
    val formula: String,
    val baseColor: Int,
    val accentColor: Int,
    val density: Float,
    val viscosity: Int,
    val flashPointC: Float,
    val autoIgnitionC: Float,
    val boilingPointC: Float,
    val combustionTempC: Float,
    val burnRatePerTick: Float,
    val flameColorStyle: Byte,
    val miscibility: MiscibilityGroup,
    val producesSmoke: Boolean,
    val isOxidizer: Boolean,
    val isCustomized: Boolean = false
)

object CustomFuelRegistry {
    private const val PREFS_NAME = "fluides_custom_fuels"
    private const val KEY_SPECS = "custom_fuel_specs_json"

    private val defaultSpecs = arrayOf(
        CustomFuelSpec(
            slotId = 43,
            name = "Custom Blend A",
            formula = "Mix-A",
            baseColor = 0xFFEC4899.toInt(),
            accentColor = 0xFFF9A8D4.toInt(),
            density = 0.78f,
            viscosity = 2,
            flashPointC = 25f,
            autoIgnitionC = 220f,
            boilingPointC = 140f,
            combustionTempC = 1350f,
            burnRatePerTick = 0.22f,
            flameColorStyle = 2,
            miscibility = MiscibilityGroup.HYDROCARBON,
            producesSmoke = false,
            isOxidizer = false,
            isCustomized = false
        ),
        CustomFuelSpec(
            slotId = 44,
            name = "Custom Blend B",
            formula = "Mix-B",
            baseColor = 0xFF10B981.toInt(),
            accentColor = 0xFF6EE7B7.toInt(),
            density = 0.85f,
            viscosity = 3,
            flashPointC = 40f,
            autoIgnitionC = 250f,
            boilingPointC = 190f,
            combustionTempC = 1200f,
            burnRatePerTick = 0.16f,
            flameColorStyle = 5,
            miscibility = MiscibilityGroup.AMPHIPHILIC,
            producesSmoke = false,
            isOxidizer = false,
            isCustomized = false
        ),
        CustomFuelSpec(
            slotId = 45,
            name = "Custom Blend C",
            formula = "Mix-C",
            baseColor = 0xFF6366F1.toInt(),
            accentColor = 0xFFA5B4FC.toInt(),
            density = 0.94f,
            viscosity = 4,
            flashPointC = 55f,
            autoIgnitionC = 270f,
            boilingPointC = 230f,
            combustionTempC = 1500f,
            burnRatePerTick = 0.14f,
            flameColorStyle = 1,
            miscibility = MiscibilityGroup.HYDROCARBON,
            producesSmoke = true,
            isOxidizer = false,
            isCustomized = false
        ),
        CustomFuelSpec(
            slotId = 46,
            name = "Custom Blend D",
            formula = "Mix-D",
            baseColor = 0xFFF43F5E.toInt(),
            accentColor = 0xFFFDA4AF.toInt(),
            density = 1.08f,
            viscosity = 2,
            flashPointC = 18f,
            autoIgnitionC = 210f,
            boilingPointC = 120f,
            combustionTempC = 1850f,
            burnRatePerTick = 0.35f,
            flameColorStyle = 6,
            miscibility = MiscibilityGroup.AMPHIPHILIC,
            producesSmoke = false,
            isOxidizer = true,
            isCustomized = false
        )
    )

    @Volatile
    private var specs: Array<CustomFuelSpec> = defaultSpecs.copyOf()

    fun getSpec(slotId: Byte): CustomFuelSpec? {
        val idx = slotId.toInt() - 43
        return if (idx in specs.indices) specs[idx] else null
    }

    fun getAllSpecs(): List<CustomFuelSpec> = specs.toList()

    fun updateSpec(context: Context?, updated: CustomFuelSpec) {
        val idx = updated.slotId.toInt() - 43
        if (idx !in specs.indices) return
        val copy = specs.copyOf()
        copy[idx] = updated.copy(isCustomized = true)
        specs = copy
        context?.let { saveToPrefs(it, copy) }
    }

    fun loadFromPrefs(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_SPECS, null) ?: return
            val arr = JSONArray(raw)
            val loaded = defaultSpecs.copyOf()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val slotId = obj.optInt("slotId", -1).toByte()
                val idx = slotId.toInt() - 43
                if (idx !in loaded.indices) continue
                loaded[idx] = CustomFuelSpec(
                    slotId = slotId,
                    name = obj.optString("name", loaded[idx].name),
                    formula = obj.optString("formula", loaded[idx].formula),
                    baseColor = obj.optInt("baseColor", loaded[idx].baseColor),
                    accentColor = obj.optInt("accentColor", loaded[idx].accentColor),
                    density = obj.optDouble("density", loaded[idx].density.toDouble()).toFloat(),
                    viscosity = obj.optInt("viscosity", loaded[idx].viscosity),
                    flashPointC = obj.optDouble("flashPointC", loaded[idx].flashPointC.toDouble()).toFloat(),
                    autoIgnitionC = obj.optDouble("autoIgnitionC", loaded[idx].autoIgnitionC.toDouble()).toFloat(),
                    boilingPointC = obj.optDouble("boilingPointC", loaded[idx].boilingPointC.toDouble()).toFloat(),
                    combustionTempC = obj.optDouble("combustionTempC", loaded[idx].combustionTempC.toDouble()).toFloat(),
                    burnRatePerTick = obj.optDouble("burnRatePerTick", loaded[idx].burnRatePerTick.toDouble()).toFloat(),
                    flameColorStyle = obj.optInt("flameColorStyle", loaded[idx].flameColorStyle.toInt()).toByte(),
                    miscibility = runCatching {
                        MiscibilityGroup.valueOf(obj.optString("miscibility", loaded[idx].miscibility.name))
                    }.getOrDefault(loaded[idx].miscibility),
                    producesSmoke = obj.optBoolean("producesSmoke", loaded[idx].producesSmoke),
                    isOxidizer = obj.optBoolean("isOxidizer", loaded[idx].isOxidizer),
                    isCustomized = obj.optBoolean("isCustomized", false)
                )
            }
            specs = loaded
        } catch (_: Exception) {
            // Keep defaults if corrupt
        }
    }

    private fun saveToPrefs(context: Context, list: Array<CustomFuelSpec>) {
        try {
            val arr = JSONArray()
            list.forEach { s ->
                val obj = JSONObject()
                obj.put("slotId", s.slotId.toInt())
                obj.put("name", s.name)
                obj.put("formula", s.formula)
                obj.put("baseColor", s.baseColor)
                obj.put("accentColor", s.accentColor)
                obj.put("density", s.density.toDouble())
                obj.put("viscosity", s.viscosity)
                obj.put("flashPointC", s.flashPointC.toDouble())
                obj.put("autoIgnitionC", s.autoIgnitionC.toDouble())
                obj.put("boilingPointC", s.boilingPointC.toDouble())
                obj.put("combustionTempC", s.combustionTempC.toDouble())
                obj.put("burnRatePerTick", s.burnRatePerTick.toDouble())
                obj.put("flameColorStyle", s.flameColorStyle.toInt())
                obj.put("miscibility", s.miscibility.name)
                obj.put("producesSmoke", s.producesSmoke)
                obj.put("isOxidizer", s.isOxidizer)
                obj.put("isCustomized", s.isCustomized)
                arr.put(obj)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SPECS, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }
}
