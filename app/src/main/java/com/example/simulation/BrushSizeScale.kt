package com.example.simulation

import java.util.Locale
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Discrete 50-level brush size scale spanning 250 mL (Level 1/50) up to 50.0 L (Level 50/50).
 */
object BrushSizeScale {
    const val MIN_LEVEL = 1
    const val MAX_LEVEL = 50
    const val DEFAULT_LEVEL = 12
    const val MIN_ML = 250
    const val MAX_ML = 50_000
    private const val PX_PER_LITER = 4.5

    private val levelVolumesMl: IntArray = IntArray(MAX_LEVEL + 1) { lvl ->
        when {
            lvl <= MIN_LEVEL -> MIN_ML
            lvl >= MAX_LEVEL -> MAX_ML
            else -> {
                val t = (lvl - MIN_LEVEL).toDouble() / (MAX_LEVEL - MIN_LEVEL).toDouble()
                val raw = MIN_ML + (MAX_ML - MIN_ML) * t.pow(1.55)
                val step = when {
                    raw < 1_000.0 -> 50.0
                    raw < 10_000.0 -> 100.0
                    else -> 250.0
                }
                ((raw / step).roundToInt() * step.toInt()).coerceIn(MIN_ML, MAX_ML)
            }
        }
    }

    fun clampLevel(level: Int): Int = level.coerceIn(MIN_LEVEL, MAX_LEVEL)

    fun volumeMlForLevel(level: Int): Int = levelVolumesMl[clampLevel(level)]

    fun formatBrushVolume(ml: Int): String {
        return when {
            ml < 1_000 -> "$ml mL"
            ml < 10_000 -> String.format(Locale.US, "%.2fL", ml / 1000f)
            else -> String.format(Locale.US, "%.1fL", ml / 1000f)
        }
    }

    fun labelForLevel(level: Int): String {
        val clamped = clampLevel(level)
        val vol = formatBrushVolume(volumeMlForLevel(clamped))
        return "$clamped/$MAX_LEVEL • $vol"
    }

    /**
     * Converts the target volume of a discrete brush level into a grid cell radius
     * matching the simulation's 4.5 px = 1,000 mL calibration.
     */
    fun radiusCellsForLevel(level: Int): Float {
        val ml = volumeMlForLevel(level)
        if (ml <= MIN_ML) return 0f
        val targetPx = (ml / 1000.0) * PX_PER_LITER
        return sqrt(targetPx / PI).toFloat()
    }
}
