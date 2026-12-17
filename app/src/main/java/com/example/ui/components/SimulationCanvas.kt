package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.simulation.FluidEngine
import com.example.simulation.MaterialCatalog
import com.example.simulation.MaterialType
import com.example.simulation.ProbeSample
import com.example.ui.ToolMode
import java.util.Locale
import kotlin.math.roundToInt

fun formatFluidVolume(ml: Int): String {
    return if (ml >= 1000) {
        String.format(Locale.US, "%.2fL", ml / 1000f)
    } else {
        "$ml mL"
    }
}

@Composable
fun SimulationCanvas(
    bitmap: Bitmap,
    frameTick: Long,
    toolMode: ToolMode,
    brushRadius: Int,
    selectedMaterial: MaterialType,
    thermalVision: Boolean,
    probeSample: ProbeSample?,
    activePourMl: Int,
    activePourMaterial: MaterialType?,
    onStroke: (fromX: Int, fromY: Int, toX: Int, toY: Int, isNewStroke: Boolean) -> Unit,
    onDismissProbe: () -> Unit,
    modifier: Modifier = Modifier,
    brushRadiusCells: Float = brushRadius.toFloat(),
    autoPourStatusText: String? = null,
    onStopAutoPour: () -> Unit = {},
    selectedMaterialId: Byte = selectedMaterial.id,
    activePourMaterialId: Byte? = activePourMaterial?.id,
    frameTickProvider: () -> Long = { frameTick },
    imageBitmapProvider: (() -> ImageBitmap)? = null,
    onStrokeEnd: () -> Unit = {},
    gridWidth: Int = FluidEngine.GRID_WIDTH,
    gridHeight: Int = FluidEngine.GRID_HEIGHT
) {
    val currentOnStroke by rememberUpdatedState(onStroke)
    val currentOnStrokeEnd by rememberUpdatedState(onStrokeEnd)
    val fallbackImageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var pointerCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var cachedVignetteSize by remember { mutableStateOf(Size.Zero) }
    var cachedVignetteBrush by remember { mutableStateOf<Brush?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("simulation_canvas")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(gridWidth, gridHeight) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        fun toGrid(pos: Offset): Pair<Int, Int> {
                            val gx = ((pos.x / size.width) * gridWidth)
                                .roundToInt()
                                .coerceIn(0, gridWidth - 1)
                            val gy = ((pos.y / size.height) * gridHeight)
                                .roundToInt()
                                .coerceIn(0, gridHeight - 1)
                            return gx to gy
                        }

                        var prev = toGrid(down.position)
                        pointerCell = prev
                        currentOnStroke(prev.first, prev.second, prev.first, prev.second, true)

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                change.consume()
                                val next = toGrid(change.position)
                                if (next != prev) {
                                    pointerCell = next
                                    currentOnStroke(prev.first, prev.second, next.first, next.second, false)
                                    prev = next
                                }
                            }
                        } finally {
                            pointerCell = null
                            currentOnStrokeEnd()
                        }
                    }
                }
        ) {
            @Suppress("UNUSED_EXPRESSION")
            frameTickProvider()

            val activeImage = imageBitmapProvider?.invoke() ?: fallbackImageBitmap
            drawImage(
                image = activeImage,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = if (gridWidth <= 54) FilterQuality.None else FilterQuality.Low
            )

            if (!thermalVision) {
                if (cachedVignetteBrush == null || cachedVignetteSize != size) {
                    cachedVignetteSize = size
                    cachedVignetteBrush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.18f)
                        ),
                        center = center,
                        radius = size.maxDimension * 0.72f
                    )
                }
                cachedVignetteBrush?.let { drawRect(brush = it) }
            }

            pointerCell?.let { (gx, gy) ->
                val cellW = size.width / gridWidth
                val cellH = size.height / gridHeight
                val center = Offset((gx + 0.5f) * cellW, (gy + 0.5f) * cellH)
                val ringColor = when (toolMode) {
                    ToolMode.PEN -> MaterialCatalog.composeAccentColor(selectedMaterialId)
                    ToolMode.ERASER -> Color(0xFFF87171)
                    ToolMode.PROBE -> Color(0xFF22D3EE)
                    ToolMode.TAP -> Color(0xFFFACC15)
                }
                if (toolMode == ToolMode.PROBE) {
                    drawCircle(
                        color = ringColor,
                        radius = cellW * 4f,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                } else {
                    drawCircle(
                        color = ringColor.copy(alpha = 0.85f),
                        radius = (brushRadiusCells + 0.5f) * cellW,
                        center = center,
                        style = Stroke(width = 1.8.dp.toPx())
                    )
                }
            }

            if (toolMode == ToolMode.PROBE && probeSample != null) {
                val cellW = size.width / gridWidth
                val cellH = size.height / gridHeight
                val center = Offset(
                    (probeSample.gridX + 0.5f) * cellW,
                    (probeSample.gridY + 0.5f) * cellH
                )
                drawCircle(
                    color = Color(0xFF22D3EE),
                    radius = cellW * 3.5f,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            if (thermalVision) {
                AssistChip(
                    onClick = {},
                    label = { Text("IR Thermal", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Thermostat,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            AnimatedVisibility(
                visible = toolMode == ToolMode.TAP,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = Color(0xFF2D2203).copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testTag("active_tap_badge")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = TapFaucetIcon,
                            contentDescription = null,
                            tint = Color(0xFFFACC15),
                            modifier = Modifier.size(15.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(MaterialCatalog.composeBaseColor(selectedMaterialId))
                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        )
                        Text(
                            text = "Tap: ${MaterialCatalog.displayName(selectedMaterialId).substringBefore(" (")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFFEF08A)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = activePourMl > 0 && (activePourMaterialId != null || activePourMaterial != null),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val pouredMatId = activePourMaterialId ?: activePourMaterial?.id ?: selectedMaterialId
                val formattedVolume = remember(activePourMl) {
                    formatFluidVolume(activePourMl)
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    tonalElevation = 4.dp,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testTag("added_fluid_volume_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialCatalog.composeBaseColor(pouredMatId))
                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        )
                        Icon(
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "+$formattedVolume • ${MaterialCatalog.displayName(pouredMatId).substringBefore(" (")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = autoPourStatusText != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testTag("autopour_status_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Science,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = autoPourStatusText ?: "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        IconButton(
                            onClick = onStopAutoPour,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Stop auto-pour",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        probeSample?.let { sample ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .testTag("probe_readout_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)
                ) {
                    val tapId = sample.tapDispenseMaterialId
                    val moltenId = sample.moltenParentMaterialId
                    val soakedId = sample.absorbedLiquidId
                    val swatchId = tapId ?: moltenId ?: soakedId ?: sample.materialId
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(MaterialCatalog.composeBaseColor(swatchId))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    )
                    Column {
                        val burningText = if (sample.isBurning) " • BURNING" else ""
                        val flameText = MaterialCatalog.flameabilityCode(sample.materialId)?.let { " • $it" } ?: ""
                        val titleText = when {
                            sample.materialId == MaterialType.TAP.id && tapId != null ->
                                "Tap → ${MaterialCatalog.displayName(tapId)}"
                            moltenId != null ->
                                "Molten ${MaterialCatalog.displayName(moltenId)} (${MaterialCatalog.formula(moltenId)}(l))"
                            soakedId != null ->
                                "${MaterialCatalog.displayName(sample.materialId)} (${MaterialCatalog.displayName(soakedId)})"
                            else ->
                                "${MaterialCatalog.displayName(sample.materialId)} (${MaterialCatalog.formula(sample.materialId)})"
                        }
                        val densityVal = if (moltenId != null) {
                            ((MaterialCatalog.density(moltenId) * 0.94f) * 100f).toInt() / 100f
                        } else {
                            MaterialCatalog.density(sample.materialId)
                        }
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialCatalog.readableNameColor(swatchId)
                        )
                        val tempInt = if (sample.temperatureC.isFinite()) sample.temperatureC.roundToInt() else 22
                        Text(
                            text = "${tempInt}°C • $densityVal g/cm³$flameText$burningText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onDismissProbe,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close probe readout",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
