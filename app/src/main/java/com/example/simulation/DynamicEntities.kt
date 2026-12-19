package com.example.simulation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Physically inspired blackbody radiation curve converting temperature in Kelvin
 * to an opaque ARGB color.
 *
 * Below ~650 K (~377 °C) returns 0 (no visible incandescence).
 * 650–1000 K: deep cherry red -> glowing red
 * 1000–1800 K: red-orange -> bright orange
 * 1800–3000 K: amber-yellow -> warm white
 * 3000–6500+ K: incandescent crisp white -> bluish-white arc glow
 */
fun kelvinToRgb(kelvin: Float): Int {
    if (kelvin < 650f) return 0
    val k = kelvin.coerceIn(650f, 12000f)
    val intensity = ((k - 650f) / 1100f).coerceIn(0f, 1f)

    // Standard Tanner Helland approximation for color temperature > 1000 K,
    // smoothly blended down to cherry red at 650 K.
    val t = (k.coerceAtLeast(1000f)) / 100f
    val rawR: Float
    val rawG: Float
    val rawB: Float
    if (t <= 66f) {
        rawR = 255f
        rawG = (99.4708025861f * ln(t.toDouble()) - 161.1195681661).toFloat().coerceIn(0f, 255f)
        rawB = if (t <= 19f) {
            0f
        } else {
            (138.5177312231f * ln((t - 10f).toDouble()) - 305.0447927307).toFloat().coerceIn(0f, 255f)
        }
    } else {
        rawR = (329.698727446 * (t - 60f).toDouble().pow(-0.1332047592)).toFloat().coerceIn(0f, 255f)
        rawG = (288.1221695283 * (t - 60f).toDouble().pow(-0.0755148492)).toFloat().coerceIn(0f, 255f)
        rawB = 255f
    }

    val r = (rawR * (0.35f + 0.65f * intensity)).roundToInt().coerceIn(0, 255)
    val g = (rawG * intensity).roundToInt().coerceIn(0, 255)
    val b = (rawB * intensity).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * Blend intensity (0..1) of incandescence over a base material color using Kelvin glow.
 */
fun kelvinGlowBlend(tempC: Float): Float {
    val kelvin = tempC + 273.15f
    if (kelvin < 650f) return 0f
    return ((kelvin - 650f) / 1450f).coerceIn(0f, 0.96f)
}

/**
 * Blueprint for a standard or user-built Custom Dynamite bomb packed with existing powders/items.
 */
data class DynamiteSpec(
    val id: String,
    val name: String,
    val casingColor: Int,
    val bandColor: Int = 0xFF1F2937.toInt(),
    val fuseSeconds: Float = 2.6f,
    val power: Int = 6,
    val payloadIds: List<Byte> = emptyList(),
    val isCustom: Boolean = false
)

/**
 * Movable, lightable, throwable Dynamite rigid body.
 */
class DynamiteEntity(
    val uid: Int,
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var angle: Float = 0f,
    var angularVel: Float = 0f,
    var spec: DynamiteSpec,
    var lit: Boolean = false,
    var fuseRemaining: Float = spec.fuseSeconds,
    var held: Boolean = false,
    var detonateOnDrop: Boolean = true,
    var peakFallSpeed: Float = 0f,
    var age: Float = 0f,
    var detonated: Boolean = false
)

enum class CreatureKind { T_REX, CHICKEN }

enum class CreatureState {
    PATROL,
    CHASE,
    ATTACK,
    FLEE,
    RECOIL,
    BURNING,
    DYING,
    DEAD
}

/**
 * Autonomous living creature (Robotic T-Rex or Chicken) rendered at crisp 2x sub-pixel resolution.
 */
class CreatureEntity(
    val uid: Int,
    val kind: CreatureKind,
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var facing: Int = 1,
    var hp: Float = if (kind == CreatureKind.T_REX) 140f else 32f,
    val maxHp: Float = if (kind == CreatureKind.T_REX) 140f else 32f,
    var state: CreatureState = CreatureState.PATROL,
    var stateTimer: Float = 0f,
    var walkPhase: Float = 0f,
    var jawOpen: Float = 0f,
    var tailPhase: Float = 0f,
    var eyeBlinkTimer: Float = 2.4f,
    var burnTimer: Float = 0f,
    var acidTimer: Float = 0f,
    var damageFlash: Float = 0f,
    var attackCooldown: Float = 0f,
    var onGround: Boolean = false,
    var targetUid: Int = -1,
    var killCount: Int = 0,
    var roarTimer: Float = 0f,
    var wingPhase: Float = 0f,
    var peckTimer: Float = 0f,
    var removeAfterDeathTimer: Float = 4.5f,
    var alive: Boolean = true
)

/**
 * Persists user-created custom Dynamite recipes packed with any existing powders/items.
 */
object DynamicEntityRegistry {
    private const val PREFS_NAME = "fluides_custom_dynamites"
    private const val KEY_SPECS = "dynamite_specs_json"

    val casingSwatches: List<Pair<String, Int>> = listOf(
        "Classic Red" to 0xFFDC2626.toInt(),
        "Hazard Amber" to 0xFFD97706.toInt(),
        "Cobalt Core" to 0xFF2563EB.toInt(),
        "Volt Emerald" to 0xFF059669.toInt(),
        "Thermal Purple" to 0xFF7C3AED.toInt(),
        "Graphite Dark" to 0xFF334155.toInt(),
        "Signal Cyan" to 0xFF0891B2.toInt(),
        "Titanium Light" to 0xFF94A3B8.toInt()
    )

    val defaultSpecs: List<DynamiteSpec> = listOf(
        DynamiteSpec(
            id = "classic_tnt",
            name = "Classic TNT",
            casingColor = 0xFFDC2626.toInt(),
            bandColor = 0xFF1F2937.toInt(),
            fuseSeconds = 2.6f,
            power = 6,
            payloadIds = listOf(MaterialType.FLASH_POWDER.id, MaterialType.CHARCOAL_DUST.id)
        ),
        DynamiteSpec(
            id = "thermite_charge",
            name = "Thermite Charge",
            casingColor = 0xFFD97706.toInt(),
            bandColor = 0xFF78350F.toInt(),
            fuseSeconds = 2.8f,
            power = 7,
            payloadIds = listOf(MaterialType.THERMITE.id, MaterialType.IRON_FILINGS.id, MaterialType.ALUMINUM_DUST.id)
        ),
        DynamiteSpec(
            id = "flash_bang",
            name = "Flash Bang",
            casingColor = 0xFF0891B2.toInt(),
            bandColor = 0xFF0F172A.toInt(),
            fuseSeconds = 1.8f,
            power = 5,
            payloadIds = listOf(MaterialType.MAGNESIUM_GRAIN.id, MaterialType.WHITE_FOUNTAIN_DUST.id, MaterialType.SPARK.id)
        ),
        DynamiteSpec(
            id = "crimson_star",
            name = "Crimson Star",
            casingColor = 0xFFBE123C.toInt(),
            bandColor = 0xFF1E293B.toInt(),
            fuseSeconds = 2.4f,
            power = 7,
            payloadIds = listOf(MaterialType.STRONTIUM_SALT.id, MaterialType.DRAGON_BREATH_DUST.id)
        ),
        DynamiteSpec(
            id = "hydro_sodium",
            name = "Sodium Hydro",
            casingColor = 0xFF2563EB.toInt(),
            bandColor = 0xFFE2E8F0.toInt(),
            fuseSeconds = 2.2f,
            power = 8,
            payloadIds = listOf(MaterialType.SODIUM.id, MaterialType.WATER.id)
        )
    )

    @Volatile
    private var cachedSpecs: List<DynamiteSpec> = defaultSpecs

    @Volatile
    var activeSpecId: String = defaultSpecs.first().id
        private set

    fun allSpecs(): List<DynamiteSpec> = cachedSpecs

    fun activeSpec(): DynamiteSpec =
        cachedSpecs.firstOrNull { it.id == activeSpecId } ?: defaultSpecs.first()

    fun selectSpec(specId: String) {
        if (cachedSpecs.any { it.id == specId }) {
            activeSpecId = specId
        }
    }

    fun saveCustomSpec(context: Context?, spec: DynamiteSpec): DynamiteSpec {
        val cleanName = spec.name.trim().ifEmpty { "Custom Bomb" }.take(24)
        val cleanId = spec.id.ifBlank { "custom_${System.currentTimeMillis()}" }
        val normalized = spec.copy(
            id = cleanId,
            name = cleanName,
            fuseSeconds = spec.fuseSeconds.coerceIn(0.6f, 8.0f),
            power = spec.power.coerceIn(2, 10),
            payloadIds = spec.payloadIds.distinct().take(6),
            isCustom = true
        )
        val mutable = cachedSpecs.toMutableList()
        val existingIdx = mutable.indexOfFirst { it.id == normalized.id }
        if (existingIdx >= 0) {
            mutable[existingIdx] = normalized
        } else {
            mutable.add(normalized)
        }
        cachedSpecs = mutable
        activeSpecId = normalized.id
        persistCustomSpecs(context)
        return normalized
    }

    fun deleteCustomSpec(context: Context?, specId: String) {
        val existing = cachedSpecs.firstOrNull { it.id == specId } ?: return
        if (!existing.isCustom) return
        cachedSpecs = cachedSpecs.filterNot { it.id == specId }
        if (activeSpecId == specId) {
            activeSpecId = defaultSpecs.first().id
        }
        persistCustomSpecs(context)
    }

    fun resetCustomSpecsForTest() {
        cachedSpecs = defaultSpecs
        activeSpecId = defaultSpecs.first().id
    }

    fun loadFromPrefs(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_SPECS, null) ?: return
            val arr = JSONArray(raw)
            val loaded = mutableListOf<DynamiteSpec>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name", "Custom Bomb").take(24)
                val casing = obj.optInt("casingColor", 0xFFDC2626.toInt()) or 0xFF000000.toInt()
                val band = obj.optInt("bandColor", 0xFF1F2937.toInt()) or 0xFF000000.toInt()
                val fuse = obj.optDouble("fuseSeconds", 2.6).toFloat().coerceIn(0.6f, 8.0f)
                val power = obj.optInt("power", 6).coerceIn(2, 10)
                val payloadArr = obj.optJSONArray("payloadIds")
                val payloads = mutableListOf<Byte>()
                if (payloadArr != null) {
                    for (p in 0 until payloadArr.length()) {
                        payloads.add(payloadArr.optInt(p).toByte())
                    }
                }
                loaded.add(
                    DynamiteSpec(
                        id = id,
                        name = name,
                        casingColor = casing,
                        bandColor = band,
                        fuseSeconds = fuse,
                        power = power,
                        payloadIds = payloads.distinct().take(6),
                        isCustom = true
                    )
                )
            }
            if (loaded.isNotEmpty()) {
                cachedSpecs = defaultSpecs + loaded
            }
        } catch (_: Exception) {
            cachedSpecs = defaultSpecs
        }
    }

    private fun persistCustomSpecs(context: Context?) {
        if (context == null) return
        try {
            val customs = cachedSpecs.filter { it.isCustom }
            val arr = JSONArray()
            for (s in customs) {
                val obj = JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("casingColor", s.casingColor)
                    put("bandColor", s.bandColor)
                    put("fuseSeconds", s.fuseSeconds.toDouble())
                    put("power", s.power)
                    val pArr = JSONArray()
                    s.payloadIds.forEach { pArr.put(it.toInt() and 0xFF) }
                    put("payloadIds", pArr)
                }
                arr.put(obj)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SPECS, arr.toString())
                .apply()
        } catch (_: Exception) {
            // Best effort
        }
    }
}

/**
 * Crisp 2x pixel-art rasterization helper writing into FluidEngine's 2x ARGB pixelBuffer.
 */
object DynamicEntityRenderer {
    private inline fun putPx(buf: IntArray, rw: Int, rh: Int, px: Int, py: Int, color: Int) {
        if (px in 0 until rw && py in 0 until rh) {
            buf[py * rw + px] = color
        }
    }

    private fun fillRect(buf: IntArray, rw: Int, rh: Int, x0: Int, y0: Int, w: Int, h: Int, color: Int) {
        for (dy in 0 until h) {
            val py = y0 + dy
            if (py !in 0 until rh) continue
            val row = py * rw
            for (dx in 0 until w) {
                val px = x0 + dx
                if (px in 0 until rw) buf[row + px] = color
            }
        }
    }

    private fun drawDisc(buf: IntArray, rw: Int, rh: Int, cx: Int, cy: Int, r: Int, color: Int) {
        val r2 = r * r
        for (dy in -r..r) {
            val py = cy + dy
            if (py !in 0 until rh) continue
            val row = py * rw
            for (dx in -r..r) {
                if (dx * dx + dy * dy <= r2) {
                    val px = cx + dx
                    if (px in 0 until rw) buf[row + px] = color
                }
            }
        }
    }

    private fun drawRing(buf: IntArray, rw: Int, rh: Int, cx: Int, cy: Int, r: Int, color: Int) {
        val inner = (r - 1) * (r - 1)
        val outer = r * r
        for (dy in -r..r) {
            val py = cy + dy
            if (py !in 0 until rh) continue
            val row = py * rw
            for (dx in -r..r) {
                val d2 = dx * dx + dy * dy
                if (d2 in inner..outer) {
                    val px = cx + dx
                    if (px in 0 until rw) buf[row + px] = color
                }
            }
        }
    }

    private fun shadeColor(color: Int, factor: Float): Int {
        val r = (((color shr 16) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        val g = (((color shr 8) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        val b = ((color and 0xFF) * factor).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun renderDynamite(
        buf: IntArray,
        rw: Int,
        rh: Int,
        d: DynamiteEntity,
        tick: Int
    ) {
        val cx = (d.x * 2f).roundToInt()
        val cy = (d.y * 2f).roundToInt()
        val base = d.spec.casingColor
        val highlight = shadeColor(base, 1.30f)
        val shadow = shadeColor(base, 0.62f)
        val band = d.spec.bandColor

        if (d.held) {
            drawRing(buf, rw, rh, cx, cy, 8, 0xFF38BDF8.toInt())
        }

        val cosA = cos(d.angle)
        val sinA = sin(d.angle)

        // Draw 3-stick bundle body (local coords: x in -2..2, y in -4..4)
        for (ly in -4..4) {
            val isBand = (ly == -2 || ly == 2)
            for (lx in -3..3) {
                val px = cx + (lx * cosA - ly * sinA).roundToInt()
                val py = cy + (lx * sinA + ly * cosA).roundToInt()
                val col = when {
                    isBand -> band
                    lx == -3 || lx == 3 -> shadow
                    lx == -1 -> highlight
                    lx == 1 -> shadow
                    else -> base
                }
                putPx(buf, rw, rh, px, py, col)
            }
        }

        // Top brass crimp cap
        val capX = cx + (4f * sinA).roundToInt()
        val capY = cy - (4f * cosA).roundToInt()
        fillRect(buf, rw, rh, capX - 1, capY - 1, 3, 2, 0xFFFACC15.toInt())

        // Fuse rope proportional to remaining fuse
        val ratio = if (d.lit) (d.fuseRemaining / d.spec.fuseSeconds.coerceAtLeast(0.1f)).coerceIn(0f, 1f) else 1f
        val fuseLen = (2 + (ratio * 4f).roundToInt())
        var tipX = capX
        var tipY = capY
        for (s in 1..fuseLen) {
            val lx = if (s >= 3) s - 2 else 0
            val ly = -4 - s
            tipX = cx + (lx * cosA - ly * sinA).roundToInt()
            tipY = cy + (lx * sinA + ly * cosA).roundToInt()
            putPx(buf, rw, rh, tipX, tipY, if (s % 2 == 0) 0xFFD6D3D1.toInt() else 0xFF78716C.toInt())
        }

        // Crisp spark tip when lit
        if (d.lit) {
            val sparkColor = if ((tick + d.uid) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFFF97316.toInt()
            drawDisc(buf, rw, rh, tipX, tipY, 2, 0xFFFACC15.toInt())
            putPx(buf, rw, rh, tipX, tipY, sparkColor)
            val urg = (1f - ratio)
            if (urg > 0.65f && (tick % 4) < 2) {
                drawRing(buf, rw, rh, cx, cy, 6, 0xFFEF4444.toInt())
            }
        }
    }

    fun renderCreature(
        buf: IntArray,
        rw: Int,
        rh: Int,
        c: CreatureEntity,
        tick: Int
    ) {
        if (c.kind == CreatureKind.T_REX) {
            renderTRex(buf, rw, rh, c, tick)
        } else {
            renderChicken(buf, rw, rh, c, tick)
        }
    }

    private fun renderTRex(buf: IntArray, rw: Int, rh: Int, c: CreatureEntity, tick: Int) {
        val f = c.facing
        val baseX = (c.x * 2f).roundToInt()
        val baseY = (c.y * 2f).roundToInt()
        val dead = !c.alive || c.state == CreatureState.DEAD
        val flashWhite = c.damageFlash > 0.04f
        val burning = c.state == CreatureState.BURNING || c.burnTimer > 0.1f
        val acidized = c.acidTimer > 0.08f

        // Metallic bio-mech robotic palette
        val armor = when {
            flashWhite -> 0xFFFFFFFF.toInt()
            dead -> 0xFF475569.toInt()
            burning -> 0xFF991B1B.toInt()
            acidized -> 0xFF65A30D.toInt()
            else -> 0xFF2F5E4E.toInt()
        }
        val armorLight = when {
            flashWhite -> 0xFFFFFFFF.toInt()
            dead -> 0xFF64748B.toInt()
            burning -> 0xFFDC2626.toInt()
            acidized -> 0xFF84CC16.toInt()
            else -> 0xFF4ADE80.toInt()
        }
        val chassisDark = if (flashWhite) 0xFFE2E8F0.toInt() else 0xFF1E293B.toInt()
        val metalSilver = if (flashWhite) 0xFFFFFFFF.toInt() else 0xFF94A3B8.toInt()
        val eyeColor = when {
            dead -> 0xFF334155.toInt()
            c.state == CreatureState.CHASE || c.state == CreatureState.ATTACK -> 0xFFEF4444.toInt()
            c.state == CreatureState.RECOIL || burning -> 0xFFFACC15.toInt()
            else -> 0xFF38BDF8.toInt()
        }

        // Collapse slightly when dead/dying
        val dropY = if (dead) 5 else 0
        val bob = if (dead) 0 else (abs(sin(c.walkPhase)) * 1.4f).roundToInt()
        val ox = baseX
        val oy = baseY + dropY - bob

        // Tail (segmented articulated swaying tail)
        val tailSway = if (dead) 0 else (sin(c.tailPhase) * 2.2f).roundToInt()
        for (seg in 0..4) {
            val tx = ox - f * (5 + seg * 2)
            val ty = oy - 2 + (seg * (if (dead) 1 else 0)) + ((tailSway * seg) / 4)
            val th = (4 - (seg / 2)).coerceAtLeast(1)
            fillRect(buf, rw, rh, tx - 1, ty - th / 2, 3, th, if (seg % 2 == 0) armor else chassisDark)
            putPx(buf, rw, rh, tx, ty - th / 2, armorLight)
        }

        // Back leg & Front leg (2-phase heavy robotic stomping stride)
        val strideA = if (dead) 0 else (sin(c.walkPhase) * 3.0f).roundToInt()
        val strideB = -strideA
        val liftA = if (dead) 0 else (-cos(c.walkPhase).coerceAtLeast(0f) * 2.0f).roundToInt()
        val liftB = if (dead) 0 else (cos(c.walkPhase).coerceAtMost(0f) * 2.0f).roundToInt()

        // Back leg (darker depth layer)
        fillRect(buf, rw, rh, ox - f * 2 + strideB - 1, oy + 1 + liftB, 3, 5, chassisDark)
        fillRect(buf, rw, rh, ox - f * 1 + strideB - 1, oy + 5 + liftB, 4, 2, metalSilver)

        // Torso (heavy riveted mech hull)
        fillRect(buf, rw, rh, ox - 5, oy - 4, 10, 7, armor)
        fillRect(buf, rw, rh, ox - 4, oy - 5, 8, 2, armorLight)
        // Underbelly hydraulic plate
        fillRect(buf, rw, rh, ox - 3, oy + 1, 6, 2, metalSilver)
        // Dorsal robotic spines & glowing power core
        putPx(buf, rw, rh, ox - f * 3, oy - 6, metalSilver)
        putPx(buf, rw, rh, ox - f * 1, oy - 6, eyeColor)
        putPx(buf, rw, rh, ox + f * 1, oy - 6, metalSilver)

        // Front leg (closer bright layer)
        fillRect(buf, rw, rh, ox + f * 1 + strideA - 1, oy + 2 + liftA, 3, 5, armor)
        putPx(buf, rw, rh, ox + f * 1 + strideA, oy + 4 + liftA, metalSilver) // knee rivet
        fillRect(buf, rw, rh, ox + f * 2 + strideA - 1, oy + 6 + liftA, 4, 2, metalSilver)

        // Tiny robotic claw arm
        val armX = ox + f * 5
        fillRect(buf, rw, rh, armX - (if (f < 0) 2 else 0), oy - 1, 3, 2, metalSilver)
        putPx(buf, rw, rh, armX + f * 2, oy, eyeColor)

        // Neck & Head
        val headX = ox + f * 6
        val headY = oy - 9 + (if (dead) 4 else 0)
        // Neck piston
        fillRect(buf, rw, rh, ox + f * 3 - 1, headY + 3, 4, 5, armor)
        putPx(buf, rw, rh, ox + f * 4, headY + 4, chassisDark)

        // Upper skull & snout
        val skullLeft = if (f > 0) headX - 2 else headX - 6
        fillRect(buf, rw, rh, skullLeft, headY - 2, 9, 5, armor)
        fillRect(buf, rw, rh, skullLeft + 1, headY - 3, 7, 1, armorLight)

        // Upper sharp titanium teeth
        val jawDrop = (c.jawOpen * 3.5f).roundToInt().coerceIn(0, 4)
        for (t in 0..2) {
            putPx(buf, rw, rh, headX + f * (2 + t * 2 - 1), headY + 3, 0xFFF8FAFC.toInt())
        }

        // Articulated hinged lower jaw
        val jawLeft = if (f > 0) headX - 1 else headX - 5
        fillRect(buf, rw, rh, jawLeft, headY + 3 + jawDrop, 7, 2, chassisDark)
        fillRect(buf, rw, rh, jawLeft, headY + 4 + jawDrop, 6, 1, metalSilver)

        // Glowing LED robotic visor eye
        val blink = !dead && c.eyeBlinkTimer <= 0.12f
        if (!blink) {
            putPx(buf, rw, rh, headX + f * 1, headY, eyeColor)
            putPx(buf, rw, rh, headX + f * 2, headY, 0xFFFFFFFF.toInt())
        } else {
            putPx(buf, rw, rh, headX + f * 1, headY, chassisDark)
        }

        // Active status overlays: flames / acid sizzle
        if (burning && (tick % 3) != 0) {
            putPx(buf, rw, rh, ox - 2 + (tick % 5), oy - 7, 0xFFF97316.toInt())
            putPx(buf, rw, rh, ox + f * 3, headY - 4, 0xFFFACC15.toInt())
        }
        if (acidized && (tick % 2) == 0) {
            putPx(buf, rw, rh, ox - 1 + ((tick / 2) % 6), oy - 5, 0xFFBEF264.toInt())
            putPx(buf, rw, rh, ox + f * 2, oy, 0xFFA3E635.toInt())
        }

        // Subtle health bar only when injured & alive
        if (!dead && c.hp < c.maxHp) {
            val pct = (c.hp / c.maxHp).coerceIn(0f, 1f)
            val barW = 12
            val filled = (barW * pct).roundToInt().coerceAtLeast(1)
            fillRect(buf, rw, rh, ox - 6, headY - 6, barW, 2, 0xFF0F172A.toInt())
            val barCol = if (pct > 0.5f) 0xFF4ADE80.toInt() else if (pct > 0.25f) 0xFFFACC15.toInt() else 0xFFEF4444.toInt()
            fillRect(buf, rw, rh, ox - 6, headY - 6, filled, 2, barCol)
        }
    }

    private fun renderChicken(buf: IntArray, rw: Int, rh: Int, c: CreatureEntity, tick: Int) {
        val f = c.facing
        val ox = (c.x * 2f).roundToInt()
        val oy = (c.y * 2f).roundToInt()
        val dead = !c.alive || c.state == CreatureState.DEAD
        val flashWhite = c.damageFlash > 0.04f
        val burning = c.state == CreatureState.BURNING || c.burnTimer > 0.1f
        val acidized = c.acidTimer > 0.08f

        val body = when {
            flashWhite -> 0xFFFFFFFF.toInt()
            dead -> 0xFF64748B.toInt()
            burning -> 0xFFEA580C.toInt()
            acidized -> 0xFF84CC16.toInt()
            else -> 0xFFF8FAFC.toInt()
        }
        val wingCol = if (dead) 0xFF475569.toInt() else if (flashWhite) 0xFFFFFFFF.toInt() else 0xFFE2E8F0.toInt()
        val comb = if (dead) 0xFF7F1D1D.toInt() else 0xFFEF4444.toInt()
        val beak = 0xFFF59E0B.toInt()
        val dropY = if (dead) 2 else 0
        val peckDrop = if (!dead && c.peckTimer > 0f) 2 else 0
        val bob = if (dead) 0 else (abs(sin(c.walkPhase)) * 0.9f).roundToInt()
        val cy = oy + dropY - bob

        // Legs
        val step = if (dead) 0 else (sin(c.walkPhase) * 1.6f).roundToInt()
        putPx(buf, rw, rh, ox - 1 + step, cy + 2, beak)
        putPx(buf, rw, rh, ox - 1 + step, cy + 3, beak)
        putPx(buf, rw, rh, ox + 1 - step, cy + 2, beak)
        putPx(buf, rw, rh, ox + 1 - step, cy + 3, beak)

        // Plump body
        fillRect(buf, rw, rh, ox - 3, cy - 2, 6, 4, body)
        // Tail feathers
        putPx(buf, rw, rh, ox - f * 4, cy - 2, wingCol)
        putPx(buf, rw, rh, ox - f * 4, cy - 3, body)

        // Flapping wing
        val flap = if (dead) 0 else (sin(c.wingPhase) * 2f).roundToInt()
        fillRect(buf, rw, rh, ox - 2, cy - 1 - flap.coerceAtLeast(0), 3, 2, wingCol)

        // Head
        val hx = ox + f * 2
        val hy = cy - 4 + peckDrop
        fillRect(buf, rw, rh, hx - 1, hy - 1, 3, 3, body)
        // Red comb & wattle
        putPx(buf, rw, rh, hx, hy - 2, comb)
        putPx(buf, rw, rh, hx + f, hy - 2, comb)
        // Orange beak
        putPx(buf, rw, rh, hx + f * 2, hy, beak)
        // Eye
        if (!dead && c.eyeBlinkTimer > 0.12f) {
            putPx(buf, rw, rh, hx + f, hy - 1, 0xFF0F172A.toInt())
        }

        if (burning && (tick % 2) == 0) {
            putPx(buf, rw, rh, ox, cy - 5, 0xFFFACC15.toInt())
        }
        if (acidized && (tick % 2) == 0) {
            putPx(buf, rw, rh, ox + f, cy - 3, 0xFFBEF264.toInt())
        }
    }
}
