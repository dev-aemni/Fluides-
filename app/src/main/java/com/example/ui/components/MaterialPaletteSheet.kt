package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.MaterialCatalog
import com.example.simulation.MaterialCategory
import com.example.simulation.MaterialType
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialPaletteSheet(
    selectedMaterialId: Byte,
    customFuelSpecs: List<CustomFuelSpec> = CustomFuelRegistry.getAllSpecs(),
    onSelectMaterialId: (Byte) -> Unit,
    onInspectMaterialId: (Byte) -> Unit,
    onCustomizeConcrete: () -> Unit = {},
    onConfigureExploder: () -> Unit = {},
    onCreateCustomFluid: () -> Unit = {},
    onEditCustomFluid: (Byte) -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val categories = remember {
        listOf(
            MaterialCategory.ELEMENTS,
            MaterialCategory.POWDERS_BASE,
            MaterialCategory.POWDERS_REACTIVE,
            MaterialCategory.FUELS,
            MaterialCategory.OXIDISERS,
            MaterialCategory.CORROSIVE_LIQUIDS,
            MaterialCategory.COOLANTS,
            MaterialCategory.CUSTOM_FUELS,
            MaterialCategory.THERMAL,
            MaterialCategory.SOLIDS,
            MaterialCategory.MACHINES
        )
    }
    var selectedCategory by remember { mutableStateOf<MaterialCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    val trimmedQuery = searchQuery.trim()

    val allIdsByCategory = remember(customFuelSpecs, trimmedQuery) {
        val baseIds = MaterialCatalog.allPaletteIds()
        val filtered = if (trimmedQuery.isEmpty()) {
            baseIds
        } else {
            baseIds.filter { id ->
                MaterialCatalog.displayName(id).contains(trimmedQuery, ignoreCase = true) ||
                    MaterialCatalog.formula(id).contains(trimmedQuery, ignoreCase = true) ||
                    MaterialCatalog.category(id).label.contains(trimmedQuery, ignoreCase = true) ||
                    (MaterialCatalog.flameabilityCode(id)?.contains(trimmedQuery, ignoreCase = true) == true) ||
                    MaterialCatalog.description(id).contains(trimmedQuery, ignoreCase = true)
            }
        }
        filtered.groupBy { MaterialCatalog.category(it) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "Materials, Fuels & Powders",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Tap any item to equip it • Swipe down to close.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )

            CompactSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search items, formulas, XX/YY or machines...",
                testTagName = "palette_search_input",
                modifier = Modifier.padding(bottom = 8.dp)
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "cat_all") {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All") },
                        modifier = Modifier.testTag("palette_filter_all")
                    )
                }
                items(categories, key = { it.name }) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text(cat.label) },
                        modifier = Modifier.testTag("palette_filter_${cat.name.lowercase()}")
                    )
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(430.dp)
            ) {
                val visibleCategories = if (selectedCategory != null) listOf(selectedCategory!!) else categories
                val totalVisibleMatches = visibleCategories.sumOf { allIdsByCategory[it]?.size ?: 0 }
                if (trimmedQuery.isNotEmpty() && totalVisibleMatches == 0) {
                    item(key = "no_matches") {
                        Text(
                            text = "No materials match \"$trimmedQuery\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                }
                visibleCategories.forEach { category ->
                    val matIds = allIdsByCategory[category].orEmpty()
                    if (matIds.isNotEmpty() || (category == MaterialCategory.CUSTOM_FUELS && trimmedQuery.isEmpty())) {
                        item(key = "header_${category.name}") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 2.dp)
                            ) {
                                Text(
                                    text = category.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (category == MaterialCategory.CUSTOM_FUELS) {
                                    FilledTonalButton(
                                        onClick = onCreateCustomFluid,
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier
                                            .height(40.dp)
                                            .testTag("palette_new_custom_fluid_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Design Fluid", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                        items(matIds, key = { it.toInt() }) { id ->
                            MaterialRowCard(
                                materialId = id,
                                selected = id == selectedMaterialId,
                                onSelect = { onSelectMaterialId(id) },
                                onInspect = { onInspectMaterialId(id) },
                                onCustomizeConcrete = onCustomizeConcrete,
                                onConfigureExploder = onConfigureExploder,
                                onEditCustomFluid = { onEditCustomFluid(id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialRowCard(
    materialId: Byte,
    selected: Boolean,
    onSelect: () -> Unit,
    onInspect: () -> Unit,
    onCustomizeConcrete: () -> Unit,
    onConfigureExploder: () -> Unit,
    onEditCustomFluid: () -> Unit
) {
    val enumMatch = MaterialCatalog.enumOrNull(materialId)
    val flameCode = MaterialCatalog.flameabilityCode(materialId)
    val effectiveName = MaterialCatalog.displayName(materialId)
    val effectiveFormula = MaterialCatalog.formula(materialId)
    val effectiveDensity = MaterialCatalog.density(materialId)
    val baseCol = MaterialCatalog.composeBaseColor(materialId)
    val accentCol = MaterialCatalog.composeAccentColor(materialId)
    val readableNameColor = MaterialCatalog.readableNameColor(materialId)
    val defTempC = MaterialCatalog.defaultTempC(materialId)
    val isCustom = CustomFuelRegistry.isCustomId(materialId)
    val tagKey = enumMatch?.name?.lowercase() ?: "custom_${materialId.toInt()}"

    OutlinedCard(
        onClick = onSelect,
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("palette_item_$tagKey")
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                if (isMachineMaterialId(materialId)) {
                    MachineIconBadge(materialId = materialId, size = 36.dp)
                } else {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(accentCol, baseCol)
                                )
                            )
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    )
                }
            },
            headlineContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = effectiveName,
                        style = MaterialTheme.typography.titleSmall,
                        color = readableNameColor,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = effectiveFormula,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (flameCode != null) {
                        Surface(
                            color = Color(0xFF3B1907),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Color(0x66F97316))
                        ) {
                            Text(
                                text = flameCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFDBA74),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            },
            supportingContent = {
                val statusText = if (flameCode != null) {
                    "Flameability $flameCode • ρ $effectiveDensity g/cm³ • ${defTempC.roundToInt()}°C"
                } else {
                    "ρ $effectiveDensity g/cm³ • ${defTempC.roundToInt()}°C • Non-flammable"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (materialId == MaterialType.CONCRETE.id) {
                        IconButton(
                            onClick = onCustomizeConcrete,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("palette_customize_concrete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = "Customize Solid Concrete color",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else if (materialId == MaterialType.EXPLODER.id) {
                        IconButton(
                            onClick = onConfigureExploder,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("palette_configure_exploder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Configure Exploder power and sensitivity",
                                tint = Color(0xFFF97316)
                            )
                        }
                    } else if (isCustom) {
                        IconButton(
                            onClick = onEditCustomFluid,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Edit custom fluid $effectiveName",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onInspect,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("inspect_material_$tagKey")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "Inspect $effectiveName thermodynamics"
                        )
                    }
                }
            }
        )
    }
}
