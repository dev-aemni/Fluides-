package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.MaterialType
import com.example.simulation.MiscibilityGroup
import com.example.simulation.PowderRecipe
import com.example.simulation.PowderRecipeRegistry
import kotlin.math.roundToInt

data class AutoPourItem(
    val material: MaterialType,
    val amountMl: Int
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutoPourMixSheet(
    onStartAutoPour: (items: List<AutoPourItem>, preBlended: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val items = remember {
        mutableStateListOf(
            AutoPourItem(MaterialType.KEROSENE, 15000),
            AutoPourItem(MaterialType.PETROL, 15000)
        )
    }
    var preBlended by remember { mutableStateOf(true) }
    var showAddPicker by remember { mutableStateOf(false) }

    val totalMl = items.sumOf { it.amountMl }
    val estimatedCells = items.sumOf { ((it.amountMl / 1000f) * 4.5f).roundToInt().coerceAtLeast(1) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Science,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-Pour & Mix Dispenser",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Set exact mL per fluid — drops from the top vacuum and mixes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = preBlended,
                    onClick = { preBlended = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("autopour_mode_blended")
                ) {
                    Text("Pre-Blended Mix", maxLines = 1)
                }
                SegmentedButton(
                    selected = !preBlended,
                    onClick = { preBlended = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("autopour_mode_sequential")
                ) {
                    Text("Sequential Drop", maxLines = 1)
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
            ) {
                itemsIndexed(items, key = { idx, item -> "${idx}_${item.material.id}" }) { index, item ->
                    OutlinedCard(
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(item.material.composeBaseColor)
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.material.effectiveDisplayName(),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = item.material.composeReadableNameColor
                                    )
                                    Text(
                                        text = "ρ ${item.material.effectiveDensity()} g/cm³ • ${item.material.effectiveFormula()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = formatFluidVolume(item.amountMl),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                if (items.size > 1) {
                                    IconButton(
                                        onClick = { items.removeAt(index) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove ${item.material.effectiveDisplayName()}",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            Slider(
                                value = item.amountMl.toFloat(),
                                onValueChange = { v ->
                                    val snapped = ((v / 250f).roundToInt() * 250).coerceIn(250, 60000)
                                    items[index] = item.copy(amountMl = snapped)
                                },
                                valueRange = 250f..60000f
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(
                                    500 to "500 mL",
                                    1000 to "1.00L",
                                    5000 to "5.00L",
                                    15000 to "15.00L",
                                    30000 to "30.00L"
                                ).forEach { (presetMl, label) ->
                                    FilterChip(
                                        selected = item.amountMl == presetMl,
                                        onClick = { items[index] = item.copy(amountMl = presetMl) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showAddPicker) {
                Text(
                    text = "Tap a fluid to add to mixture:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val addable = MaterialType.pourableFluids.filter { mat ->
                        items.none { it.material == mat }
                    }
                    items(addable, key = { it.name }) { mat ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                items.add(AutoPourItem(mat, 10000))
                                showAddPicker = false
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(mat.composeBaseColor)
                                )
                            },
                            label = {
                                Text(
                                    text = mat.effectiveDisplayName().substringBefore(" ("),
                                    color = mat.composeReadableNameColor
                                )
                            }
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = { showAddPicker = !showAddPicker },
                    modifier = Modifier.testTag("autopour_add_fluid_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (showAddPicker) "Hide List" else "Add Fluid / Oil")
                }

                Text(
                    text = "Total: ${formatFluidVolume(totalMl)} (~$estimatedCells px)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onStartAutoPour(items.toList(), preBlended) },
                    enabled = items.isNotEmpty(),
                    modifier = Modifier
                        .weight(2f)
                        .testTag("start_autopour_button")
                ) {
                    Icon(Icons.Rounded.WaterDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Drop & Mix")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomFuelDesignerSheet(
    onSaveCustomFuel: (CustomFuelSpec) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedSlotId by remember { mutableIntStateOf(43) }
    val initialSpec = remember(selectedSlotId) {
        CustomFuelRegistry.getSpec(selectedSlotId.toByte()) ?: CustomFuelRegistry.getAllSpecs().first()
    }

    var name by remember(selectedSlotId) { mutableStateOf(initialSpec.name) }
    var formula by remember(selectedSlotId) { mutableStateOf(initialSpec.formula) }
    var baseColor by remember(selectedSlotId) { mutableIntStateOf(initialSpec.baseColor) }
    var accentColor by remember(selectedSlotId) { mutableIntStateOf(initialSpec.accentColor) }
    var density by remember(selectedSlotId) { mutableFloatStateOf(initialSpec.density) }
    var viscosity by remember(selectedSlotId) { mutableIntStateOf(initialSpec.viscosity) }
    var flashPointC by remember(selectedSlotId) { mutableFloatStateOf(initialSpec.flashPointC) }
    var burnRate by remember(selectedSlotId) { mutableFloatStateOf(initialSpec.burnRatePerTick) }
    var combustionTempC by remember(selectedSlotId) { mutableFloatStateOf(initialSpec.combustionTempC) }
    var flameStyle by remember(selectedSlotId) { mutableIntStateOf(initialSpec.flameColorStyle.toInt()) }
    var miscibility by remember(selectedSlotId) { mutableStateOf(initialSpec.miscibility) }
    var producesSmoke by remember(selectedSlotId) { mutableStateOf(initialSpec.producesSmoke) }
    var isOxidizer by remember(selectedSlotId) { mutableStateOf(initialSpec.isOxidizer) }

    val colorSwatches = remember {
        listOf(
            0xFFEC4899.toInt() to 0xFFF9A8D4.toInt(), // Magenta
            0xFF10B981.toInt() to 0xFF6EE7B7.toInt(), // Emerald
            0xFF6366F1.toInt() to 0xFFA5B4FC.toInt(), // Indigo
            0xFFF43F5E.toInt() to 0xFFFDA4AF.toInt(), // Crimson Rose
            0xFFF59E0B.toInt() to 0xFFFCD34D.toInt(), // Gold Amber
            0xFF06B6D4.toInt() to 0xFF67E8F9.toInt(), // Cyan
            0xFF8B5CF6.toInt() to 0xFFC4B5FD.toInt(), // Violet
            0xFF84CC16.toInt() to 0xFFBEF264.toInt()  // Lime
        )
    }

    val flameOptions = remember {
        listOf(
            0 to "Amber",
            1 to "Blue",
            2 to "Magenta",
            3 to "Cyan-White",
            4 to "Crimson",
            5 to "Blue-Gold",
            6 to "Yellow-White"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Custom Fuel Designer",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Create custom oils & propellants for slots A–D.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val labels = listOf(43 to "Slot A", 44 to "Slot B", 45 to "Slot C", 46 to "Slot D")
                labels.forEachIndexed { idx, (slotId, label) ->
                    SegmentedButton(
                        selected = selectedSlotId == slotId,
                        onClick = { selectedSlotId = slotId },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = labels.size)
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(22) },
                    label = { Text("Fuel Name") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(2f)
                        .testTag("custom_fuel_name_input")
                )
                OutlinedTextField(
                    value = formula,
                    onValueChange = { formula = it.take(12) },
                    label = { Text("Formula") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text("Fluid Color", style = MaterialTheme.typography.labelMedium)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                colorSwatches.forEach { (base, accent) ->
                    val active = baseColor == base
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(base))
                            .border(
                                width = if (active) 2.5.dp else 1.dp,
                                color = if (active) Color.White else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape
                            )
                            .clickable {
                                baseColor = base
                                accentColor = accent
                            }
                    ) {
                        if (active) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Text("Flame Exhaust Color", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                flameOptions.forEach { (styleId, label) ->
                    FilterChip(
                        selected = flameStyle == styleId,
                        onClick = { flameStyle = styleId },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            HorizontalDivider()

            Text(
                text = "Density: ${String.format(java.util.Locale.US, "%.2f", density)} g/cm³ (${if (density < 1.0f) "Floats on water" else "Sinks in water"})",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = density,
                onValueChange = { density = (it * 20f).roundToInt() / 20f },
                valueRange = 0.40f..2.50f
            )

            Text("Viscosity: $viscosity / 9 (${if (viscosity <= 2) "Watery" else if (viscosity <= 5) "Oily" else "Syrupy"})", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = viscosity.toFloat(),
                onValueChange = { viscosity = it.roundToInt().coerceIn(1, 9) },
                valueRange = 1f..9f,
                steps = 7
            )

            Text("Flash Point: ${flashPointC.roundToInt()} °C", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = flashPointC,
                onValueChange = { flashPointC = ((it / 5f).roundToInt() * 5f) },
                valueRange = -40f..220f
            )

            Text(
                text = "Burn Speed: ${String.format(java.util.Locale.US, "%.2f", burnRate)} • Flame Peak: ${combustionTempC.roundToInt()} °C",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = burnRate,
                onValueChange = { burnRate = (it * 50f).roundToInt() / 50f },
                valueRange = 0.04f..0.80f
            )
            Slider(
                value = combustionTempC,
                onValueChange = { combustionTempC = ((it / 50f).roundToInt() * 50f) },
                valueRange = 800f..2800f
            )

            Text("Mixing Behavior", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    MiscibilityGroup.HYDROCARBON to "Mixes w/ Oils",
                    MiscibilityGroup.AQUEOUS to "Mixes w/ Water",
                    MiscibilityGroup.AMPHIPHILIC to "Universal Mixer",
                    MiscibilityGroup.NONE to "Immiscible"
                ).forEach { (grp, label) ->
                    FilterChip(
                        selected = miscibility == grp,
                        onClick = { miscibility = grp },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Produces Dark Smoke", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = producesSmoke, onCheckedChange = { producesSmoke = it })
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Self-Oxidizer (Burns Submerged)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = isOxidizer, onCheckedChange = { isOxidizer = it })
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val finalName = name.trim().ifBlank { "Custom Blend" }
                        val finalFormula = formula.trim().ifBlank { "Custom" }
                        val autoIgn = (flashPointC + 175f).coerceAtLeast(160f)
                        val boilPt = (flashPointC + 105f).coerceAtLeast(65f)
                        onSaveCustomFuel(
                            CustomFuelSpec(
                                slotId = selectedSlotId.toByte(),
                                name = finalName,
                                formula = finalFormula,
                                baseColor = baseColor,
                                accentColor = accentColor,
                                density = density,
                                viscosity = viscosity,
                                flashPointC = flashPointC,
                                autoIgnitionC = autoIgn,
                                boilingPointC = boilPt,
                                combustionTempC = combustionTempC,
                                burnRatePerTick = burnRate,
                                flameColorStyle = flameStyle.toByte(),
                                miscibility = miscibility,
                                producesSmoke = producesSmoke,
                                isOxidizer = isOxidizer,
                                isCustomized = true
                            )
                        )
                    },
                    modifier = Modifier
                        .weight(2f)
                        .testTag("save_custom_fuel_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save & Equip")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutoPowderMixSheet(
    onStartAutoPowderMix: (recipe: PowderRecipe, totalGrains: Int, autoCraftOnMix: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val recipes = remember { PowderRecipeRegistry.recipes }
    var selectedRecipe by remember { mutableStateOf(recipes.first()) }
    var totalGrains by remember { mutableIntStateOf(240) }
    var autoCraftOnMix by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Grain,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto Powder Mix",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Select a target powder recipe — automatically dispenses & blends base powders in exact game ratios.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Target Recipe Picker
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(recipes, key = { it.id }) { recipe ->
                    val isSelected = recipe.id == selectedRecipe.id
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedRecipe = recipe },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(recipe.targetMaterial.composeBaseColor)
                                    .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                            )
                        },
                        label = { Text(recipe.name, maxLines = 1) },
                        modifier = Modifier.testTag("powder_recipe_${recipe.id}")
                    )
                }
            }

            // Active Recipe Detail & Visual Ratio Bar
            OutlinedCard(
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(selectedRecipe.targetMaterial.composeBaseColor)
                                .border(1.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selectedRecipe.name} (${selectedRecipe.formula})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = selectedRecipe.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AssistChip(
                        onClick = {},
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(selectedRecipe.reactionTag, style = MaterialTheme.typography.labelSmall) }
                    )

                    // Multi-color segmented ratio bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                    ) {
                        selectedRecipe.ingredients.forEach { ing ->
                            Box(
                                modifier = Modifier
                                    .weight(ing.ratioPercent.toFloat())
                                    .height(10.dp)
                                    .background(ing.material.composeBaseColor)
                            )
                        }
                    }

                    HorizontalDivider()

                    Text(
                        text = "Exact Game Ratio Breakdown ($totalGrains grains)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    selectedRecipe.ingredients.forEach { ing ->
                        val exactGrains = ((totalGrains * ing.ratioPercent) / 100f).roundToInt()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(ing.material.composeBaseColor)
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                                Text(
                                    text = ing.material.effectiveDisplayName(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ing.material.composeReadableNameColor
                                )
                                Text(
                                    text = "(${ing.partsLabel})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${ing.ratioPercent}% • ~$exactGrains px",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Blend Mode
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = autoCraftOnMix,
                    onClick = { autoCraftOnMix = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("powder_mix_mode_craft")
                ) {
                    Text("Blend & Craft", maxLines = 1)
                }
                SegmentedButton(
                    selected = !autoCraftOnMix,
                    onClick = { autoCraftOnMix = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("powder_mix_mode_raw")
                ) {
                    Text("Raw Ratio Grains", maxLines = 1)
                }
            }

            // Batch Size Presets + Slider
            Text(
                text = "Batch Size: $totalGrains grains",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = totalGrains.toFloat(),
                onValueChange = { totalGrains = ((it / 20f).roundToInt() * 20).coerceIn(80, 600) },
                valueRange = 80f..600f
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    120 to "Small (120)",
                    240 to "Medium (240)",
                    420 to "Large (420)",
                    600 to "Mega (600)"
                ).forEach { (count, label) ->
                    FilterChip(
                        selected = totalGrains == count,
                        onClick = { totalGrains = count },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onStartAutoPowderMix(selectedRecipe, totalGrains, autoCraftOnMix) },
                    modifier = Modifier
                        .weight(2f)
                        .testTag("start_autopowdermix_button")
                ) {
                    Icon(Icons.Rounded.Grain, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dispense & Mix")
                }
            }
        }
    }
}

