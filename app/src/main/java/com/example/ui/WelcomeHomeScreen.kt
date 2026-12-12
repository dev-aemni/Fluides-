package com.example.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GridCodec
import com.example.data.SimulationPageEntity
import com.example.ui.components.gravityLabel
import com.example.ui.theme.NeumorphDarkRim
import com.example.ui.theme.NeumorphLightRim
import com.example.ui.theme.NeumorphShadow
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceHighest
import com.example.ui.theme.WelcomeAmberAccent
import com.example.ui.theme.WelcomeAmberFill
import com.example.ui.theme.WelcomeAmberText
import com.example.ui.theme.WelcomeCopperFill
import com.example.ui.theme.WelcomeCopperText
import com.example.ui.theme.WelcomeOrangeLight
import com.example.ui.theme.WelcomeOrangePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val HeroBevelBrush = Brush.linearGradient(
    colors = listOf(Color(0x38FB923C), ObsidianBorder, NeumorphDarkRim),
    start = Offset(0f, 0f),
    end = Offset(720f, 720f)
)

private val MorphSurfaceBrush = Brush.verticalGradient(
    colors = listOf(ObsidianSurfaceHigh, ObsidianSurface)
)

@Composable
fun WelcomeHomeScreen(
    activePage: SimulationPageEntity?,
    pages: List<SimulationPageEntity>,
    statusBanner: String?,
    onClearStatusBanner: () -> Unit,
    onStartClick: () -> Unit,
    onOpenProject: (SimulationPageEntity) -> Unit,
    onCreateNewProject: () -> Unit,
    onImportFludsClick: () -> Unit,
    onExportFludsClick: (SimulationPageEntity) -> Unit,
    onEditProjectClick: (SimulationPageEntity) -> Unit,
    onDeleteProjectClick: (SimulationPageEntity) -> Unit,
    onHelpClick: () -> Unit,
    onCopyHelpContextClick: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val dateFormat = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            snackbarHostState.showSnackbar(statusBanner)
            onClearStatusBanner()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = ObsidianBg,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(innerPadding)
        ) {
            // Soft ambient warm orange glow depth on dark obsidian canvas
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x24F97316), Color(0x00F97316)),
                        center = Offset(size.width * 0.88f, size.height * 0.08f),
                        radius = size.width * 0.72f
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.88f, size.height * 0.08f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x16FBBF24), Color(0x00FBBF24)),
                        center = Offset(size.width * 0.10f, size.height * 0.25f),
                        radius = size.width * 0.55f
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.10f, size.height * 0.25f)
                )
            }

            LazyColumn(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Soft neumorphic Hero Card
                item(key = "hero_card") {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, HeroBevelBrush),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp)
                            .shadow(
                                elevation = 14.dp,
                                shape = RoundedCornerShape(22.dp),
                                ambientColor = NeumorphShadow,
                                spotColor = NeumorphShadow
                            )
                            .clip(RoundedCornerShape(22.dp))
                            .background(MorphSurfaceBrush)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(18.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                // Original ic_launcher artwork inside a sleek soft neumorphic orange bezel
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .shadow(
                                            elevation = 8.dp,
                                            shape = RoundedCornerShape(15.dp),
                                            ambientColor = Color(0x44F97316),
                                            spotColor = Color(0x44F97316)
                                        )
                                        .clip(RoundedCornerShape(15.dp))
                                        .border(
                                            width = 1.2.dp,
                                            brush = Brush.linearGradient(
                                                listOf(Color(0x66FB923C), ObsidianBorder)
                                            ),
                                            shape = RoundedCornerShape(15.dp)
                                        )
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.fluides_icon_1797012532016),
                                        contentDescription = "Fluides launcher emblem",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                Text(
                                    text = "Fluides",
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Primary Start CTA
                            Button(
                                onClick = onStartClick,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("home_start_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (activePage != null) "Start • ${activePage.name}" else "Start",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Featured soft neumorphic filled row: Help (amber fill) + Copy Help Context (copper-orange fill)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                NeumorphicAccentButton(
                                    onClick = onHelpClick,
                                    fillColor = WelcomeAmberFill,
                                    accentRimColor = WelcomeAmberAccent.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .testTag("home_help_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                        contentDescription = null,
                                        tint = WelcomeAmberAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Help",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = WelcomeAmberText,
                                        maxLines = 1
                                    )
                                }
                                NeumorphicAccentButton(
                                    onClick = onCopyHelpContextClick,
                                    fillColor = WelcomeCopperFill,
                                    accentRimColor = WelcomeOrangeLight.copy(alpha = 0.50f),
                                    modifier = Modifier
                                        .weight(1.38f)
                                        .height(46.dp)
                                        .testTag("home_copy_help_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        tint = WelcomeOrangeLight,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Copy Help Context",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = WelcomeCopperText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Compact Saved Projects header + Import .fluds & New actions
                item(key = "projects_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp)
                            .padding(top = 6.dp, bottom = 2.dp)
                    ) {
                        Text(
                            text = "Saved Projects (${pages.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onImportFludsClick,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ObsidianBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .height(38.dp)
                                    .testTag("home_import_fluds_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text("Import .fluds", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }

                            Button(
                                onClick = onCreateNewProject,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ObsidianSurfaceHighest,
                                    contentColor = MaterialTheme.colorScheme.primary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .height(38.dp)
                                    .testTag("home_new_project_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("New", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                }

                if (pages.isEmpty()) {
                    item(key = "empty_projects") {
                        Surface(
                            color = ObsidianSurface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 680.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "No saved projects",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Create a new chamber or import a .fluds blueprint.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = onCreateNewProject) {
                                    Text("Create")
                                }
                            }
                        }
                    }
                } else {
                    items(pages, key = { it.id }) { page ->
                        val isActive = page.id == activePage?.id
                        CompactSavedProjectCard(
                            page = page,
                            isActive = isActive,
                            updatedLabel = dateFormat.format(Date(page.updatedAt)),
                            onOpen = { onOpenProject(page) },
                            onExportFluds = { onExportFludsClick(page) },
                            onEdit = { onEditProjectClick(page) },
                            onDelete = { onDeleteProjectClick(page) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 680.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NeumorphicAccentButton(
    onClick: () -> Unit,
    fillColor: Color,
    accentRimColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        color = fillColor,
        shape = RoundedCornerShape(13.dp),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(listOf(accentRimColor, NeumorphDarkRim))
        ),
        modifier = modifier.shadow(
            elevation = 6.dp,
            shape = RoundedCornerShape(13.dp),
            ambientColor = NeumorphShadow,
            spotColor = NeumorphShadow
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun CompactSavedProjectCard(
    page: SimulationPageEntity,
    isActive: Boolean,
    updatedLabel: String,
    onOpen: () -> Unit,
    onExportFluds: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderBrush = if (isActive) {
        Brush.linearGradient(listOf(WelcomeOrangePrimary.copy(alpha = 0.7f), ObsidianBorder))
    } else {
        Brush.verticalGradient(listOf(NeumorphLightRim, Color(0xFF1A1E29)))
    }

    Surface(
        onClick = onOpen,
        color = Color.Transparent,
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(if (isActive) 1.3.dp else 1.dp, borderBrush),
        modifier = modifier
            .shadow(
                elevation = if (isActive) 8.dp else 5.dp,
                shape = RoundedCornerShape(15.dp),
                ambientColor = NeumorphShadow,
                spotColor = NeumorphShadow
            )
            .clip(RoundedCornerShape(15.dp))
            .background(
                if (isActive) {
                    Brush.horizontalGradient(listOf(ObsidianSurfaceHighest, ObsidianSurface))
                } else {
                    MorphSurfaceBrush
                }
            )
            .testTag("home_project_card_${page.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            BlueprintThumbnail(
                compressedGridBase64 = page.compressedGridBase64,
                isActive = isActive,
                contentDescription = "${page.name} blueprint preview"
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                    Text(
                        text = page.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "${page.particleCount} px • ${page.ambientTempC.roundToInt()}°C • ${gravityLabel(page.gravityScale)} • $updatedLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (page.notes.isNotBlank()) {
                    Text(
                        text = page.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onExportFluds,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("export_fluds_${page.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = "Export ${page.name} as .fluds",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("home_edit_page_${page.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit ${page.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("home_delete_page_${page.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Delete ${page.name}",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BlueprintThumbnail(
    compressedGridBase64: String,
    isActive: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val thumbWidth = 54
    val thumbHeight = 88

    val bitmapState by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = compressedGridBase64
    ) {
        value = withContext(Dispatchers.Default) {
            val pixels = GridCodec.renderThumbnailPixels(
                compressedBase64 = compressedGridBase64,
                thumbWidth = thumbWidth,
                thumbHeight = thumbHeight
            ) ?: return@withContext null
            Bitmap.createBitmap(pixels, thumbWidth, thumbHeight, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = 44.dp, height = 68.dp)
            .semantics { this.contentDescription = contentDescription }
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF06080D))
            .border(
                width = if (isActive) 1.2.dp else 1.dp,
                color = if (isActive) WelcomeOrangePrimary.copy(alpha = 0.65f) else ObsidianBorder,
                shape = RoundedCornerShape(10.dp)
            )
    ) {
        val bmp = bitmapState
        if (bmp != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawImage(
                    image = bmp,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.None
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(ObsidianSurfaceHigh)
            )
        }
    }
}
