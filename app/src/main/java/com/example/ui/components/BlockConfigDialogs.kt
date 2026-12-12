package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.simulation.BlockConfigRegistry
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConcreteColorDialog(
    onSaveColor: (baseColor: Int) -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val initialBase = remember { BlockConfigRegistry.concreteBaseColor }
    var red by remember { mutableFloatStateOf(((initialBase shr 16) and 0xFF).toFloat()) }
    var green by remember { mutableFloatStateOf(((initialBase shr 8) and 0xFF).toFloat()) }
    var blue by remember { mutableFloatStateOf((initialBase and 0xFF).toFloat()) }

    val selectedArgb = remember(red, green, blue) {
        (0xFF shl 24) or
            (red.roundToInt().coerceIn(0, 255) shl 16) or
            (green.roundToInt().coerceIn(0, 255) shl 8) or
            blue.roundToInt().coerceIn(0, 255)
    }
    val derivedAccentArgb = remember(selectedArgb) {
        BlockConfigRegistry.deriveAccentColor(selectedArgb)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text("Solid Concrete Color", style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Color customization applies exclusively to Solid Concrete blocks (defaults to architectural gray).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(derivedAccentArgb), Color(selectedArgb))
                                    )
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Concrete Block Preview", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = String.format(
                                    java.util.Locale.US,
                                    "#%06X",
                                    selectedArgb and 0xFFFFFF
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TextButton(
                            onClick = {
                                val def = BlockConfigRegistry.DEFAULT_CONCRETE_BASE
                                red = ((def shr 16) and 0xFF).toFloat()
                                green = ((def shr 8) and 0xFF).toFloat()
                                blue = (def and 0xFF).toFloat()
                                onResetDefault()
                            },
                            modifier = Modifier.testTag("reset_concrete_gray_button")
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Default Gray")
                        }
                    }
                }

                Text("Concrete Swatches", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BlockConfigRegistry.concreteSwatches.forEach { swatch ->
                        val active = (swatch.baseColor and 0xFFFFFF) == (selectedArgb and 0xFFFFFF)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(swatch.baseColor))
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.3f),
                                    shape = CircleShape
                                )
                                .clickable {
                                    red = ((swatch.baseColor shr 16) and 0xFF).toFloat()
                                    green = ((swatch.baseColor shr 8) and 0xFF).toFloat()
                                    blue = (swatch.baseColor and 0xFF).toFloat()
                                }
                                .testTag("concrete_swatch_${swatch.label.lowercase().replace(' ', '_')}")
                        ) {
                            if (active) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = swatch.label,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Text("Fine RGB Shade", style = MaterialTheme.typography.labelMedium)
                RgbChannelSlider("Red", red, Color(0xFFEF4444)) { red = it }
                RgbChannelSlider("Green", green, Color(0xFF22C55E)) { green = it }
                RgbChannelSlider("Blue", blue, Color(0xFF3B82F6)) { blue = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveColor(selectedArgb) },
                modifier = Modifier.testTag("confirm_concrete_color_button")
            ) {
                Text("Apply Color")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun RgbChannelSlider(
    label: String,
    value: Float,
    tint: Color,
    onValueChange: (Float) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "$label ${value.roundToInt()}",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(64.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 20f..240f,
            colors = SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun ExploderConfigDialog(
    onSaveConfig: (power: Int, sensitivity: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var power by remember { mutableIntStateOf(BlockConfigRegistry.exploderPower) }
    var sensitivity by remember { mutableIntStateOf(BlockConfigRegistry.exploderSensitivity) }

    val radiusCells = BlockConfigRegistry.exploderRadiusCells(power)
    val peakTempC = BlockConfigRegistry.exploderPeakTempC(power).roundToInt()
    val triggerTempC = BlockConfigRegistry.exploderTriggerTempC(sensitivity).roundToInt()
    val burnRate = BlockConfigRegistry.exploderBurnRate(power)
    val flashPt = BlockConfigRegistry.exploderFlashPointC(sensitivity)
    val previewXX = kotlin.math.round(kotlin.math.sqrt(burnRate / 8.0f) * 98f + 1f).toInt().coerceIn(1, 99)
    val previewYY = kotlin.math.round((flashPt + 260f) / 1060f * 95f + 1f).toInt().coerceIn(1, 99)
    val flameabilityPreview = "${previewXX.toString().padStart(2, '0')}/${previewYY.toString().padStart(2, '0')}"

    val breachSummary = when {
        power >= 8 -> "Breaches Concrete, Brick, Basalt, Steel & Obsidian"
        power >= 5 -> "Fractures Concrete, Brick, Basalt, Wood & Glass"
        power >= 2 -> "Shatters Wood Plank, Glass & Ice"
        else -> "Pushes fluids & powders without breaking masonry"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = Color(0xFFEF4444)
            )
        },
        title = {
            Text("Exploder Block Settings", style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Surface(
                    color = Color(0xFF3B1212),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0x66EF4444)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = BlockConfigRegistry.powerLabel(power),
                                style = MaterialTheme.typography.titleSmall,
                                color = Color(0xFFFCA5A5)
                            )
                            Surface(
                                color = Color(0xFF3B1907),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, Color(0x66F97316))
                            ) {
                                Text(
                                    text = "Flameability $flameabilityPreview",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFDBA74),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "Blast Radius: $radiusCells cells • Peak ${peakTempC}°C • $breachSummary",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFECACA)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Explosiveness", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "$power / 10",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = power.toFloat(),
                        onValueChange = { power = it.roundToInt().coerceIn(1, 10) },
                        valueRange = 1f..10f,
                        steps = 8,
                        modifier = Modifier.testTag("exploder_power_slider")
                    )
                    Text(
                        text = "Controls shockwave radius, velocity force, and wall-breaching power.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Lighting-Up Sensitivity", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "$sensitivity / 10 (${BlockConfigRegistry.sensitivityLabel(sensitivity)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = sensitivity.toFloat(),
                        onValueChange = { sensitivity = it.roundToInt().coerceIn(1, 10) },
                        valueRange = 1f..10f,
                        steps = 8,
                        modifier = Modifier.testTag("exploder_sensitivity_slider")
                    )
                    Text(
                        text = "Detonates at ${triggerTempC}°C or nearby flame/spark. Higher sensitivity lights up instantly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveConfig(power, sensitivity) },
                modifier = Modifier.testTag("confirm_exploder_config_button")
            ) {
                Text("Apply Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
