package com.example.ui.components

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
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.PresetScenario
import com.example.data.SimulationPageEntity
import com.example.simulation.BlockConfigRegistry
import com.example.simulation.MaterialType
import kotlin.math.roundToInt

@Composable
fun ClearPageWarningDialog(
    pageName: String,
    particleCount: Int,
    onConfirmClear: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = "Clear Simulation Page?",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Text(
                text = "This will permanently wipe all $particleCount active fluid, fuel, flame, and wall cells from \"$pageName\". This action cannot be undone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmClear,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_clear_page_button")
            ) {
                Text("Clear Page")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_clear_page_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun DeletePageWarningDialog(
    page: SimulationPageEntity,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = "Delete \"${page.name}\"?",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Text(
                text = "Deleting this page removes its saved 2D fluid layout and thermodynamic settings permanently.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_delete_page_button")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_page_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreatePageDialog(
    onCreate: (name: String, notes: String, scenario: PresetScenario, ambientTempC: Float, gravityScale: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedScenario by remember { mutableStateOf(PresetScenario.BLANK) }
    var name by remember { mutableStateOf("New Chamber") }
    var notes by remember { mutableStateOf("") }
    var ambientTemp by remember { mutableFloatStateOf(22f) }
    var gravity by remember { mutableFloatStateOf(1.0f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Create Simulation Page", style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Page Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_page_name_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Lab Notes (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Starter Template",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                PresetScenario.entries.forEach { scenario ->
                    val active = selectedScenario == scenario
                    Surface(
                        color = if (active) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(10.dp)
                            )
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selectedScenario = scenario
                                if (name == "New Chamber" || PresetScenario.entries.any { it.title == name }) {
                                    name = scenario.title
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(scenario.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                scenario.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    text = "Ambient Temp: ${ambientTemp.roundToInt()}°C",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = ambientTemp,
                    onValueChange = { ambientTemp = it },
                    valueRange = -150f..200f
                )
                Text(
                    text = "Gravity",
                    style = MaterialTheme.typography.labelMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1.0f to "Earth 1G", 0.35f to "Lunar", 0.0f to "Zero-G", -1.0f to "Inverted").forEach { (g, label) ->
                        FilterChip(
                            selected = gravity == g,
                            onClick = { gravity = g },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, notes, selectedScenario, ambientTemp, gravity) },
                modifier = Modifier.testTag("confirm_create_page_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditPageDialog(
    page: SimulationPageEntity,
    onSave: (newName: String, newNotes: String, ambientTempC: Float, gravityScale: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(page.id) { mutableStateOf(page.name) }
    var notes by remember(page.id) { mutableStateOf(page.notes) }
    var ambientTemp by remember(page.id) { mutableFloatStateOf(page.ambientTempC) }
    var gravity by remember(page.id) { mutableFloatStateOf(page.gravityScale) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Rename & Edit Page", style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Page Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_page_name_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Lab Notes") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_page_notes_input")
                )
                Text(
                    text = "Chamber Ambient Temp: ${ambientTemp.roundToInt()}°C",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = ambientTemp,
                    onValueChange = { ambientTemp = it },
                    valueRange = -150f..200f
                )
                Text(
                    text = "Chamber Gravity",
                    style = MaterialTheme.typography.labelMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1.0f to "Earth 1G", 0.35f to "Lunar", 0.0f to "Zero-G", -1.0f to "Inverted").forEach { (g, label) ->
                        FilterChip(
                            selected = gravity == g,
                            onClick = { gravity = g },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, notes, ambientTemp, gravity) },
                modifier = Modifier.testTag("confirm_edit_page_button")
            ) {
                Text("Save Changes")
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
fun SaveAsDialog(
    currentName: String,
    currentNotes: String,
    onConfirmSaveAs: (name: String, notes: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(currentName) { mutableStateOf("$currentName Copy") }
    var notes by remember(currentNotes) { mutableStateOf(currentNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Save As New Blueprint", style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Creates a new saved blueprint from your current chamber without changing the original.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("New Blueprint Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_as_name_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_as_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmSaveAs(name.trim().ifBlank { "$currentName Copy" }, notes) },
                modifier = Modifier.testTag("confirm_save_as_button")
            ) {
                Text("Save As")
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
fun MaterialSpecsDialog(
    material: MaterialType,
    onSelectToPen: () -> Unit,
    onCustomizeConcrete: (() -> Unit)? = null,
    onConfigureExploder: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(material.composeBaseColor)
                        .border(1.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = material.effectiveDisplayName(),
                        style = MaterialTheme.typography.titleMedium,
                        color = material.composeReadableNameColor
                    )
                    Text(
                        text = "${material.effectiveFormula()} • ${material.category.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = material.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                SpecRow("Phase State", material.phase.name)
                SpecRow("Density", "${material.effectiveDensity()} g/cm³")
                SpecRow("Viscosity Index", "${material.effectiveViscosity()} / 10")
                SpecRow("Miscibility", material.effectiveMiscibility().name)
                SpecRow("Specific Heat", "${material.specificHeat} J/(g·K)")
                SpecRow("Conductivity", "${(material.thermalConductivity * 100).roundToInt()}%")
                SpecRow("Spawn Temp", "${material.defaultTempC.roundToInt()} °C")
                material.effectiveFlameabilityCode()?.let { code ->
                    val xx = material.effectiveFlameabilityBurnXX()
                    val yy = material.effectiveFlameabilityHeatYY()
                    SpecRow("Flameability", "$code (Burn $xx / Heat $yy)")
                }
                if (material == MaterialType.EXPLODER) {
                    SpecRow("Explosiveness", "${BlockConfigRegistry.exploderPower} / 10 (${BlockConfigRegistry.exploderRadiusCells()} cells)")
                    SpecRow("Lighting Sensitivity", "${BlockConfigRegistry.exploderSensitivity} / 10 (${BlockConfigRegistry.sensitivityLabel()})")
                }
                material.effectiveFlashPointC()?.let { SpecRow("Flash Point", "${it.roundToInt()} °C") }
                material.effectiveAutoIgnitionC()?.let { SpecRow("Auto-Ignition", "${it.roundToInt()} °C") }
                material.effectiveBoilingPointC()?.let { SpecRow("Boiling Point", "${it.roundToInt()} °C") }
                material.freezingPointC?.let { SpecRow("Freezing / Solidify", "${it.roundToInt()} °C") }
                if (material.effectiveFlashPointC() != null || material.isRocketPropellant) {
                    SpecRow("Peak Flame Temp", "${material.effectiveCombustionTempC().roundToInt()} °C")
                }
                if (material == MaterialType.CONCRETE && onCustomizeConcrete != null) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onCustomizeConcrete,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("specs_customize_concrete_button")
                    ) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Customize Concrete Color")
                    }
                } else if (material == MaterialType.EXPLODER && onConfigureExploder != null) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onConfigureExploder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("specs_configure_exploder_button")
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit Explosiveness & Sensitivity")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onSelectToPen) {
                Text("Use in Pen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
