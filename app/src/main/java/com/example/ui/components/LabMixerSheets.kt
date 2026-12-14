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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.FlameabilityMath
import com.example.simulation.MaterialCatalog
import com.example.simulation.MaterialType
import com.example.simulation.MiscibilityGroup
import com.example.simulation.PowderRecipe
import com.example.simulation.PowderRecipeRegistry
import java.util.Locale
import kotlin.math.roundToInt

data class AutoPourItem(
    val materialId: Byte,
    val amountMl: Int,
    val material: MaterialType = MaterialCatalog.enumOrNull(materialId) ?: MaterialType.CUSTOM_FUEL_1
) {
    constructor(material: MaterialType, amountMl: Int) : this(material.id, amountMl, material)
}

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
                itemsIndexed(items, key = { idx, item -> "${idx}_${item.materialId}" }) { index, item ->
                    val name = MaterialCatalog.displayName(item.materialId)
                    val formula = MaterialCatalog.formula(item.materialId)
                    val density = MaterialCatalog.density(item.materialId)
                    val baseCol = MaterialCatalog.composeBaseColor(item.materialId)
                    val nameCol = MaterialCatalog.readableNameColor(item.materialId)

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
                                        .background(baseCol)
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = nameCol
                                    )
                                    Text(
                                        text = "ρ $density g/cm³ • $formula",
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
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove $name",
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
                    text = "Tap a fluid or custom blend to add:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val addable = MaterialCatalog.allPourableFluidIds().filter { id ->
                        items.none { it.materialId == id }
                    }
                    items(addable, key = { it.toInt() }) { id ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                items.add(AutoPourItem(id, 10000))
                                showAddPicker = false
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(MaterialCatalog.composeBaseColor(id))
                                )
                            },
                            label = {
                                Text(
                                    text = MaterialCatalog.displayName(id).substringBefore(" ("),
                                    color = MaterialCatalog.readableNameColor(id)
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
    initialSlotId: Byte? = null,
    specs: List<CustomFuelSpec> = CustomFuelRegistry.getAllSpecs(),
    onSaveCustomFuel: (spec: CustomFuelSpec, saveAsNew: Boolean) -> Unit,
    onDeleteCustomFuel: (slotId: Byte) -> Unit = {},
    onResetLegacySlots: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val availableSpecs = specs.ifEmpty { CustomFuelRegistry.getAllSpecs() }
    val nextFreeSlot = remember(availableSpecs) { CustomFuelRegistry.allocateNextSlotId() }

    var activeSlotId by remember(initialSlotId) {
        mutableIntStateOf((initialSlotId ?: availableSpecs.first().slotId).toInt())
    }
    var creatingNew by remember { mutableStateOf(false) }

    val loadedSpec = remember(activeSlotId, availableSpecs) {
        availableSpecs.firstOrNull { it.slotId.toInt() == activeSlotId } ?: availableSpecs.first()
    }

    var name by remember(activeSlotId, creatingNew) { mutableStateOf(loadedSpec.name) }
    var formula by remember(activeSlotId, creatingNew) { mutableStateOf(loadedSpec.formula) }
    var baseColor by remember(activeSlotId, creatingNew) { mutableIntStateOf(loadedSpec.baseColor) }
    var accentColor by remember(activeSlotId, creatingNew) { mutableIntStateOf(loadedSpec.accentColor) }
    var density by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.density) }
    var viscosity by remember(activeSlotId, creatingNew) { mutableIntStateOf(loadedSpec.viscosity) }
    var isFlammable by remember(activeSlotId, creatingNew) { mutableStateOf(loadedSpec.isFlammable) }
    var flameXX by remember(activeSlotId, creatingNew) {
        mutableIntStateOf(FlameabilityMath.burnXX(loadedSpec.burnRatePerTick, loadedSpec.isFlammable) ?: 20)
    }
    var flameYY by remember(activeSlotId, creatingNew) {
        mutableIntStateOf(FlameabilityMath.heatYY(loadedSpec.flashPointC, loadedSpec.burnRatePerTick, loadedSpec.isFlammable) ?: 28)
    }
    var flashPointC by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.flashPointC) }
    var burnRate by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.burnRatePerTick) }
    var autoIgnitionC by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.autoIgnitionC) }
    var boilingPointC by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.boilingPointC) }
    var freezingPointC by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.freezingPointC ?: -40f) }
    var combustionTempC by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.combustionTempC) }
    var defaultTempC by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.defaultTempC) }
    var specificHeat by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.specificHeat) }
    var thermalConductivity by remember(activeSlotId, creatingNew) { mutableFloatStateOf(loadedSpec.thermalConductivity) }
    var flameStyle by remember(activeSlotId, creatingNew) { mutableIntStateOf(loadedSpec.flameColorStyle.toInt()) }
    var miscibility by remember(activeSlotId, creatingNew) { mutableStateOf(loadedSpec.miscibility) }
    var producesSmoke by remember(activeSlotId, creatingNew) { mutableStateOf(loadedSpec.producesSmoke) }
    var isOxidizer by remember(activeSlotId, creatingNew) { mutableStateOf(loadedSpec.isOxidizer) }
    var isRocketPropellant by remember(activeSlotId, creatingNew) { mutableStateOf(loadedSpec.isRocketPropellant) }
    var baseMaterialName by remember(activeSlotId, creatingNew) { mutableStateOf(loadedSpec.baseMaterialName) }

    fun applyTemplate(template: CustomFuelSpec) {
        name = template.name
        formula = template.formula
        baseColor = template.baseColor
        accentColor = template.accentColor
        density = template.density
        viscosity = template.viscosity.coerceIn(1, 10)
        isFlammable = template.isFlammable
        burnRate = template.burnRatePerTick
        flashPointC = template.flashPointC
        flameXX = FlameabilityMath.burnXX(template.burnRatePerTick, template.isFlammable) ?: 20
        flameYY = FlameabilityMath.heatYY(template.flashPointC, template.burnRatePerTick, template.isFlammable) ?: 28
        autoIgnitionC = template.autoIgnitionC
        boilingPointC = template.boilingPointC
        freezingPointC = template.freezingPointC ?: -40f
        combustionTempC = template.combustionTempC
        defaultTempC = template.defaultTempC
        specificHeat = template.specificHeat
        thermalConductivity = template.thermalConductivity
        flameStyle = template.flameColorStyle.toInt()
        miscibility = template.miscibility
        producesSmoke = template.producesSmoke
        isOxidizer = template.isOxidizer
        isRocketPropellant = template.isRocketPropellant
        baseMaterialName = template.baseMaterialName
    }

    fun updateBurnXX(newXX: Int) {
        val clamped = newXX.coerceIn(1, 99)
        flameXX = clamped
        burnRate = FlameabilityMath.burnRateForXX(clamped)
    }

    fun updateHeatYY(newYY: Int) {
        val clamped = newYY.coerceIn(1, 99)
        flameYY = clamped
        flashPointC = FlameabilityMath.flashPointForYY(clamped)
        if (autoIgnitionC < flashPointC + 40f) {
            autoIgnitionC = (flashPointC + 120f).coerceIn(-150f, 1100f)
        }
    }

    fun buildSpecForTarget(targetSlotId: Byte): CustomFuelSpec {
        val finalName = name.trim().ifBlank { "Custom Fluid" }
        val finalFormula = formula.trim().ifBlank { "Custom" }
        val finalBurn = if (isFlammable) FlameabilityMath.burnRateForXX(flameXX) else 0f
        val finalFlash = FlameabilityMath.flashPointForYY(flameYY)
        return CustomFuelSpec(
            slotId = targetSlotId,
            name = finalName,
            formula = finalFormula,
            baseColor = baseColor,
            accentColor = accentColor,
            density = density.coerceIn(0.12f, 14.0f),
            viscosity = viscosity.coerceIn(1, 10),
            flashPointC = finalFlash,
            autoIgnitionC = autoIgnitionC.coerceAtLeast(finalFlash + 25f),
            boilingPointC = boilingPointC.coerceIn(-220f, 1400f),
            combustionTempC = combustionTempC.coerceIn(500f, 3200f),
            burnRatePerTick = finalBurn,
            flameColorStyle = flameStyle.toByte(),
            miscibility = miscibility,
            producesSmoke = producesSmoke,
            isOxidizer = isOxidizer,
            isCustomized = true,
            isFlammable = isFlammable,
            defaultTempC = defaultTempC.coerceIn(-269f, 1200f),
            specificHeat = specificHeat.coerceIn(0.1f, 6.0f),
            thermalConductivity = thermalConductivity.coerceIn(0.02f, 0.98f),
            freezingPointC = freezingPointC.coerceIn(-270f, 500f),
            isRocketPropellant = isRocketPropellant,
            baseMaterialName = baseMaterialName
        )
    }

    val colorSwatches = remember {
        listOf(
            0xFFEC4899.toInt() to 0xFFF9A8D4.toInt(),
            0xFF10B981.toInt() to 0xFF6EE7B7.toInt(),
            0xFF6366F1.toInt() to 0xFFA5B4FC.toInt(),
            0xFFF43F5E.toInt() to 0xFFFDA4AF.toInt(),
            0xFFF59E0B.toInt() to 0xFFFCD34D.toInt(),
            0xFF06B6D4.toInt() to 0xFF67E8F9.toInt(),
            0xFF8B5CF6.toInt() to 0xFFC4B5FD.toInt(),
            0xFF84CC16.toInt() to 0xFFBEF264.toInt(),
            0xFF38BDF8.toInt() to 0xFFBAE6FD.toInt(),
            0xFF78350F.toInt() to 0xFFB45309.toInt(),
            0xFF1C1917.toInt() to 0xFF57534E.toInt(),
            0xFFE2E8F0.toInt() to 0xFFFFFFFF.toInt()
        )
    }

    val baseOilTemplates = remember {
        listOf(
            MaterialType.KEROSENE,
            MaterialType.PETROL,
            MaterialType.CRUDE_OIL,
            MaterialType.DIESEL,
            MaterialType.BUNKER_OIL,
            MaterialType.NAPALM,
            MaterialType.JET_FUEL,
            MaterialType.METHANOL,
            MaterialType.ETHANOL,
            MaterialType.AVGAS,
            MaterialType.LIQUID_PROPANE,
            MaterialType.HYDRAZINE,
            MaterialType.NITROMETHANE,
            MaterialType.WATER,
            MaterialType.GLYCERIN,
            MaterialType.MERCURY,
            MaterialType.LIQUID_NITROGEN,
            MaterialType.LOX,
            MaterialType.PEROXIDE,
            MaterialType.LAVA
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
            6 to "Yellow-White",
            7 to "White Flash",
            8 to "Emerald"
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
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Custom Fluid Designer",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Unlimited custom fluids (${availableSpecs.size}/27 live) • pick a base oil & tune Flameability XX/YY.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!creatingNew && activeSlotId >= CustomFuelRegistry.FIRST_DYNAMIC_SLOT_ID) {
                    IconButton(
                        onClick = {
                            val delId = activeSlotId.toByte()
                            onDeleteCustomFuel(delId)
                            activeSlotId = 43
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("delete_custom_fuel_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete custom fluid",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                } else if (!creatingNew && activeSlotId in 43..46) {
                    IconButton(
                        onClick = {
                            onResetLegacySlots()
                            creatingNew = false
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset Blends A-D",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Dynamic Unlimited Custom Fluids Picker + "+ New Fluid"
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (nextFreeSlot != null) {
                    item(key = "new_custom_fluid_chip") {
                        FilterChip(
                            selected = creatingNew,
                            onClick = {
                                creatingNew = true
                                val nextNum = availableSpecs.size + 1
                                val cloneTemplate = CustomFuelRegistry.specFromBaseMaterial(
                                    baseMatId = MaterialType.KEROSENE.id,
                                    targetSlotId = nextFreeSlot,
                                    customName = "Custom Fluid #$nextNum"
                                )
                                applyTemplate(cloneTemplate)
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("New Fluid", maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("new_custom_fluid_button")
                        )
                    }
                }
                items(availableSpecs, key = { it.slotId.toInt() }) { spec ->
                    val isSelected = !creatingNew && activeSlotId == spec.slotId.toInt()
                    val code = FlameabilityMath.formatCode(spec.burnRatePerTick, spec.flashPointC, spec.isFlammable)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            creatingNew = false
                            activeSlotId = spec.slotId.toInt()
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(Color(spec.baseColor))
                                    .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                            )
                        },
                        label = {
                            Text(
                                text = if (code != null) "${spec.name} $code" else spec.name,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("custom_fuel_slot_${spec.slotId.toInt()}")
                    )
                }
            }

            // Base Oil / Fluid Picker
            Text(
                text = "Base Oil / Fluid Template (tap to copy properties)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(baseOilTemplates, key = { it.id.toInt() }) { baseMat ->
                    val baseShort = baseMat.displayName.substringBefore(" (")
                    val activeBase = baseMaterialName == baseMat.displayName
                    FilterChip(
                        selected = activeBase,
                        onClick = {
                            val targetSlot = if (creatingNew) (nextFreeSlot ?: activeSlotId.toByte()) else activeSlotId.toByte()
                            val suffixName = if (creatingNew) "$baseShort Custom" else name
                            val template = CustomFuelRegistry.specFromBaseMaterial(baseMat.id, targetSlot, suffixName)
                            applyTemplate(template)
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(baseMat.composeBaseColor)
                            )
                        },
                        label = {
                            Text(
                                text = baseShort,
                                color = baseMat.composeReadableNameColor,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.testTag("base_oil_${baseMat.name.lowercase()}")
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("Fluid Name") },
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

            // Exact Flameability XX/YY Card
            OutlinedCard(
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    val liveCode = if (isFlammable) {
                        "${flameXX.toString().padStart(2, '0')}/${flameYY.toString().padStart(2, '0')}"
                    } else {
                        "Non-flammable"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Flameability XX/YY", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (isFlammable) {
                                    "Exact burn speed (XX) & ignition heat (YY)"
                                } else {
                                    "Fluid resists open fire cleanly"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = Color(0xFF3B1907),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.testTag("custom_fuel_flameability_badge")
                        ) {
                            Text(
                                text = liveCode,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFFFDBA74),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = isFlammable,
                            onCheckedChange = { enabled ->
                                isFlammable = enabled
                                if (enabled && burnRate <= 0f) {
                                    updateBurnXX(flameXX.coerceIn(1, 99))
                                    updateHeatYY(flameYY.coerceIn(1, 99))
                                }
                            },
                            modifier = Modifier.testTag("custom_fuel_flammable_switch")
                        )
                    }

                    if (isFlammable) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "XX Burn Speed: ${flameXX.toString().padStart(2, '0')} (${String.format(Locale.US, "%.2f", burnRate)}/t)",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalIconButton(
                                onClick = { updateBurnXX(flameXX - 1) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease Burn Speed XX")
                            }
                            FilledTonalIconButton(
                                onClick = { updateBurnXX(flameXX + 1) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase Burn Speed XX")
                            }
                        }
                        Slider(
                            value = flameXX.toFloat(),
                            onValueChange = { updateBurnXX(it.roundToInt()) },
                            valueRange = 1f..99f,
                            modifier = Modifier.testTag("custom_fuel_xx_slider")
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "YY Ignition Heat: ${flameYY.toString().padStart(2, '0')} (Flash ${flashPointC.roundToInt()} °C)",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalIconButton(
                                onClick = { updateHeatYY(flameYY - 1) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease Ignition Heat YY")
                            }
                            FilledTonalIconButton(
                                onClick = { updateHeatYY(flameYY + 1) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase Ignition Heat YY")
                            }
                        }
                        Slider(
                            value = flameYY.toFloat(),
                            onValueChange = { updateHeatYY(it.roundToInt()) },
                            valueRange = 1f..99f,
                            modifier = Modifier.testTag("custom_fuel_yy_slider")
                        )
                    }
                }
            }

            Text("Liquid Color", style = MaterialTheme.typography.labelMedium)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(colorSwatches) { (base, accent) ->
                    val active = baseColor == base
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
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
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (isFlammable) {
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
            }

            HorizontalDivider()

            Text(
                text = "Density: ${String.format(Locale.US, "%.2f", density)} g/cm³ (${if (density < 1.0f) "Floats on water" else "Sinks in water"})",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = density.coerceIn(0.12f, 14.0f),
                onValueChange = { density = (it * 20f).roundToInt() / 20f },
                valueRange = 0.12f..14.00f
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    0.49f to "Gas-Light 0.49",
                    0.81f to "Oil 0.81",
                    1.00f to "Water 1.00",
                    1.26f to "Heavy 1.26",
                    2.80f to "Magma 2.80",
                    13.53f to "Mercury 13.5"
                ).forEach { (d, lbl) ->
                    FilterChip(
                        selected = kotlin.math.abs(density - d) < 0.04f,
                        onClick = { density = d },
                        label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Text(
                text = "Viscosity: $viscosity / 10 (${if (viscosity <= 2) "Watery" else if (viscosity <= 5) "Oily" else "Thick Syrupy Gel"})",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = viscosity.toFloat(),
                onValueChange = { viscosity = it.roundToInt().coerceIn(1, 10) },
                valueRange = 1f..10f,
                steps = 8
            )

            Text(
                text = "Boiling Point: ${boilingPointC.roundToInt()} °C • Freezing Point: ${freezingPointC.roundToInt()} °C",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = boilingPointC.coerceIn(-180f, 900f),
                onValueChange = { boilingPointC = ((it / 5f).roundToInt() * 5f) },
                valueRange = -180f..900f
            )
            Slider(
                value = freezingPointC.coerceIn(-220f, 250f),
                onValueChange = { freezingPointC = ((it / 5f).roundToInt() * 5f) },
                valueRange = -220f..250f
            )

            if (isFlammable) {
                Text(
                    text = "Auto-Ignition: ${autoIgnitionC.roundToInt()} °C • Peak Flame: ${combustionTempC.roundToInt()} °C",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = autoIgnitionC.coerceIn(-50f, 950f),
                    onValueChange = { autoIgnitionC = ((it / 5f).roundToInt() * 5f) },
                    valueRange = -50f..950f
                )
                Slider(
                    value = combustionTempC.coerceIn(500f, 3000f),
                    onValueChange = { combustionTempC = ((it / 50f).roundToInt() * 50f) },
                    valueRange = 500f..3000f
                )
            }

            Text(
                text = "Spawn Temp: ${defaultTempC.roundToInt()} °C • Heat Capacity: ${String.format(Locale.US, "%.2f", specificHeat)} • Conductivity: ${(thermalConductivity * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = defaultTempC.coerceIn(-260f, 400f),
                onValueChange = { defaultTempC = ((it / 5f).roundToInt() * 5f) },
                valueRange = -260f..400f
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Slider(
                    value = specificHeat.coerceIn(0.2f, 5.0f),
                    onValueChange = { specificHeat = (it * 10f).roundToInt() / 10f },
                    valueRange = 0.2f..5.0f,
                    modifier = Modifier.weight(1f)
                )
                Slider(
                    value = thermalConductivity.coerceIn(0.02f, 0.98f),
                    onValueChange = { thermalConductivity = (it * 50f).roundToInt() / 50f },
                    valueRange = 0.02f..0.98f,
                    modifier = Modifier.weight(1f)
                )
            }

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
                Text("Produces Light Soot Smoke", style = MaterialTheme.typography.bodyMedium)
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Rocket Propellant Jet Plume", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = isRocketPropellant, onCheckedChange = { isRocketPropellant = it })
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.9f)
                ) {
                    Text("Cancel")
                }
                if (!creatingNew && nextFreeSlot != null) {
                    OutlinedButton(
                        onClick = {
                            onSaveCustomFuel(buildSpecForTarget(nextFreeSlot), true)
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("save_new_custom_fuel_button")
                    ) {
                        Text("Save New", maxLines = 1)
                    }
                }
                Button(
                    onClick = {
                        val targetSlot = if (creatingNew) (nextFreeSlot ?: activeSlotId.toByte()) else activeSlotId.toByte()
                        onSaveCustomFuel(buildSpecForTarget(targetSlot), creatingNew)
                    },
                    modifier = Modifier
                        .weight(1.6f)
                        .testTag("save_custom_fuel_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (creatingNew) "Create & Equip" else "Save & Equip", maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutoPowderMixSheet(
    recipes: List<PowderRecipe> = PowderRecipeRegistry.allRecipes(),
    onStartAutoPowderMix: (mixName: String, entries: List<Pair<MaterialType, Int>>, autoCraftOnMix: Boolean) -> Unit,
    onSaveCustomPowderRecipe: (id: String?, name: String, entries: List<Pair<MaterialType, Int>>) -> PowderRecipe = { id, name, entries ->
        PowderRecipeRegistry.buildCustomRecipe(id ?: "custom_${System.currentTimeMillis()}", name, entries)
    },
    onDeleteCustomPowderRecipe: (id: String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val allRecipes = recipes.ifEmpty { PowderRecipeRegistry.recipes }
    var selectedRecipe by remember { mutableStateOf(allRecipes.first()) }
    var isCustomMode by remember { mutableStateOf(false) }
    var customMixName by remember { mutableStateOf("My Powder Mix") }
    var autoCraftOnMix by remember { mutableStateOf(true) }
    var showAddPowderPicker by remember { mutableStateOf(false) }

    val ingredientsState = remember {
        mutableStateListOf<Pair<MaterialType, Int>>().apply {
            val first = allRecipes.first()
            first.ingredients.forEachIndexed { idx, ing ->
                val count = first.customIngredientGrains?.getOrNull(idx)
                    ?: ((first.defaultGrains * ing.ratioPercent) / 100f).roundToInt().coerceAtLeast(5)
                add(ing.material to count)
            }
        }
    }

    fun loadRecipeIntoEditor(recipe: PowderRecipe) {
        selectedRecipe = recipe
        isCustomMode = recipe.isCustom
        customMixName = recipe.name
        ingredientsState.clear()
        recipe.ingredients.forEachIndexed { idx, ing ->
            val count = recipe.customIngredientGrains?.getOrNull(idx)
                ?: ((recipe.defaultGrains * ing.ratioPercent) / 100f).roundToInt().coerceAtLeast(5)
            ingredientsState.add(ing.material to count)
        }
    }

    val totalGrains = ingredientsState.sumOf { it.second }.coerceAtLeast(1)
    val normalizedPcts = PowderRecipeRegistry.computeNormalizedPercentages(ingredientsState.map { it.second })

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
                        text = "Pick a recipe or craft your own custom powder blend with exact grain counts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Target Recipe Picker + "+ Custom Mix"
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "powder_recipe_custom_new") {
                    FilterChip(
                        selected = isCustomMode && !selectedRecipe.isCustom,
                        onClick = {
                            isCustomMode = true
                            selectedRecipe = PowderRecipeRegistry.recipes.first()
                            customMixName = "Custom Mix #${allRecipes.count { it.isCustom } + 1}"
                            ingredientsState.clear()
                            ingredientsState.add(MaterialType.OXIDISER_SALT to 80)
                            ingredientsState.add(MaterialType.ALUMINUM_DUST to 60)
                            ingredientsState.add(MaterialType.CHARCOAL_DUST to 40)
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Custom Mix", maxLines = 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("powder_recipe_custom_new")
                    )
                }
                items(allRecipes, key = { it.id }) { recipe ->
                    val isSelected = (!isCustomMode || selectedRecipe.isCustom) && recipe.id == selectedRecipe.id
                    FilterChip(
                        selected = isSelected,
                        onClick = { loadRecipeIntoEditor(recipe) },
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
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("powder_recipe_${recipe.id}")
                    )
                }
            }

            if (isCustomMode) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = customMixName,
                        onValueChange = { customMixName = it.take(26) },
                        label = { Text("Custom Powder Mix Name") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_powder_mix_name_input")
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val saved = onSaveCustomPowderRecipe(
                                if (selectedRecipe.isCustom) selectedRecipe.id else null,
                                customMixName,
                                ingredientsState.toList()
                            )
                            loadRecipeIntoEditor(saved)
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("save_custom_powder_mix_button")
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save custom powder mix")
                    }
                    if (selectedRecipe.isCustom) {
                        IconButton(
                            onClick = {
                                val delId = selectedRecipe.id
                                onDeleteCustomPowderRecipe(delId)
                                loadRecipeIntoEditor(PowderRecipeRegistry.recipes.first())
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete custom powder mix",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Active Recipe Detail & Live Quantity Controls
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isCustomMode) customMixName.ifBlank { "Custom Powder Mix" } else "${selectedRecipe.name} (${selectedRecipe.formula})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (isCustomMode) {
                                    "Adjust exact grains per powder below — tap Save to reuse later."
                                } else {
                                    selectedRecipe.subtitle
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AssistChip(
                            onClick = {},
                            leadingIcon = {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("$totalGrains gr", style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    // Multi-color segmented ratio bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                    ) {
                        ingredientsState.forEachIndexed { idx, (mat, _) ->
                            val pct = normalizedPcts.getOrElse(idx) { 1 }.coerceAtLeast(1)
                            Box(
                                modifier = Modifier
                                    .weight(pct.toFloat())
                                    .height(10.dp)
                                    .background(mat.composeBaseColor)
                            )
                        }
                    }

                    HorizontalDivider()

                    ingredientsState.forEachIndexed { idx, (mat, grains) ->
                        val pct = normalizedPcts.getOrElse(idx) { 0 }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(mat.composeBaseColor)
                                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                    )
                                    Text(
                                        text = mat.effectiveDisplayName(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = mat.composeReadableNameColor
                                    )
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            isCustomMode = true
                                            ingredientsState[idx] = mat to (grains - 10).coerceAtLeast(5)
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Less ${mat.displayName}", modifier = Modifier.size(18.dp))
                                    }
                                    Text(
                                        text = "${grains} gr",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(
                                        onClick = {
                                            isCustomMode = true
                                            ingredientsState[idx] = mat to (grains + 10).coerceAtMost(600)
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "More ${mat.displayName}", modifier = Modifier.size(18.dp))
                                    }
                                    if (ingredientsState.size > 1) {
                                        IconButton(
                                            onClick = {
                                                isCustomMode = true
                                                ingredientsState.removeAt(idx)
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove ${mat.displayName}", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                            Slider(
                                value = grains.toFloat(),
                                onValueChange = { v ->
                                    isCustomMode = true
                                    val snapped = ((v / 5f).roundToInt() * 5).coerceIn(5, 600)
                                    ingredientsState[idx] = mat to snapped
                                },
                                valueRange = 5f..600f
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = { showAddPowderPicker = !showAddPowderPicker },
                            modifier = Modifier.testTag("powder_add_ingredient_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showAddPowderPicker) "Hide Powders" else "Add Powder")
                        }

                        if (!isCustomMode) {
                            Text(
                                text = "Exact Ratio Locked",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Text(
                                text = "${ingredientsState.size} powders • $totalGrains grains",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (showAddPowderPicker) {
                        val addable = MaterialType.powderMaterials.filter { mat ->
                            ingredientsState.none { it.first == mat }
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(addable, key = { it.name }) { mat ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        isCustomMode = true
                                        ingredientsState.add(mat to 40)
                                        showAddPowderPicker = false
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
                                            text = mat.effectiveDisplayName(),
                                            color = mat.composeReadableNameColor
                                        )
                                    }
                                )
                            }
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

            // Overall Batch Scaler (scales all powders proportionally while keeping exact ratios!)
            Text(
                text = "Scale Total Batch: $totalGrains grains",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = totalGrains.toFloat().coerceIn(20f, 1200f),
                onValueChange = { raw ->
                    val targetTotal = ((raw / 20f).roundToInt() * 20).coerceIn(20, 1200)
                    val curSum = ingredientsState.sumOf { it.second }.coerceAtLeast(1)
                    val pcts = PowderRecipeRegistry.computeNormalizedPercentages(ingredientsState.map { it.second })
                    var assigned = 0
                    val scaled = IntArray(ingredientsState.size)
                    for (i in ingredientsState.indices) {
                        val c = ((targetTotal * pcts[i]) / 100f).roundToInt().coerceAtLeast(1)
                        scaled[i] = c
                        assigned += c
                    }
                    var rem = targetTotal - assigned
                    var k = 0
                    while (rem != 0 && ingredientsState.isNotEmpty()) {
                        val idx = k % ingredientsState.size
                        if (rem > 0) {
                            scaled[idx]++
                            rem--
                        } else if (scaled[idx] > 1) {
                            scaled[idx]--
                            rem++
                        }
                        k++
                        if (k > 500) break
                    }
                    if (curSum != targetTotal) {
                        for (i in ingredientsState.indices) {
                            ingredientsState[i] = ingredientsState[i].first to scaled[i]
                        }
                    }
                },
                valueRange = 20f..1200f
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    80 to "Small (80)",
                    240 to "Medium (240)",
                    420 to "Large (420)",
                    800 to "Mega (800)"
                ).forEach { (count, label) ->
                    FilterChip(
                        selected = totalGrains == count,
                        onClick = {
                            val pcts = PowderRecipeRegistry.computeNormalizedPercentages(ingredientsState.map { it.second })
                            var assigned = 0
                            val scaled = IntArray(ingredientsState.size)
                            for (i in ingredientsState.indices) {
                                val c = (count * pcts[i]) / 100
                                scaled[i] = c.coerceAtLeast(1)
                                assigned += scaled[i]
                            }
                            var rem = count - assigned
                            var k = 0
                            while (rem > 0 && ingredientsState.isNotEmpty()) {
                                scaled[k % ingredientsState.size]++
                                rem--
                                k++
                            }
                            for (i in ingredientsState.indices) {
                                ingredientsState[i] = ingredientsState[i].first to scaled[i]
                            }
                        },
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
                    onClick = {
                        val mixTitle = if (isCustomMode) customMixName.ifBlank { "Custom Mix" } else selectedRecipe.name
                        onStartAutoPowderMix(mixTitle, ingredientsState.toList(), autoCraftOnMix)
                    },
                    enabled = ingredientsState.isNotEmpty(),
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
