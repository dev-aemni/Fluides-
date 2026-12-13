package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Crisp faucet / tap valve vector icon for the yellow Tap tool.
 */
val TapFaucetIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "TapFaucet",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Valve top bar & stem
        path(
            fill = SolidColor(Color.Black),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 0.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // Top horizontal valve handle
            moveTo(6.5f, 4f)
            lineTo(14.5f, 4f)
            lineTo(14.5f, 6f)
            lineTo(11.5f, 6f)
            lineTo(11.5f, 9f)
            lineTo(14.5f, 9f)
            curveTo(17.5f, 9f, 19.5f, 11f, 19.5f, 14f)
            lineTo(19.5f, 15.5f)
            lineTo(16f, 15.5f)
            lineTo(16f, 14f)
            curveTo(16f, 12.8f, 15.2f, 12.2f, 14f, 12.2f)
            lineTo(3.5f, 12.2f)
            lineTo(3.5f, 9f)
            lineTo(9.5f, 9f)
            lineTo(9.5f, 6f)
            lineTo(6.5f, 6f)
            close()
        }
        // Droplet under the faucet spout
        path(fill = SolidColor(Color.Black)) {
            moveTo(17.75f, 17f)
            curveTo(17.75f, 17f, 20f, 19.3f, 20f, 20.6f)
            curveTo(20f, 21.85f, 19f, 22.8f, 17.75f, 22.8f)
            curveTo(16.5f, 22.8f, 15.5f, 21.85f, 15.5f, 20.6f)
            curveTo(15.5f, 19.3f, 17.75f, 17f, 17.75f, 17f)
            close()
        }
    }.build()
}
