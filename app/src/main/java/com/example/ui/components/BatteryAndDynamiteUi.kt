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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.simulation.BlockConfigRegistry
import com.example.simulation.DynamicEntityRegistry
import com.example.simulation.DynamiteSpec
import com.example.simulation.MaterialCatalog
import com.example.simulation.MaterialType
import java.util.Locale
import kotlin.math.roundToInt

private data class BatteryPreset(val label: String, val voltage: Float, val amps: Float)

private val batteryPresets = listOf(
    BatteryPreset("AA 1.5V", 1.5f, 1.5f),
    BatteryPreset("9V Cell", 9f, 2f),
    BatteryPreset("12V Car", 12f, 8f),
    BatteryPreset("48V Pack", 48f, 20f),
    BatteryPreset("120V Arc", 120f, 35f),
    BatteryPreset("240V Max", 240f, 80f)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryConfigDialog(
    initialVoltage: Float,
    initialAmps: Float,
    initialPolarityNormal: Boolean,
    onApply: (voltage: Float, amps: Float, polarityNormal: Boolean) -> Unit,
    onPlaceBatteryPack: () -> Unit,
    onDismiss: () -> Unit
) {
    var voltage by remember { mutableFloatStateOf(initialVoltage) }
    var amps by remember { mutableFloatStateOf(initialAmps) }
    var polarityNormal by remember { mutableStateOf(initialPolarityNormal) }
    val watts = voltage * amps

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF141A24),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryChargingFull,
                            contentDescription = null,
                            tint = Color(0xFF34D399)
                        )
                        Text(
                            text = "Battery & Polarity",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                    }
                }

                // Clean static native battery preview card with explicit + / - poles
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0C1118),
                    border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TerminalBadge(isPositive = polarityNormal, label = if (polarityNormal) "Left +" else "Left −")
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = String.format(Locale.US, "%.1f V  •  %.1f A", voltage, amps),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = String.format(Locale.US, "%.0f W output", watts),
                                    fontSize = 12.sp,
                                    color = if (watts >= 600f) Color(0xFFFB923C) else Color(0xFF34D399)
                                )
                            }
                            TerminalBadge(isPositive = !polarityNormal, label = if (polarityNormal) "Right −" else "Right +")
                        }

                        OutlinedButton(
                            onClick = { polarityNormal = !polarityNormal },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("flip_polarity_button")
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (polarityNormal) "Polarity: + / − (Tap to Flip)" else "Polarity: − / + (Tap to Flip)",
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                // Quick Presets
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    batteryPresets.forEach { preset ->
                        FilterChip(
                            selected = kotlin.math.abs(voltage - preset.voltage) < 0.2f &&
                                kotlin.math.abs(amps - preset.amps) < 0.2f,
                            onClick = {
                                voltage = preset.voltage
                                amps = preset.amps
                            },
                            label = { Text(preset.label, fontSize = 12.sp) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }

                // Voltage Slider
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Voltage", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFFE2E8F0))
                        Text(String.format(Locale.US, "%.1f V", voltage), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
                    }
                    Slider(
                        value = voltage,
                        onValueChange = { voltage = it },
                        valueRange = BlockConfigRegistry.MIN_BATTERY_VOLTAGE..BlockConfigRegistry.MAX_BATTERY_VOLTAGE,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8)),
                        modifier = Modifier.testTag("battery_voltage_slider")
                    )
                }

                // Amperage Slider
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Current (Amps)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFFE2E8F0))
                        Text(String.format(Locale.US, "%.1f A", amps), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFACC15))
                    }
                    Slider(
                        value = amps,
                        onValueChange = { amps = it },
                        valueRange = BlockConfigRegistry.MIN_BATTERY_AMPS..BlockConfigRegistry.MAX_BATTERY_AMPS,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFFFACC15), activeTrackColor = Color(0xFFFACC15)),
                        modifier = Modifier.testTag("battery_amps_slider")
                    )
                }

                Text(
                    text = "Short wire loops melt wires in Kelvin glow. Long wire loops overheat the battery until it blasts.",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8),
                    lineHeight = 16.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onApply(voltage, amps, polarityNormal)
                            onPlaceBatteryPack()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("place_battery_pack_button")
                    ) {
                        Text("Stamp Pack", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            onApply(voltage, amps, polarityNormal)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("apply_battery_config_button")
                    ) {
                        Text("Save", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun TerminalBadge(isPositive: Boolean, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isPositive) Color(0xFFDC2626) else Color(0xFF2563EB))
                .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
        ) {
            Text(
                text = if (isPositive) "+" else "−",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        Text(text = label, fontSize = 11.sp, color = Color(0xFFCBD5E1))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomDynamiteSheet(
    specs: List<DynamiteSpec>,
    activeSpecId: String,
    onSelectSpec: (String) -> Unit,
    onSaveAndHoldSpec: (DynamiteSpec) -> Unit,
    onDeleteSpec: (String) -> Unit,
    onSpawnActiveInHand: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("My Custom Bomb") }
    var casingColor by remember { mutableIntStateOf(DynamicEntityRegistry.casingSwatches.first().second) }
    var fuseSeconds by remember { mutableFloatStateOf(2.4f) }
    var power by remember { mutableIntStateOf(7) }
    val selectedPayloads = remember { mutableStateListOf(MaterialType.FLASH_POWDER.id, MaterialType.IRON_FILINGS.id) }
    var searchQuery by remember { mutableStateOf("") }

    val availableItems = remember(searchQuery) {
        val base = MaterialType.paletteMaterials.filter { mat ->
            mat.id != MaterialType.EMPTY.id &&
                mat.id != MaterialType.INDESTRUCTIBLE.id &&
                mat.id != MaterialType.DYNAMITE.id &&
                mat.id != MaterialType.T_REX.id &&
                mat.id != MaterialType.CHICKEN.id &&
                mat.id != MaterialType.BATTERY.id &&
                mat.id != MaterialType.BATTERY_POS.id &&
                mat.id != MaterialType.BATTERY_NEG.id
        }
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) base else base.filter {
            it.displayName.lowercase(Locale.US).contains(q) || it.formula.lowercase(Locale.US).contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF121822)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dynamite & Custom Bombs",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    TextButton(onClick = onSpawnActiveInHand, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Hold Active", fontSize = 13.sp, color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Saved presets & custom dynamites
            item {
                Text("Saved Bombs", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFCBD5E1))
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    specs.forEach { s ->
                        val isSelected = s.id == activeSpecId
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) Color(s.casingColor).copy(alpha = 0.25f) else Color(0xFF1B2330),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) Color(s.casingColor) else Color.White.copy(alpha = 0.12f)
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onSelectSpec(s.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(s.casingColor))
                                )
                                Text(s.name, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Medium)
                                if (s.isCustom) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete ${s.name}",
                                        tint = Color(0xFFFCA5A5),
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { onDeleteSpec(s.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Builder form
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF19212E),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Build Custom Bomb", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)

                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(24) },
                            label = { Text("Bomb Name", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("custom_dynamite_name_input")
                        )

                        Text("Casing Color", fontSize = 12.sp, color = Color(0xFFCBD5E1))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DynamicEntityRegistry.casingSwatches.forEach { (label, argb) ->
                                val selected = casingColor == argb
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else Color.Black, CircleShape)
                                        .clickable { casingColor = argb }
                                ) {
                                    if (selected) {
                                        Icon(Icons.Rounded.Check, contentDescription = label, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Fuse Time", fontSize = 12.sp, color = Color(0xFFCBD5E1))
                            Text(String.format(Locale.US, "%.1f sec", fuseSeconds), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFACC15))
                        }
                        Slider(value = fuseSeconds, onValueChange = { fuseSeconds = it }, valueRange = 0.6f..8.0f)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Blast Power", fontSize = 12.sp, color = Color(0xFFCBD5E1))
                            Text("$power / 10", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFB7185))
                        }
                        Slider(value = power.toFloat(), onValueChange = { power = it.roundToInt() }, valueRange = 2f..10f, steps = 7)

                        Text(
                            text = "Payload Items (${selectedPayloads.size}/6)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFCBD5E1)
                        )
                        if (selectedPayloads.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                selectedPayloads.forEach { pid ->
                                    val label = MaterialCatalog.displayName(pid)
                                    FilterChip(
                                        selected = true,
                                        onClick = { selectedPayloads.remove(pid) },
                                        label = { Text(label, fontSize = 11.sp) },
                                        trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(14.dp)) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val spec = DynamiteSpec(
                                    id = "custom_${System.currentTimeMillis()}",
                                    name = name.ifBlank { "Custom Bomb" },
                                    casingColor = casingColor,
                                    fuseSeconds = fuseSeconds,
                                    power = power,
                                    payloadIds = selectedPayloads.toList(),
                                    isCustom = true
                                )
                                onSaveAndHoldSpec(spec)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_custom_dynamite_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save & Hold Custom Bomb", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            }

            item {
                CompactSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Search powders & items to pack...",
                    testTagName = "custom_dynamite_search_input"
                )
            }

            items(availableItems.take(60), key = { it.id.toInt() }) { mat ->
                val isAdded = selectedPayloads.contains(mat.id)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isAdded) MaterialCatalog.composeBaseColor(mat.id).copy(alpha = 0.2f) else Color(0xFF171E2A),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable {
                            if (isAdded) selectedPayloads.remove(mat.id)
                            else if (selectedPayloads.size < 6) selectedPayloads.add(mat.id)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialCatalog.composeBaseColor(mat.id))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mat.displayName, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
                            Text(mat.category.label, fontSize = 11.sp, color = Color(0xFF94A3B8))
                        }
                        Text(
                            text = if (isAdded) "Added" else "Add",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isAdded) Color(0xFF4ADE80) else Color(0xFF38BDF8)
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
