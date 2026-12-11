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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val categories = listOf(
        MaterialCategory.FLUIDS,
        MaterialCategory.ROCKET_OILS,
        MaterialCategory.THERMAL,
        MaterialCategory.SOLIDS
    )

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
                text = "Fluids, Propellants & Materials",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Select a substance for the Pen, or tap Info for thermodynamic properties.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(480.dp)
            ) {
                categories.forEach { category ->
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
                                onInspect = { onInspectMaterial(mat) }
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
    onInspect: () -> Unit
) {
    val flashStr = material.flashPointC?.let { "Flash ${it.roundToInt()}°C" } ?: "Non-flammable"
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
                        text = material.displayName,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = material.formula,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            supportingContent = {
                Text(
                    text = "ρ ${material.density} g/cm³ • ${material.defaultTempC.roundToInt()}°C • $flashStr",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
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
                            .size(44.dp)
                            .testTag("inspect_material_${material.name.lowercase()}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "Inspect ${material.displayName} thermodynamics"
                        )
                    }
                }
            }
        )
    }
}
