package com.example.simulation

data class CanvasScaleSpec(
    val scale: Int,
    val width: Int,
    val height: Int,
    val label: String,
    val speedHint: String
) {
    val cellCount: Int get() = width * height
}

/**
 * Resolution scales 1/5 (Small) .. 5/5 (Full 162x264).
 * Every tier is an integer multiple of 27x44 so the 27:44 portrait aspect ratio is preserved cleanly.
 * Default is 3/5 (81x132, 4x fewer cells than 5/5) for smooth real-time performance.
 */
object CanvasSizeScale {
    const val MIN_SCALE = 1
    const val MAX_SCALE = 5
    const val DEFAULT_SCALE = 3

    val presets: List<CanvasScaleSpec> = listOf(
        CanvasScaleSpec(
            scale = 1,
            width = 27,
            height = 44,
            label = "Small",
            speedHint = "Zoomed • 36x fewer cells"
        ),
        CanvasScaleSpec(
            scale = 2,
            width = 54,
            height = 88,
            label = "Compact",
            speedHint = "Fast • 9x fewer cells"
        ),
        CanvasScaleSpec(
            scale = 3,
            width = 81,
            height = 132,
            label = "Balanced",
            speedHint = "Default • 4x fewer cells"
        ),
        CanvasScaleSpec(
            scale = 4,
            width = 108,
            height = 176,
            label = "High",
            speedHint = "Crisp Detail • 2.2x fewer"
        ),
        CanvasScaleSpec(
            scale = 5,
            width = 162,
            height = 264,
            label = "Full",
            speedHint = "Max Canvas (Classic 162×264)"
        )
    )

    fun clampScale(scale: Int): Int = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    fun specFor(scale: Int): CanvasScaleSpec {
        val s = clampScale(scale)
        return presets[s - 1]
    }

    fun inferDimsForCellCount(cellCount: Int): Pair<Int, Int> {
        if (cellCount <= 0) return FluidEngine.GRID_WIDTH to FluidEngine.GRID_HEIGHT
        presets.firstOrNull { it.cellCount == cellCount }?.let {
            return it.width to it.height
        }
        return FluidEngine.GRID_WIDTH to FluidEngine.GRID_HEIGHT
    }
}
