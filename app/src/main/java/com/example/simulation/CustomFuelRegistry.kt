package com.example.simulation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
    val isCustomized: Boolean = false,
    val isFlammable: Boolean = true,
    val defaultTempC: Float = 22f,
    val specificHeat: Float = 2.0f,
    val thermalConductivity: Float = 0.16f,
    val freezingPointC: Float? = -40f,
    val isRocketPropellant: Boolean = true,
    val baseMaterialName: String? = null
)

object FlameabilityMath {
    fun burnXX(burnRatePerTick: Float, isFlammable: Boolean = true): Int? {
        if (!isFlammable || burnRatePerTick <= 0f) return null
        val rate = burnRatePerTick.coerceAtLeast(0.0001f)
        return (sqrt(rate / 8.0f) * 98f + 1f).roundToInt().coerceIn(1, 99)
    }

    fun heatYY(flashPointC: Float?, burnRatePerTick: Float, isFlammable: Boolean = true): Int? {
        if (!isFlammable || burnRatePerTick <= 0f || flashPointC == null) return null
        return (((flashPointC + 260f) / 1060f) * 95f + 1f).roundToInt().coerceIn(1, 99)
    }

    fun formatCode(burnRatePerTick: Float, flashPointC: Float?, isFlammable: Boolean = true): String? {
        val xx = burnXX(burnRatePerTick, isFlammable) ?: return null
        val yy = heatYY(flashPointC, burnRatePerTick, isFlammable) ?: return null
        return "${xx.toString().padStart(2, '0')}/${yy.toString().padStart(2, '0')}"
    }

    fun burnRateForXX(xx: Int): Float {
        val clamped = xx.coerceIn(1, 99)
        if (clamped == 1) return 0.0002f
        val norm = (clamped - 1f) / 98f
        return (norm * norm * 8.0f).coerceIn(0.0002f, 8.0f)
    }

    fun flashPointForYY(yy: Int): Float {
        val clamped = yy.coerceIn(1, 99)
        return (((clamped - 1f) / 95f) * 1060f) - 260f
    }

    fun ignitionTierLabel(yy: Int): String = when (yy.coerceIn(1, 99)) {
        in 1..20 -> "Spark / Cryo-Instant (-260°C to -48°C)"
        in 21..35 -> "Light Vapor / Warm Match (-37°C to 119°C)"
        in 36..55 -> "Open Flame / Preheated (131°C to 342°C)"
        in 56..75 -> "Hot Torch / Ember Ignition (354°C to 565°C)"
        else -> "Extreme Torch / 1,700°C+ Threshold (${flashPointForYY(yy).roundToInt()}°C)"
    }

    val YY_SCALE_REFERENCE: List<Pair<String, String>> = listOf(
        "YY 01" to "-260°C (cryogenic instant)",
        "YY 20" to "-48°C (petrol / volatile)",
        "YY 28" to "41°C (kerosene)",
        "YY 40" to "175°C (blast / heavy oil)",
        "YY 59" to "387°C (magnesium)",
        "YY 75" to "565°C (metal dust)",
        "YY 92" to "755°C (thermite)",
        "YY 99" to "833°C max ignition threshold"
    )
}

object CustomFuelRegistry {
    private const val PREFS_NAME = "fluides_custom_fuels"
    private const val KEY_SPECS = "custom_fuel_specs_json"
    const val FIRST_DYNAMIC_SLOT_ID = 116
    const val MAX_DYNAMIC_SLOT_ID = 126

    @Volatile
    var catalogVersion: Int = 0
        private set

    private val defaultSpecs = listOf(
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
            isCustomized = false,
            isFlammable = true,
            defaultTempC = 22f,
            specificHeat = 2.0f,
            thermalConductivity = 0.16f,
            freezingPointC = -50f,
            isRocketPropellant = true,
            baseMaterialName = "Kerosene (RP-1)"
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
            isCustomized = false,
            isFlammable = true,
            defaultTempC = 22f,
            specificHeat = 2.1f,
            thermalConductivity = 0.16f,
            freezingPointC = -40f,
            isRocketPropellant = true,
            baseMaterialName = "Methanol"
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
            isCustomized = false,
            isFlammable = true,
            defaultTempC = 22f,
            specificHeat = 1.9f,
            thermalConductivity = 0.14f,
            freezingPointC = -30f,
            isRocketPropellant = true,
            baseMaterialName = "Diesel"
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
            isCustomized = false,
            isFlammable = true,
            defaultTempC = 22f,
            specificHeat = 2.0f,
            thermalConductivity = 0.18f,
            freezingPointC = -45f,
            isRocketPropellant = true,
            baseMaterialName = "Nitromethane"
        )
    )

    @Volatile
    private var specsList: List<CustomFuelSpec> = defaultSpecs

    @Volatile
    private var specsById: Array<CustomFuelSpec?> = buildLookup(defaultSpecs)

    private fun buildLookup(list: List<CustomFuelSpec>): Array<CustomFuelSpec?> {
        val arr = arrayOfNulls<CustomFuelSpec>(128)
        list.forEach { spec ->
            val idx = spec.slotId.toInt()
            if (idx in arr.indices) arr[idx] = spec
        }
        return arr
    }

    fun isCustomId(id: Byte): Boolean {
        val v = id.toInt()
        return (v in 43..46) || (v in FIRST_DYNAMIC_SLOT_ID..MAX_DYNAMIC_SLOT_ID)
    }

    fun getSpec(slotId: Byte): CustomFuelSpec? {
        val idx = slotId.toInt()
        return if (idx in specsById.indices) specsById[idx] else null
    }

    fun getAllSpecs(): List<CustomFuelSpec> = specsList

    fun allocateNextSlotId(): Byte? {
        val current = specsById
        for (id in FIRST_DYNAMIC_SLOT_ID..MAX_DYNAMIC_SLOT_ID) {
            if (current[id] == null) return id.toByte()
        }
        return null
    }

    fun createNewSpec(context: Context?, specTemplate: CustomFuelSpec): CustomFuelSpec {
        val nextId = allocateNextSlotId() ?: specTemplate.slotId
        val created = specTemplate.copy(
            slotId = nextId,
            isCustomized = true
        )
        val updatedList = specsList.filterNot { it.slotId == nextId } + created
        specsList = updatedList
        specsById = buildLookup(updatedList)
        catalogVersion++
        context?.let { saveToPrefs(it, updatedList) }
        return created
    }

    fun updateSpec(context: Context?, updated: CustomFuelSpec) {
        val idInt = updated.slotId.toInt()
        if (!isCustomId(updated.slotId) && idInt !in FIRST_DYNAMIC_SLOT_ID..MAX_DYNAMIC_SLOT_ID) return
        val normalized = updated.copy(isCustomized = true)
        val existingIdx = specsList.indexOfFirst { it.slotId == updated.slotId }
        val nextList = if (existingIdx >= 0) {
            specsList.toMutableList().apply { this[existingIdx] = normalized }
        } else {
            specsList + normalized
        }
        specsList = nextList
        specsById = buildLookup(nextList)
        catalogVersion++
        context?.let { saveToPrefs(it, nextList) }
    }

    fun deleteSpec(context: Context?, slotId: Byte): Boolean {
        if (slotId.toInt() < FIRST_DYNAMIC_SLOT_ID) return false
        val nextList = specsList.filterNot { it.slotId == slotId }
        if (nextList.size == specsList.size) return false
        specsList = nextList
        specsById = buildLookup(nextList)
        catalogVersion++
        context?.let { saveToPrefs(it, nextList) }
        return true
    }

    fun resetLegacySlots(context: Context?) {
        val extra = specsList.filter { it.slotId.toInt() >= FIRST_DYNAMIC_SLOT_ID }
        val nextList = defaultSpecs + extra
        specsList = nextList
        specsById = buildLookup(nextList)
        catalogVersion++
        context?.let { saveToPrefs(it, nextList) }
    }

    fun specFromBaseMaterial(baseMatId: Byte, targetSlotId: Byte, customName: String? = null): CustomFuelSpec {
        val baseSpec = getSpec(baseMatId)
        if (baseSpec != null) {
            val cleanBaseName = baseSpec.name
            return baseSpec.copy(
                slotId = targetSlotId,
                name = customName ?: "$cleanBaseName Mod",
                isCustomized = true,
                baseMaterialName = cleanBaseName
            )
        }
        val m = MaterialType.fromId(baseMatId)
        val baseDisplay = m.displayName.substringBefore(" (")
        val flammable = m.flashPointC != null && m.burnRatePerTick > 0f
        return CustomFuelSpec(
            slotId = targetSlotId,
            name = customName ?: "$baseDisplay Blend",
            formula = "${m.formula}*",
            baseColor = m.baseColor,
            accentColor = m.accentColor,
            density = m.density.coerceIn(0.12f, 14.0f),
            viscosity = m.viscosity.coerceIn(1, 10),
            flashPointC = m.flashPointC ?: 80f,
            autoIgnitionC = m.autoIgnitionC ?: ((m.flashPointC ?: 80f) + 180f),
            boilingPointC = m.boilingPointC ?: 240f,
            combustionTempC = if (flammable) m.combustionTempC.coerceIn(600f, 3000f) else 1100f,
            burnRatePerTick = if (flammable) m.burnRatePerTick.coerceAtLeast(0.02f) else 0f,
            flameColorStyle = m.flameColorStyle,
            miscibility = if (m.miscibility == MiscibilityGroup.CRYOGEN) MiscibilityGroup.HYDROCARBON else m.miscibility,
            producesSmoke = m.producesSmoke,
            isOxidizer = m.isOxidizer,
            isCustomized = true,
            isFlammable = flammable,
            defaultTempC = m.defaultTempC,
            specificHeat = m.specificHeat,
            thermalConductivity = m.thermalConductivity,
            freezingPointC = m.freezingPointC,
            isRocketPropellant = m.isRocketPropellant,
            baseMaterialName = m.displayName
        )
    }

    fun loadFromPrefs(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_SPECS, null) ?: return
            val arr = JSONArray(raw)
            val defaultById = defaultSpecs.associateBy { it.slotId }
            val loadedMap = linkedMapOf<Byte, CustomFuelSpec>()
            defaultSpecs.forEach { loadedMap[it.slotId] = it }

            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val rawSlotInt = obj.optInt("slotId", -1)
                var slotId = rawSlotInt.toByte()
                if (!isCustomId(slotId)) {
                    if (rawSlotInt in 80 until FIRST_DYNAMIC_SLOT_ID) {
                        var freeSlot = FIRST_DYNAMIC_SLOT_ID
                        while (freeSlot <= MAX_DYNAMIC_SLOT_ID && loadedMap.containsKey(freeSlot.toByte())) {
                            freeSlot++
                        }
                        if (freeSlot <= MAX_DYNAMIC_SLOT_ID) {
                            slotId = freeSlot.toByte()
                        } else {
                            continue
                        }
                    } else {
                        continue
                    }
                }
                val fallback = defaultById[slotId] ?: defaultSpecs.first()
                val burnRate = obj.optDouble("burnRatePerTick", fallback.burnRatePerTick.toDouble()).toFloat()
                val flammable = if (obj.has("isFlammable")) obj.optBoolean("isFlammable", true) else burnRate > 0f
                val freezeVal = if (obj.has("freezingPointC") && !obj.isNull("freezingPointC")) {
                    obj.optDouble("freezingPointC", -40.0).toFloat()
                } else {
                    fallback.freezingPointC
                }
                val baseMatStr = if (obj.has("baseMaterialName") && !obj.isNull("baseMaterialName")) {
                    obj.optString("baseMaterialName", "").ifBlank { null }
                } else {
                    fallback.baseMaterialName
                }

                loadedMap[slotId] = CustomFuelSpec(
                    slotId = slotId,
                    name = obj.optString("name", fallback.name),
                    formula = obj.optString("formula", fallback.formula),
                    baseColor = obj.optInt("baseColor", fallback.baseColor),
                    accentColor = obj.optInt("accentColor", fallback.accentColor),
                    density = obj.optDouble("density", fallback.density.toDouble()).toFloat(),
                    viscosity = obj.optInt("viscosity", fallback.viscosity).coerceIn(1, 10),
                    flashPointC = obj.optDouble("flashPointC", fallback.flashPointC.toDouble()).toFloat(),
                    autoIgnitionC = obj.optDouble("autoIgnitionC", fallback.autoIgnitionC.toDouble()).toFloat(),
                    boilingPointC = obj.optDouble("boilingPointC", fallback.boilingPointC.toDouble()).toFloat(),
                    combustionTempC = obj.optDouble("combustionTempC", fallback.combustionTempC.toDouble()).toFloat(),
                    burnRatePerTick = burnRate,
                    flameColorStyle = obj.optInt("flameColorStyle", fallback.flameColorStyle.toInt()).toByte(),
                    miscibility = runCatching {
                        MiscibilityGroup.valueOf(obj.optString("miscibility", fallback.miscibility.name))
                    }.getOrDefault(fallback.miscibility),
                    producesSmoke = obj.optBoolean("producesSmoke", fallback.producesSmoke),
                    isOxidizer = obj.optBoolean("isOxidizer", fallback.isOxidizer),
                    isCustomized = obj.optBoolean("isCustomized", false),
                    isFlammable = flammable,
                    defaultTempC = obj.optDouble("defaultTempC", fallback.defaultTempC.toDouble()).toFloat(),
                    specificHeat = obj.optDouble("specificHeat", fallback.specificHeat.toDouble()).toFloat(),
                    thermalConductivity = obj.optDouble("thermalConductivity", fallback.thermalConductivity.toDouble()).toFloat(),
                    freezingPointC = freezeVal,
                    isRocketPropellant = obj.optBoolean("isRocketPropellant", fallback.isRocketPropellant),
                    baseMaterialName = baseMatStr
                )
            }
            val result = loadedMap.values.sortedBy { it.slotId.toInt() }
            specsList = result
            specsById = buildLookup(result)
            catalogVersion++
        } catch (_: Exception) {
            // Keep defaults if corrupt
        }
    }

    fun specToJsonObject(s: CustomFuelSpec): JSONObject {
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
        obj.put("isFlammable", s.isFlammable)
        obj.put("defaultTempC", s.defaultTempC.toDouble())
        obj.put("specificHeat", s.specificHeat.toDouble())
        obj.put("thermalConductivity", s.thermalConductivity.toDouble())
        if (s.freezingPointC != null) obj.put("freezingPointC", s.freezingPointC.toDouble()) else obj.put("freezingPointC", JSONObject.NULL)
        obj.put("isRocketPropellant", s.isRocketPropellant)
        if (s.baseMaterialName != null) obj.put("baseMaterialName", s.baseMaterialName)
        return obj
    }

    fun specFromJsonObject(obj: JSONObject, fallbackSlotId: Byte = FIRST_DYNAMIC_SLOT_ID.toByte()): CustomFuelSpec? {
        val name = obj.optString("name", "").trim()
        if (name.isBlank() && !obj.has("density")) return null
        val rawSlot = obj.optInt("slotId", fallbackSlotId.toInt()).toByte()
        val resolvedSlot = if (isCustomId(rawSlot)) rawSlot else fallbackSlotId
        val fallback = defaultSpecs.firstOrNull { it.slotId == resolvedSlot } ?: defaultSpecs.first()
        val burnRate = obj.optDouble("burnRatePerTick", fallback.burnRatePerTick.toDouble()).toFloat()
        val flammable = if (obj.has("isFlammable")) obj.optBoolean("isFlammable", true) else burnRate > 0f
        val freezeVal = if (obj.has("freezingPointC") && !obj.isNull("freezingPointC")) {
            obj.optDouble("freezingPointC", -40.0).toFloat()
        } else {
            fallback.freezingPointC
        }
        val baseMatStr = if (obj.has("baseMaterialName") && !obj.isNull("baseMaterialName")) {
            obj.optString("baseMaterialName", "").ifBlank { null }
        } else {
            fallback.baseMaterialName
        }
        return CustomFuelSpec(
            slotId = resolvedSlot,
            name = name.ifBlank { fallback.name },
            formula = obj.optString("formula", fallback.formula),
            baseColor = obj.optInt("baseColor", fallback.baseColor),
            accentColor = obj.optInt("accentColor", fallback.accentColor),
            density = obj.optDouble("density", fallback.density.toDouble()).toFloat().coerceIn(0.12f, 14.0f),
            viscosity = obj.optInt("viscosity", fallback.viscosity).coerceIn(1, 10),
            flashPointC = obj.optDouble("flashPointC", fallback.flashPointC.toDouble()).toFloat(),
            autoIgnitionC = obj.optDouble("autoIgnitionC", fallback.autoIgnitionC.toDouble()).toFloat(),
            boilingPointC = obj.optDouble("boilingPointC", fallback.boilingPointC.toDouble()).toFloat(),
            combustionTempC = obj.optDouble("combustionTempC", fallback.combustionTempC.toDouble()).toFloat(),
            burnRatePerTick = burnRate.coerceIn(0f, 8.0f),
            flameColorStyle = obj.optInt("flameColorStyle", fallback.flameColorStyle.toInt()).toByte(),
            miscibility = runCatching {
                MiscibilityGroup.valueOf(obj.optString("miscibility", fallback.miscibility.name))
            }.getOrDefault(fallback.miscibility),
            producesSmoke = obj.optBoolean("producesSmoke", fallback.producesSmoke),
            isOxidizer = obj.optBoolean("isOxidizer", fallback.isOxidizer),
            isCustomized = obj.optBoolean("isCustomized", true),
            isFlammable = flammable,
            defaultTempC = obj.optDouble("defaultTempC", fallback.defaultTempC.toDouble()).toFloat(),
            specificHeat = obj.optDouble("specificHeat", fallback.specificHeat.toDouble()).toFloat(),
            thermalConductivity = obj.optDouble("thermalConductivity", fallback.thermalConductivity.toDouble()).toFloat(),
            freezingPointC = freezeVal,
            isRocketPropellant = obj.optBoolean("isRocketPropellant", fallback.isRocketPropellant),
            baseMaterialName = baseMatStr
        )
    }

    fun importSingleSpec(context: Context?, spec: CustomFuelSpec): CustomFuelSpec {
        val existingAtSlot = getSpec(spec.slotId)
        val targetSlot: Byte = when {
            existingAtSlot == null && isCustomId(spec.slotId) -> spec.slotId
            existingAtSlot != null && !existingAtSlot.isCustomized -> spec.slotId
            existingAtSlot != null && existingAtSlot.name.equals(spec.name, ignoreCase = true) -> spec.slotId
            else -> allocateNextSlotId() ?: spec.slotId
        }
        val normalized = spec.copy(slotId = targetSlot, isCustomized = true)
        updateSpec(context, normalized)
        return normalized
    }

    fun replaceAllSpecs(context: Context?, importedSpecs: List<CustomFuelSpec>) {
        val merged = linkedMapOf<Byte, CustomFuelSpec>()
        defaultSpecs.forEach { merged[it.slotId] = it }
        importedSpecs.forEach { spec ->
            if (isCustomId(spec.slotId)) {
                merged[spec.slotId] = spec
            }
        }
        val nextList = merged.values.sortedBy { it.slotId.toInt() }
        specsList = nextList
        specsById = buildLookup(nextList)
        catalogVersion++
        context?.let { saveToPrefs(it, nextList) }
    }

    fun serializeSpecsToJsonArray(list: List<CustomFuelSpec> = specsList): JSONArray {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(specToJsonObject(s))
        }
        return arr
    }

    private fun saveToPrefs(context: Context, list: List<CustomFuelSpec>) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SPECS, serializeSpecsToJsonArray(list).toString())
                .apply()
        } catch (_: Exception) {
        }
    }
}
