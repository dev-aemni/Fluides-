package com.example.simulation

import android.content.Context
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ConcreteColorSwatch(
    val label: String,
    val baseColor: Int,
    val accentColor: Int
)

/**
 * Persists user customization for Solid Concrete color (concrete-only, default gray)
 * and Exploder block parameters (explosiveness 1..10 & lighting-up sensitivity 1..10).
 */
object BlockConfigRegistry {
    private const val PREFS_NAME = "fluides_block_configs"
    private const val KEY_CONCRETE_BASE = "concrete_base_color"
    private const val KEY_CONCRETE_ACCENT = "concrete_accent_color"
    private const val KEY_EXPLODER_POWER = "exploder_power"
    private const val KEY_EXPLODER_SENSITIVITY = "exploder_sensitivity"
    private const val KEY_ALKALI_VAPOR_SENSITIVITY = "alkali_vapor_sensitivity"
    private const val KEY_CANVAS_SIZE_SCALE = "canvas_size_scale"
    private const val KEY_BATTERY_VOLTAGE = "battery_voltage"
    private const val KEY_BATTERY_AMPS = "battery_amps"
    private const val KEY_BATTERY_POLARITY_NORMAL = "battery_polarity_normal"

    const val DEFAULT_CONCRETE_BASE: Int = 0xFF6B7280.toInt()
    const val DEFAULT_CONCRETE_ACCENT: Int = 0xFF9CA3AF.toInt()
    const val DEFAULT_EXPLODER_POWER: Int = 6
    const val DEFAULT_EXPLODER_SENSITIVITY: Int = 6
    const val DEFAULT_ALKALI_VAPOR_SENSITIVITY: Boolean = true
    const val DEFAULT_CANVAS_SIZE_SCALE: Int = CanvasSizeScale.DEFAULT_SCALE
    const val DEFAULT_BATTERY_VOLTAGE: Float = 12f
    const val DEFAULT_BATTERY_AMPS: Float = 8f
    const val DEFAULT_BATTERY_POLARITY_NORMAL: Boolean = true

    const val MIN_BATTERY_VOLTAGE: Float = 1.5f
    const val MAX_BATTERY_VOLTAGE: Float = 240f
    const val MIN_BATTERY_AMPS: Float = 0.5f
    const val MAX_BATTERY_AMPS: Float = 100f

    val concreteSwatches: List<ConcreteColorSwatch> = listOf(
        ConcreteColorSwatch("Default Gray", DEFAULT_CONCRETE_BASE, DEFAULT_CONCRETE_ACCENT),
        ConcreteColorSwatch("Charcoal Dark", 0xFF374151.toInt(), 0xFF6B7280.toInt()),
        ConcreteColorSwatch("Warm Sandstone", 0xFFD6B98C.toInt(), 0xFFEDD8B4.toInt()),
        ConcreteColorSwatch("Terracotta Red", 0xFFB85442.toInt(), 0xFFD97C6A.toInt()),
        ConcreteColorSwatch("Cobalt Slate", 0xFF3B6691.toInt(), 0xFF6495C2.toInt()),
        ConcreteColorSwatch("Sage Olive", 0xFF5F7A61.toInt(), 0xFF8AA88C.toInt()),
        ConcreteColorSwatch("Ochre Cream", 0xFFC79A4B.toInt(), 0xFFE6BE78.toInt()),
        ConcreteColorSwatch("Chalk White", 0xFFCBD5E1.toInt(), 0xFFF1F5F9.toInt()),
        ConcreteColorSwatch("Dusty Mauve", 0xFF7E5A75.toInt(), 0xFFA8839E.toInt()),
        ConcreteColorSwatch("Deep Indigo", 0xFF4338CA.toInt(), 0xFF818CF8.toInt())
    )

    @Volatile
    var concreteBaseColor: Int = DEFAULT_CONCRETE_BASE
        private set

    @Volatile
    var concreteAccentColor: Int = DEFAULT_CONCRETE_ACCENT
        private set

    @Volatile
    var exploderPower: Int = DEFAULT_EXPLODER_POWER
        private set

    @Volatile
    var exploderSensitivity: Int = DEFAULT_EXPLODER_SENSITIVITY
        private set

    @Volatile
    var alkaliVaporSensitivityEnabled: Boolean = DEFAULT_ALKALI_VAPOR_SENSITIVITY
        private set

    @Volatile
    var canvasSizeScale: Int = DEFAULT_CANVAS_SIZE_SCALE
        private set

    @Volatile
    var batteryVoltage: Float = DEFAULT_BATTERY_VOLTAGE
        private set

    @Volatile
    var batteryAmps: Float = DEFAULT_BATTERY_AMPS
        private set

    @Volatile
    var batteryPolarityNormal: Boolean = DEFAULT_BATTERY_POLARITY_NORMAL
        private set

    @Volatile
    var configVersion: Int = 0
        private set

    fun canvasScaleSpec(): CanvasScaleSpec = CanvasSizeScale.specFor(canvasSizeScale)

    fun canvasWidth(): Int = canvasScaleSpec().width

    fun canvasHeight(): Int = canvasScaleSpec().height

    fun batteryWatts(): Float = batteryVoltage * batteryAmps

    fun deriveAccentColor(baseArgb: Int): Int {
        val r = ((baseArgb shr 16) and 0xFF)
        val g = ((baseArgb shr 8) and 0xFF)
        val b = (baseArgb and 0xFF)
        val nr = min(255, max(0, (r + (255 - r) * 0.28f).roundToInt()))
        val ng = min(255, max(0, (g + (255 - g) * 0.28f).roundToInt()))
        val nb = min(255, max(0, (b + (255 - b) * 0.28f).roundToInt()))
        return (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    fun updateConcreteColor(context: Context?, baseArgb: Int, accentArgb: Int = deriveAccentColor(baseArgb)) {
        val opaqueBase = baseArgb or 0xFF000000.toInt()
        val opaqueAccent = accentArgb or 0xFF000000.toInt()
        concreteBaseColor = opaqueBase
        concreteAccentColor = opaqueAccent
        configVersion++
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putInt(KEY_CONCRETE_BASE, opaqueBase)
            ?.putInt(KEY_CONCRETE_ACCENT, opaqueAccent)
            ?.apply()
    }

    fun resetConcreteColor(context: Context?) {
        updateConcreteColor(context, DEFAULT_CONCRETE_BASE, DEFAULT_CONCRETE_ACCENT)
    }

    fun updateExploderConfig(context: Context?, power: Int, sensitivity: Int) {
        val p = power.coerceIn(1, 10)
        val s = sensitivity.coerceIn(1, 10)
        exploderPower = p
        exploderSensitivity = s
        configVersion++
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putInt(KEY_EXPLODER_POWER, p)
            ?.putInt(KEY_EXPLODER_SENSITIVITY, s)
            ?.apply()
    }

    fun updateAlkaliVaporSensitivity(context: Context?, enabled: Boolean) {
        alkaliVaporSensitivityEnabled = enabled
        configVersion++
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putBoolean(KEY_ALKALI_VAPOR_SENSITIVITY, enabled)
            ?.apply()
    }

    fun updateCanvasSizeScale(context: Context?, scale: Int) {
        val clamped = CanvasSizeScale.clampScale(scale)
        canvasSizeScale = clamped
        configVersion++
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putInt(KEY_CANVAS_SIZE_SCALE, clamped)
            ?.apply()
    }

    fun updateBatteryConfig(
        context: Context?,
        voltage: Float,
        amps: Float,
        polarityNormal: Boolean
    ) {
        val v = voltage.coerceIn(MIN_BATTERY_VOLTAGE, MAX_BATTERY_VOLTAGE)
        val a = amps.coerceIn(MIN_BATTERY_AMPS, MAX_BATTERY_AMPS)
        batteryVoltage = v
        batteryAmps = a
        batteryPolarityNormal = polarityNormal
        configVersion++
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putFloat(KEY_BATTERY_VOLTAGE, v)
            ?.putFloat(KEY_BATTERY_AMPS, a)
            ?.putBoolean(KEY_BATTERY_POLARITY_NORMAL, polarityNormal)
            ?.apply()
    }

    fun toJsonObject(): org.json.JSONObject = org.json.JSONObject().apply {
        put("concreteBaseColor", concreteBaseColor)
        put("concreteAccentColor", concreteAccentColor)
        put("exploderPower", exploderPower)
        put("exploderSensitivity", exploderSensitivity)
        put("alkaliVaporSensitivityEnabled", alkaliVaporSensitivityEnabled)
        put("canvasSizeScale", canvasSizeScale)
        put("batteryVoltage", batteryVoltage.toDouble())
        put("batteryAmps", batteryAmps.toDouble())
        put("batteryPolarityNormal", batteryPolarityNormal)
    }

    fun restoreFromJsonObject(context: Context?, obj: org.json.JSONObject) {
        val base = obj.optInt("concreteBaseColor", DEFAULT_CONCRETE_BASE)
        val accent = obj.optInt("concreteAccentColor", deriveAccentColor(base))
        val power = obj.optInt("exploderPower", DEFAULT_EXPLODER_POWER).coerceIn(1, 10)
        val sensitivity = obj.optInt("exploderSensitivity", DEFAULT_EXPLODER_SENSITIVITY).coerceIn(1, 10)
        val vaporSens = obj.optBoolean("alkaliVaporSensitivityEnabled", DEFAULT_ALKALI_VAPOR_SENSITIVITY)
        val scale = CanvasSizeScale.clampScale(obj.optInt("canvasSizeScale", DEFAULT_CANVAS_SIZE_SCALE))
        val v = obj.optDouble("batteryVoltage", DEFAULT_BATTERY_VOLTAGE.toDouble()).toFloat()
        val a = obj.optDouble("batteryAmps", DEFAULT_BATTERY_AMPS.toDouble()).toFloat()
        val pol = obj.optBoolean("batteryPolarityNormal", DEFAULT_BATTERY_POLARITY_NORMAL)
        updateConcreteColor(context, base, accent)
        updateExploderConfig(context, power, sensitivity)
        updateAlkaliVaporSensitivity(context, vaporSens)
        updateCanvasSizeScale(context, scale)
        updateBatteryConfig(context, v, a, pol)
    }

    fun loadFromPrefs(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            concreteBaseColor = prefs.getInt(KEY_CONCRETE_BASE, DEFAULT_CONCRETE_BASE)
            concreteAccentColor = prefs.getInt(KEY_CONCRETE_ACCENT, DEFAULT_CONCRETE_ACCENT)
            exploderPower = prefs.getInt(KEY_EXPLODER_POWER, DEFAULT_EXPLODER_POWER).coerceIn(1, 10)
            exploderSensitivity = prefs.getInt(KEY_EXPLODER_SENSITIVITY, DEFAULT_EXPLODER_SENSITIVITY).coerceIn(1, 10)
            alkaliVaporSensitivityEnabled = prefs.getBoolean(KEY_ALKALI_VAPOR_SENSITIVITY, DEFAULT_ALKALI_VAPOR_SENSITIVITY)
            canvasSizeScale = CanvasSizeScale.clampScale(prefs.getInt(KEY_CANVAS_SIZE_SCALE, DEFAULT_CANVAS_SIZE_SCALE))
            batteryVoltage = prefs.getFloat(KEY_BATTERY_VOLTAGE, DEFAULT_BATTERY_VOLTAGE)
                .coerceIn(MIN_BATTERY_VOLTAGE, MAX_BATTERY_VOLTAGE)
            batteryAmps = prefs.getFloat(KEY_BATTERY_AMPS, DEFAULT_BATTERY_AMPS)
                .coerceIn(MIN_BATTERY_AMPS, MAX_BATTERY_AMPS)
            batteryPolarityNormal = prefs.getBoolean(KEY_BATTERY_POLARITY_NORMAL, DEFAULT_BATTERY_POLARITY_NORMAL)
            configVersion++
        } catch (_: Exception) {
            // Keep defaults
        }
    }

    /**
     * Temperature (°C) needed to auto-trigger Exploder based on sensitivity 1..10:
     * Sens 10 = 45°C (hair-trigger), Sens 6 = 155°C, Sens 1 = 620°C (low sensitivity HE).
     */
    fun exploderTriggerTempC(sensitivity: Int = exploderSensitivity): Float {
        val s = sensitivity.coerceIn(1, 10)
        return when (s) {
            10 -> 45f
            9 -> 68f
            8 -> 95f
            7 -> 125f
            6 -> 155f
            5 -> 205f
            4 -> 275f
            3 -> 365f
            2 -> 480f
            else -> 620f
        }
    }

    fun exploderFlashPointC(sensitivity: Int = exploderSensitivity): Float {
        return (exploderTriggerTempC(sensitivity) * 0.72f).coerceAtLeast(30f)
    }

    fun exploderBurnRate(power: Int = exploderPower): Float {
        val p = power.coerceIn(1, 10)
        // Maps cleanly to XX flameability speed ~25..99
        return 0.6f + (p - 1) * 0.82f
    }

    fun exploderRadiusCells(power: Int = exploderPower): Int {
        return 3 + power.coerceIn(1, 10)
    }

    fun exploderForce(power: Int = exploderPower): Float {
        return 1.6f + power.coerceIn(1, 10) * 0.48f
    }

    fun exploderPeakTempC(power: Int = exploderPower): Float {
        return 1650f + power.coerceIn(1, 10) * 145f
    }

    fun sensitivityLabel(sensitivity: Int = exploderSensitivity): String = when (sensitivity.coerceIn(1, 10)) {
        in 9..10 -> "Hair-Trigger"
        in 7..8 -> "High"
        in 5..6 -> "Standard"
        in 3..4 -> "Low"
        else -> "Insensitive"
    }

    fun powerLabel(power: Int = exploderPower): String = when (power.coerceIn(1, 10)) {
        in 9..10 -> "Seismic Demolition"
        in 7..8 -> "Heavy Breacher"
        in 5..6 -> "Standard Charge"
        in 3..4 -> "Compact Pop"
        else -> "Micro Firecracker"
    }
}
