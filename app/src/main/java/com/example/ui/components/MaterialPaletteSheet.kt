package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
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
import com.example.simulation.MaterialCategory
import com.example.simulation.MaterialType
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialPaletteSheet(
    selectedMaterial: MaterialType,
    onSelectMaterial: (MaterialType) -> Unit,
    onInspectMaterial: (MaterialType) -> Unit,
    onCustomizeConcrete: () -> Unit = {},
    onConfigureExploder: () -> Unit = {},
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
            MaterialCategory.COOLANTS,
            MaterialCategory.CUSTOM_FUELS,
            MaterialCategory.THERMAL,
            MaterialCategory.SOLIDS
        )
    }
    var selectedCategory by remember { mutableStateOf<MaterialCategory?>(null) }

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
                text = "Filter by category (Fuels, Oxidisers, Base/Reactive Powders) or tap Info for specs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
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
                    .height(450.dp)
            ) {
                val visibleCategories = if (selectedCategory != null) listOf(selectedCategory!!) else categories
                visibleCategories.forEach { category ->
                    val mats = MaterialType.paletteMaterials.filter { it.category == category }
                    if (mats.isNotEmpty()) {
                        item(key = "header_${category.name}") {
                            Text(
                                text = category.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }
                        items(mats, key = { it.name }) { mat ->
                            MaterialRowCard(
                                material = mat,
                                selected = mat == selectedMaterial,
                                onSelect = { onSelectMaterial(mat) },
                                onInspect = { onInspectMaterial(mat) },
                                onCustomizeConcrete = onCustomizeConcrete,
                                onConfigureExploder = onConfigureExploder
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
    material: MaterialType,
    selected: Boolean,
    onSelect: () -> Unit,
    onInspect: () -> Unit,
    onCustomizeConcrete: () -> Unit,
    onConfigureExploder: () -> Unit
) {
    val flameCode = material.effectiveFlameabilityCode()
    val effectiveName = material.effectiveDisplayName()
    val effectiveFormula = material.effectiveFormula()
    val effectiveDensity = material.effectiveDensity()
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
            .testTag("palette_item_${material.name.lowercase()}")
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(material.composeAccentColor, material.composeBaseColor)
                            )
                        )
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                )
            },
            headlineContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = effectiveName,
                        style = MaterialTheme.typography.titleSmall,
                        color = material.composeReadableNameColor,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = effectiveFormula,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (flameCode != null) {
                        androidx.compose.material3.Surface(
                            color = Color(0xFF3B1907),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x66F97316))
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
                    "Flameability $flameCode • ρ $effectiveDensity g/cm³ • ${material.defaultTempC.roundToInt()}°C"
                } else {
                    "ρ $effectiveDensity g/cm³ • ${material.defaultTempC.roundToInt()}°C • Non-flammable"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (material == MaterialType.CONCRETE) {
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
                    } else if (material == MaterialType.EXPLODER) {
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
                            .testTag("inspect_material_${material.name.lowercase()}")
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
