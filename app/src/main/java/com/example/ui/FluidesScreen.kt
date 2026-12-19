package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.simulation.BlockConfigRegistry
import com.example.simulation.BrushSizeScale
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.MaterialCatalog
import com.example.simulation.MaterialCategory
import com.example.simulation.MaterialType
import com.example.simulation.PowderDispenseMode
import com.example.ui.components.AutoPourMixSheet
import com.example.ui.components.AutoPowderMixSheet
import com.example.ui.components.BatteryConfigDialog
import com.example.ui.components.ClearPageWarningDialog
import com.example.ui.components.CompactSearchField
import com.example.ui.components.ConcreteColorDialog
import com.example.ui.components.CreatePageDialog
import com.example.ui.components.CustomDynamiteSheet
import com.example.ui.components.CustomFuelDesignerSheet
import com.example.ui.components.DeletePageWarningDialog
import com.example.ui.components.EditPageDialog
import com.example.ui.components.ExploderConfigDialog
import com.example.ui.components.FluidesScriptSheet
import com.example.ui.components.MachineIconBadge
import com.example.ui.components.MaterialPaletteSheet
import com.example.ui.components.MaterialSpecsDialog
import com.example.ui.components.PagesManagerSheet
import com.example.ui.components.SaveAsDialog
import com.example.ui.components.SimulationCanvas
import com.example.ui.components.TapFaucetIcon
import com.example.ui.components.formatFluidVolume
import com.example.ui.components.isMachineMaterialId
import com.example.ui.theme.WorkflowMenuPalette
import kotlin.math.roundToInt

import com.example.simulation.PowderRecipe

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FluidesScreen(
    viewModel: FluidesViewModel,
    onOpenHelp: () -> Unit = {},
    onCopyHelpContext: () -> Unit = {},
    onExportActiveFluds: () -> Unit = {},
    onExportCustomFluid: (CustomFuelSpec) -> Unit = {},
    onExportCustomPowder: (PowderRecipe) -> Unit = {},
    onImportCustomItem: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSaveMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showTopSearch by remember { mutableStateOf(false) }
    var topSearchQuery by remember { mutableStateOf("") }
    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var speedAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    var saveAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    var overflowAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    var categoryAnchorBounds by remember { mutableStateOf<Rect?>(null) }

    fun dismissAllMenus() {
        showSpeedMenu = false
        showSaveMenu = false
        showOverflowMenu = false
        showCategoryMenu = false
    }

    val categoryOptions = remember {
        listOf<Pair<MaterialCategory?, String>>(
            null to "All Lists",
            MaterialCategory.ELEMENTS to "Elements & Nuclear",
            MaterialCategory.POWDERS_BASE to "Base Powders",
            MaterialCategory.POWDERS_REACTIVE to "Craft Powders",
            MaterialCategory.FUELS to "Fuels & Oils",
            MaterialCategory.OXIDISERS to "Oxidisers",
            MaterialCategory.CORROSIVE_LIQUIDS to "Corrosive Liquids",
            MaterialCategory.COOLANTS to "Coolants",
            MaterialCategory.THERMAL to "Fire & Sparks",
            MaterialCategory.SOLIDS to "Solids",
            MaterialCategory.MACHINES to "Machines & Electric",
            MaterialCategory.CUSTOM_FUELS to "Custom Fuels"
        )
    }

    val hasAnyModalOpen = state.showClearWarning ||
        state.showPagesSheet ||
        state.showMaterialSheet ||
        state.showCreatePageDialog ||
        state.showSaveAsDialog ||
        state.pageBeingEdited != null ||
        state.pagePendingDelete != null ||
        state.inspectMaterialId != null ||
        state.inspectMaterial != null ||
        state.showAutoPourSheet ||
        state.showAutoPowderMixSheet ||
        state.showCustomFuelSheet ||
        state.showScriptSheet ||
        state.showHelpSheet ||
        state.showHomeSettingsDialog ||
        state.showConcreteColorDialog ||
        state.showExploderConfigDialog ||
        showSpeedMenu ||
        showSaveMenu ||
        showOverflowMenu ||
        showCategoryMenu

    BackHandler(enabled = !hasAnyModalOpen) {
        viewModel.returnToHomeMenu()
    }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    val chromeObsidian = Color(0xFF0A0D13)
    val chromeDivider = Color.White.copy(alpha = 0.08f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootCoords = it }
    ) {
    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        },
        topBar = {
            Surface(
                color = chromeObsidian,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(horizontal = 4.dp)
                    ) {
                        IconButton(
                            onClick = { viewModel.returnToHomeMenu() },
                            modifier = Modifier.testTag("sandbox_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = "Main Menu",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { viewModel.setPagesSheetVisible(true) }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("active_page_header")
                        ) {
                            Text(
                                text = state.activePage?.name ?: "Fluides",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val avgDisplay = if (state.avgTempC.isFinite()) state.avgTempC.roundToInt() else 22
                            val totalVolumeDisplay = formatFluidVolume(state.totalFluidMl)
                            val unsavedSuffix = if (state.hasUnsavedChanges) " • *" else ""
                            Text(
                                text = "$totalVolumeDisplay • ${avgDisplay}°C$unsavedSuffix",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (state.hasUnsavedChanges) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = {
                                dismissAllMenus()
                                showTopSearch = !showTopSearch
                                if (!showTopSearch) topSearchQuery = ""
                            },
                            modifier = Modifier.testTag("top_search_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (showTopSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = if (showTopSearch) "Close search" else "Search items",
                                tint = if (showTopSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Surface(
                            color = Color(0xFF131924),
                            shape = RoundedCornerShape(7.dp),
                            modifier = Modifier
                                .height(26.dp)
                                .testTag("live_fps_counter")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 7.dp)
                            ) {
                                val fpsColor = when {
                                    !state.isRunning || state.liveFps <= 0 -> Color(0xFF94A3B8)
                                    state.liveFps >= 55 -> Color(0xFF34D399)
                                    state.liveFps >= 35 -> Color(0xFF38BDF8)
                                    else -> Color(0xFFFBBF24)
                                }
                                Text(
                                    text = "${if (state.isRunning) state.liveFps else 0} FPS",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                    color = fpsColor,
                                    maxLines = 1
                                )
                            }
                        }

                        Box(
                            modifier = Modifier.onGloballyPositioned { coords ->
                                rootCoords?.let { root ->
                                    speedAnchorBounds = root.localBoundingBoxOf(coords, clipBounds = false)
                                }
                            }
                        ) {
                            val speedLabel = if (state.speedMultiplier == 0.5f) {
                                "0.5x"
                            } else {
                                "${state.speedMultiplier.toInt()}x"
                            }
                            Surface(
                                color = if (state.speedMultiplier != 1.0f) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color(0xFF131924)
                                },
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .combinedClickable(
                                        onClick = { viewModel.toggleSpeedQuick() },
                                        onLongClick = {
                                            dismissAllMenus()
                                            showSpeedMenu = true
                                        }
                                    )
                                    .testTag("speed_button")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = speedLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (state.speedMultiplier != 1.0f) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { viewModel.togglePlayPause() },
                            modifier = Modifier.testTag("play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (state.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isRunning) "Pause" else "Play",
                                tint = if (state.isRunning) MaterialTheme.colorScheme.onSurface else Color(0xFF34D399),
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        Box(
                            modifier = Modifier.onGloballyPositioned { coords ->
                                rootCoords?.let { root ->
                                    saveAnchorBounds = root.localBoundingBoxOf(coords, clipBounds = false)
                                }
                            }
                        ) {
                            IconButton(
                                onClick = {
                                    dismissAllMenus()
                                    showSaveMenu = true
                                },
                                modifier = Modifier.testTag("top_save_menu_button")
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (state.hasUnsavedChanges) {
                                            Badge(containerColor = Color(0xFFF59E0B))
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Save,
                                        contentDescription = "Save or Save As",
                                        tint = if (state.hasUnsavedChanges) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier.onGloballyPositioned { coords ->
                                rootCoords?.let { root ->
                                    overflowAnchorBounds = root.localBoundingBoxOf(coords, clipBounds = false)
                                }
                            }
                        ) {
                            IconButton(
                                onClick = {
                                    dismissAllMenus()
                                    showOverflowMenu = true
                                },
                                modifier = Modifier.testTag("top_overflow_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More lab options",
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                    AnimatedVisibility(visible = showTopSearch) {
                        val allSearchIds = remember(state.customFuelSpecs, state.customFuelsVersion) {
                            MaterialCatalog.allPaletteIds()
                        }
                        val matchedIds = remember(
                            allSearchIds,
                            topSearchQuery,
                            state.customFuelsVersion,
                            state.blockConfigsVersion
                        ) {
                            val q = topSearchQuery.trim()
                            val list = if (q.isEmpty()) {
                                allSearchIds
                            } else {
                                allSearchIds.filter { id ->
                                    MaterialCatalog.displayName(id).contains(q, ignoreCase = true) ||
                                        MaterialCatalog.formula(id).contains(q, ignoreCase = true) ||
                                        MaterialCatalog.category(id).label.contains(q, ignoreCase = true) ||
                                        (MaterialCatalog.flameabilityCode(id)?.contains(q, ignoreCase = true) == true)
                                }
                            }
                            list.take(40)
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("top_search_bar")
                        ) {
                            CompactSearchField(
                                query = topSearchQuery,
                                onQueryChange = { topSearchQuery = it },
                                placeholder = "Search items, powders, fuels, machines...",
                                testTagName = "top_search_input"
                            )
                            if (matchedIds.isEmpty()) {
                                Text(
                                    text = "No matching items",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            } else {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(matchedIds, key = { it.toInt() }) { id ->
                                        val isSelected = id == state.selectedMaterialId
                                        val isMachine = isMachineMaterialId(id)
                                        val swatchColor = Color(MaterialCatalog.baseColor(id))
                                        val label = remember(id, state.customFuelsVersion, state.blockConfigsVersion) {
                                            MaterialCatalog.displayName(id).substringBefore(" (")
                                        }
                                        Surface(
                                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color(0xFF131924),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(
                                                    width = if (isSelected) 1.4.dp else 0.75.dp,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f),
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .clickable {
                                                    viewModel.selectMaterialId(id)
                                                    showTopSearch = false
                                                    topSearchQuery = ""
                                                }
                                                .testTag("top_search_result_${id.toInt()}")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(horizontal = 8.dp)
                                            ) {
                                                if (isMachine) {
                                                    MachineIconBadge(materialId = id, size = 18.dp)
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(12.dp)
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(swatchColor)
                                                            .border(0.75.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                                                    )
                                                }
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialCatalog.readableNameColor(id),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = chromeDivider)
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 720.dp

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        SimulationCanvas(
                            bitmap = viewModel.renderBitmap,
                            frameTick = 0L,
                            frameTickProvider = { viewModel.renderFrameTick.longValue },
                            imageBitmapProvider = viewModel::currentRenderImageBitmap,
                            toolMode = state.toolMode,
                            brushRadius = state.brushRadius,
                            brushRadiusCells = state.brushRadiusCells,
                            selectedMaterial = state.selectedMaterial,
                            selectedMaterialId = state.selectedMaterialId,
                            thermalVision = state.thermalVision,
                            probeSample = state.probeSample,
                            activePourMl = state.activePourMl,
                            activePourMaterial = state.activePourMaterial,
                            activePourMaterialId = state.activePourMaterialId,
                            onStroke = viewModel::onCanvasStroke,
                            onStrokeEnd = viewModel::onCanvasStrokeEnded,
                            onDismissProbe = viewModel::dismissProbe,
                            autoPourStatusText = state.autoPourStatusText,
                            onStopAutoPour = viewModel::stopAutoPourMix,
                            gridWidth = state.canvasGridWidth,
                            gridHeight = state.canvasGridHeight,
                            glBridge = viewModel.glBridge,
                            onDynamiteDown = viewModel::tryGrabOrSpawnDynamite,
                            onDynamiteMove = viewModel::moveHeldDynamite,
                            onDynamiteUp = viewModel::releaseHeldDynamite,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Surface(
                        color = chromeObsidian,
                        modifier = Modifier
                            .width(360.dp)
                            .fillMaxHeight()
                            .navigationBarsPadding()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            QuickFireAndEssentialsStrip(
                                selectedMaterialId = state.selectedMaterialId,
                                toolMode = state.toolMode,
                                onSelectMaterialId = viewModel::selectMaterialId
                            )
                            QuickMaterialStrip(
                                selectedMaterialId = state.selectedMaterialId,
                                selectedCategory = state.selectedQuickCategory,
                                toolMode = state.toolMode,
                                customFuelSpecs = state.customFuelSpecs,
                                customFuelsVersion = state.customFuelsVersion,
                                blockConfigsVersion = state.blockConfigsVersion,
                                categoryOptions = categoryOptions,
                                rootCoordsProvider = { rootCoords },
                                onOpenCategoryMenu = { bounds ->
                                    dismissAllMenus()
                                    categoryAnchorBounds = bounds
                                    showCategoryMenu = true
                                },
                                onSelectMaterialId = viewModel::selectMaterialId,
                                onOpenAllMaterials = { viewModel.setMaterialSheetVisible(true) }
                            )
                            NativeToolPanel(
                                state = state,
                                onSelectTool = viewModel::setToolMode,
                                onOpenPowderMix = { viewModel.setAutoPowderMixSheetVisible(true) },
                                onCustomizeConcrete = { viewModel.setConcreteColorDialogVisible(true) },
                                onConfigureExploder = { viewModel.setExploderConfigDialogVisible(true) },
                                onConfigureBattery = { viewModel.setBatteryConfigDialogVisible(true) },
                                onOpenCustomDynamite = { viewModel.setCustomDynamiteSheetVisible(true) },
                                onSelectBrushLevel = viewModel::setBrushLevel,
                                onInspectSelected = { viewModel.inspectMaterialId(state.selectedMaterialId) },
                                onRequestClear = viewModel::requestClearPage
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Edge-to-edge hardware GL simulation viewport
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        SimulationCanvas(
                            bitmap = viewModel.renderBitmap,
                            frameTick = 0L,
                            frameTickProvider = { viewModel.renderFrameTick.longValue },
                            imageBitmapProvider = viewModel::currentRenderImageBitmap,
                            toolMode = state.toolMode,
                            brushRadius = state.brushRadius,
                            brushRadiusCells = state.brushRadiusCells,
                            selectedMaterial = state.selectedMaterial,
                            selectedMaterialId = state.selectedMaterialId,
                            thermalVision = state.thermalVision,
                            probeSample = state.probeSample,
                            activePourMl = state.activePourMl,
                            activePourMaterial = state.activePourMaterial,
                            activePourMaterialId = state.activePourMaterialId,
                            onStroke = viewModel::onCanvasStroke,
                            onStrokeEnd = viewModel::onCanvasStrokeEnded,
                            onDismissProbe = viewModel::dismissProbe,
                            autoPourStatusText = state.autoPourStatusText,
                            onStopAutoPour = viewModel::stopAutoPourMix,
                            gridWidth = state.canvasGridWidth,
                            gridHeight = state.canvasGridHeight,
                            glBridge = viewModel.glBridge,
                            onDynamiteDown = viewModel::tryGrabOrSpawnDynamite,
                            onDynamiteMove = viewModel::moveHeldDynamite,
                            onDynamiteUp = viewModel::releaseHeldDynamite,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Spacious, legible native obsidian dock with Fire/Utility quick shortcuts & zero dead void
                    Surface(
                        color = chromeObsidian,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            HorizontalDivider(thickness = 0.75.dp, color = chromeDivider)
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                QuickFireAndEssentialsStrip(
                                    selectedMaterialId = state.selectedMaterialId,
                                    toolMode = state.toolMode,
                                    onSelectMaterialId = viewModel::selectMaterialId
                                )
                                QuickMaterialStrip(
                                    selectedMaterialId = state.selectedMaterialId,
                                    selectedCategory = state.selectedQuickCategory,
                                    toolMode = state.toolMode,
                                    customFuelSpecs = state.customFuelSpecs,
                                    customFuelsVersion = state.customFuelsVersion,
                                    blockConfigsVersion = state.blockConfigsVersion,
                                    categoryOptions = categoryOptions,
                                    rootCoordsProvider = { rootCoords },
                                    onOpenCategoryMenu = { bounds ->
                                        dismissAllMenus()
                                        categoryAnchorBounds = bounds
                                        showCategoryMenu = true
                                    },
                                    onSelectMaterialId = viewModel::selectMaterialId,
                                    onOpenAllMaterials = { viewModel.setMaterialSheetVisible(true) }
                                )
                                NativeToolPanel(
                                    state = state,
                                    onSelectTool = viewModel::setToolMode,
                                    onOpenPowderMix = { viewModel.setAutoPowderMixSheetVisible(true) },
                                    onCustomizeConcrete = { viewModel.setConcreteColorDialogVisible(true) },
                                    onConfigureExploder = { viewModel.setExploderConfigDialogVisible(true) },
                                    onConfigureBattery = { viewModel.setBatteryConfigDialogVisible(true) },
                                    onOpenCustomDynamite = { viewModel.setCustomDynamiteSheetVisible(true) },
                                    onSelectBrushLevel = viewModel::setBrushLevel,
                                    onInspectSelected = { viewModel.inspectMaterialId(state.selectedMaterialId) },
                                    onRequestClear = viewModel::requestClearPage
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    InWindowAnchoredMenu(
        expanded = showSpeedMenu,
        anchorBounds = speedAnchorBounds,
        alignEnd = true,
        preferAbove = false,
        maxWidth = 210.dp,
        maxHeight = 280.dp,
        onDismissRequest = { showSpeedMenu = false }
    ) {
        listOf(
            0.5f to "0.5x (Slow Motion)",
            1.0f to "1x (Normal)",
            2.0f to "2x (Fast)",
            3.0f to "3x (Turbo)",
            4.0f to "4x (Hyper)"
        ).forEach { (speedVal, label) ->
            DropdownMenuItem(
                text = { Text(label, style = MaterialTheme.typography.labelMedium) },
                trailingIcon = {
                    if (state.speedMultiplier == speedVal) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                onClick = {
                    viewModel.setSpeedMultiplier(speedVal)
                    showSpeedMenu = false
                }
            )
        }
    }

    InWindowAnchoredMenu(
        expanded = showSaveMenu,
        anchorBounds = saveAnchorBounds,
        alignEnd = true,
        preferAbove = false,
        maxWidth = 232.dp,
        maxHeight = 200.dp,
        onDismissRequest = { showSaveMenu = false }
    ) {
        DropdownMenuItem(
            text = {
                Column {
                    Text("Save", style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = "Overwrite \"${state.activePage?.name ?: "Blueprint"}\"",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            leadingIcon = { Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp)) },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            onClick = {
                viewModel.saveActivePage(showToast = true)
                showSaveMenu = false
            },
            modifier = Modifier.testTag("save_overwrite_button")
        )
        DropdownMenuItem(
            text = {
                Column {
                    Text("Save As...", style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = "Save as new blueprint",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            leadingIcon = { Icon(Icons.Outlined.SaveAs, contentDescription = null, modifier = Modifier.size(18.dp)) },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            onClick = {
                viewModel.setSaveAsDialogVisible(true)
                showSaveMenu = false
            },
            modifier = Modifier.testTag("save_as_new_button")
        )
    }

    InWindowAnchoredMenu(
        expanded = showOverflowMenu,
        anchorBounds = overflowAnchorBounds,
        alignEnd = true,
        preferAbove = false,
        fixedWidth = 214.dp,
        maxHeight = 350.dp,
        onDismissRequest = { showOverflowMenu = false }
    ) {
        if (!state.isRunning) {
            WorkflowColoredMenuItem(
                label = "Step Frame",
                icon = Icons.Rounded.SkipNext,
                tintColor = WorkflowMenuPalette.StepFrame,
                onClick = {
                    viewModel.stepOnce()
                    showOverflowMenu = false
                }
            )
        }
        WorkflowColoredMenuItem(
            label = "Auto-Pour (mL)",
            icon = Icons.Rounded.Science,
            tintColor = WorkflowMenuPalette.AutoPour,
            onClick = {
                viewModel.setAutoPourSheetVisible(true)
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Powder Mix",
            icon = Icons.Rounded.Grain,
            tintColor = WorkflowMenuPalette.PowderMix,
            onClick = {
                viewModel.setAutoPowderMixSheetVisible(true)
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Custom Fluid",
            icon = Icons.Rounded.Tune,
            tintColor = WorkflowMenuPalette.CustomFluid,
            onClick = {
                viewModel.setCustomFuelSheetVisible(true)
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Fluides Script",
            icon = Icons.Rounded.Code,
            tintColor = WorkflowMenuPalette.ScriptEditor,
            onClick = {
                viewModel.setScriptSheetVisible(true)
                showOverflowMenu = false
            },
            modifier = Modifier.testTag("menu_fluides_script")
        )
        WorkflowColoredMenuItem(
            label = if (state.thermalVision) "IR Thermal: ON" else "IR Thermal: OFF",
            icon = Icons.Rounded.Thermostat,
            tintColor = WorkflowMenuPalette.ThermalVision,
            onClick = {
                viewModel.toggleThermalVision()
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = if (state.tiltGravityEnabled) "Tilt Gravity: ON" else "Tilt Gravity: OFF",
            icon = Icons.Rounded.ScreenRotation,
            tintColor = WorkflowMenuPalette.TiltGravity,
            onClick = {
                viewModel.toggleTiltGravity()
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = if (state.alkaliVaporSensitivityEnabled) "Alkali Vapor: ON" else "Alkali Vapor: OFF",
            icon = Icons.Rounded.WaterDrop,
            tintColor = WorkflowMenuPalette.AlkaliTrigger,
            onClick = {
                viewModel.toggleAlkaliVaporSensitivity()
                showOverflowMenu = false
            },
            modifier = Modifier.testTag("menu_alkali_vapor_toggle")
        )
        WorkflowColoredMenuItem(
            label = "Battery Config",
            icon = Icons.Rounded.BatteryChargingFull,
            tintColor = Color(0xFF34D399),
            onClick = {
                viewModel.setBatteryConfigDialogVisible(true)
                showOverflowMenu = false
            },
            modifier = Modifier.testTag("menu_battery_config")
        )
        WorkflowColoredMenuItem(
            label = "Custom Dynamite",
            icon = Icons.Rounded.LocalFireDepartment,
            tintColor = Color(0xFFEF4444),
            onClick = {
                viewModel.setCustomDynamiteSheetVisible(true)
                showOverflowMenu = false
            },
            modifier = Modifier.testTag("menu_custom_dynamite")
        )
        WorkflowColoredMenuItem(
            label = "Save",
            icon = Icons.Outlined.Save,
            tintColor = WorkflowMenuPalette.SaveOverwrite,
            onClick = {
                viewModel.saveActivePage(showToast = true)
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Save As...",
            icon = Icons.Outlined.SaveAs,
            tintColor = WorkflowMenuPalette.SaveAsNew,
            onClick = {
                viewModel.setSaveAsDialogVisible(true)
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Edit Page",
            icon = Icons.Outlined.Edit,
            tintColor = WorkflowMenuPalette.EditPage,
            onClick = {
                state.activePage?.let { viewModel.startEditingPage(it) }
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Pages",
            icon = Icons.Outlined.FolderOpen,
            tintColor = WorkflowMenuPalette.PagesManager,
            onClick = {
                viewModel.setPagesSheetVisible(true)
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Export .fluds",
            icon = Icons.Rounded.FileDownload,
            tintColor = WorkflowMenuPalette.ExportFluds,
            onClick = {
                onExportActiveFluds()
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Settings (${state.canvasSizeScale}/5)",
            icon = Icons.Rounded.Settings,
            tintColor = WorkflowMenuPalette.SettingsCanvas,
            onClick = {
                onOpenSettings()
                showOverflowMenu = false
            },
            modifier = Modifier.testTag("menu_settings_canvas_size")
        )
        WorkflowColoredMenuItem(
            label = "Help",
            icon = Icons.AutoMirrored.Rounded.HelpOutline,
            tintColor = WorkflowMenuPalette.HelpGuide,
            onClick = {
                onOpenHelp()
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Copy Context",
            icon = Icons.Rounded.ContentCopy,
            tintColor = WorkflowMenuPalette.CopyContext,
            onClick = {
                onCopyHelpContext()
                showOverflowMenu = false
            }
        )
        WorkflowColoredMenuItem(
            label = "Main Menu",
            icon = Icons.Rounded.Home,
            tintColor = WorkflowMenuPalette.MainMenu,
            onClick = {
                showOverflowMenu = false
                viewModel.returnToHomeMenu()
            }
        )
    }

    InWindowAnchoredMenu(
        expanded = showCategoryMenu,
        anchorBounds = categoryAnchorBounds,
        alignEnd = false,
        preferAbove = true,
        maxWidth = 220.dp,
        maxHeight = 320.dp,
        onDismissRequest = { showCategoryMenu = false }
    ) {
        categoryOptions.forEach { (cat, label) ->
            DropdownMenuItem(
                text = { Text(label, style = MaterialTheme.typography.labelMedium) },
                trailingIcon = {
                    if (state.selectedQuickCategory == cat) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                onClick = {
                    viewModel.selectQuickCategory(cat)
                    showCategoryMenu = false
                }
            )
        }
    }
    }

    if (state.showClearWarning) {
        ClearPageWarningDialog(
            pageName = state.activePage?.name ?: "Current Page",
            particleCount = state.activeParticles,
            onConfirmClear = viewModel::confirmClearPage,
            onDismiss = viewModel::dismissClearWarning
        )
    }

    if (state.showPagesSheet) {
        PagesManagerSheet(
            pages = pages,
            activePageId = state.activePage?.id,
            onSelectPage = viewModel::selectPage,
            onCreatePageClick = { viewModel.setCreatePageDialogVisible(true) },
            onEditPageClick = viewModel::startEditingPage,
            onDeletePageClick = viewModel::requestDeletePage,
            onDismiss = { viewModel.setPagesSheetVisible(false) }
        )
    }

    if (state.showMaterialSheet) {
        MaterialPaletteSheet(
            selectedMaterialId = state.selectedMaterialId,
            customFuelSpecs = state.customFuelSpecs,
            onSelectMaterialId = { viewModel.selectMaterialId(it, closeSheet = false) },
            onInspectMaterialId = { viewModel.inspectMaterialId(it) },
            onCustomizeConcrete = { viewModel.setConcreteColorDialogVisible(true) },
            onConfigureExploder = { viewModel.setExploderConfigDialogVisible(true) },
            onCreateCustomFluid = { viewModel.setCustomFuelSheetVisible(true, null) },
            onEditCustomFluid = { id -> viewModel.setCustomFuelSheetVisible(true, id) },
            onDismiss = { viewModel.setMaterialSheetVisible(false) }
        )
    }

    if (state.showCreatePageDialog) {
        CreatePageDialog(
            onCreate = viewModel::createNewPage,
            onDismiss = { viewModel.setCreatePageDialogVisible(false) }
        )
    }

    if (state.showSaveAsDialog) {
        val current = state.activePage
        SaveAsDialog(
            currentName = current?.name ?: "Blueprint",
            currentNotes = current?.notes ?: "",
            onConfirmSaveAs = viewModel::saveAsNewPage,
            onDismiss = { viewModel.setSaveAsDialogVisible(false) }
        )
    }

    state.pageBeingEdited?.let { editingPage ->
        EditPageDialog(
            page = editingPage,
            onSave = { newName, newNotes, temp, gravity ->
                viewModel.saveEditedPageDetails(editingPage, newName, newNotes, temp, gravity)
            },
            onDismiss = viewModel::dismissEditPage
        )
    }

    state.pagePendingDelete?.let { pending ->
        DeletePageWarningDialog(
            page = pending,
            onConfirmDelete = viewModel::confirmDeletePage,
            onDismiss = viewModel::dismissDeletePage
        )
    }

    (state.inspectMaterialId ?: state.inspectMaterial?.id)?.let { matId ->
        val matEnum = MaterialCatalog.enumOrNull(matId) ?: MaterialType.CUSTOM_FUEL_1
        MaterialSpecsDialog(
            material = matEnum,
            materialId = matId,
            onSelectToPen = {
                viewModel.selectMaterialId(matId)
                viewModel.inspectMaterialId(null)
            },
            onCustomizeConcrete = if (matId == MaterialType.CONCRETE.id) {
                {
                    viewModel.inspectMaterialId(null)
                    viewModel.setConcreteColorDialogVisible(true)
                }
            } else null,
            onConfigureExploder = if (matId == MaterialType.EXPLODER.id) {
                {
                    viewModel.inspectMaterialId(null)
                    viewModel.setExploderConfigDialogVisible(true)
                }
            } else null,
            onEditCustomFluid = if (CustomFuelRegistry.isCustomId(matId)) {
                {
                    viewModel.inspectMaterialId(null)
                    viewModel.setCustomFuelSheetVisible(true, matId)
                }
            } else null,
            onExportCustomFluid = CustomFuelRegistry.getSpec(matId)?.let { spec ->
                { onExportCustomFluid(spec) }
            },
            onDismiss = { viewModel.inspectMaterialId(null) }
        )
    }

    if (state.showAutoPourSheet) {
        AutoPourMixSheet(
            draft = state.autoPourDraft,
            onDraftChange = viewModel::updateAutoPourDraft,
            onResetDraft = viewModel::resetAutoPourDraft,
            onStartAutoPour = { items, pre -> viewModel.startAutoPourMix(items, pre) },
            onDismiss = { viewModel.setAutoPourSheetVisible(false) }
        )
    }

    if (state.showAutoPowderMixSheet) {
        AutoPowderMixSheet(
            draft = state.powderMixDraft,
            recipes = state.powderRecipes,
            onDraftChange = viewModel::updatePowderMixDraft,
            onResetDraft = viewModel::resetPowderMixDraft,
            onStartAutoPowderMix = { name, entries, mode ->
                viewModel.startAutoPowderMix(
                    mixName = name,
                    entries = entries,
                    autoCraftOnMix = mode == PowderDispenseMode.CRAFT,
                    dispenseMode = mode
                )
            },
            onSaveCustomPowderRecipe = viewModel::saveCustomPowderRecipe,
            onDeleteCustomPowderRecipe = viewModel::deleteCustomPowderRecipe,
            onExportCustomPowder = onExportCustomPowder,
            onImportCustomItem = onImportCustomItem,
            onDismiss = { viewModel.setAutoPowderMixSheetVisible(false) }
        )
    }

    if (state.showCustomFuelSheet) {
        CustomFuelDesignerSheet(
            draft = state.customFuelDraft,
            specs = state.customFuelSpecs,
            onDraftChange = viewModel::updateCustomFuelDraft,
            onResetDraft = viewModel::resetCustomFuelDraft,
            onSaveCustomFuel = viewModel::saveCustomFuel,
            onDeleteCustomFuel = viewModel::deleteCustomFuel,
            onResetLegacySlots = viewModel::resetLegacyCustomFuels,
            onExportCustomFuel = onExportCustomFluid,
            onImportCustomItem = onImportCustomItem,
            onDismiss = { viewModel.setCustomFuelSheetVisible(false) }
        )
    }

    if (state.showScriptSheet) {
        FluidesScriptSheet(
            scriptText = state.scriptDraftText,
            savedScripts = state.savedScripts,
            onScriptTextChange = viewModel::updateScriptDraftText,
            onRunScript = viewModel::runFluidesScript,
            onSaveScript = viewModel::saveCurrentScript,
            onDeleteSavedScript = viewModel::deleteSavedScript,
            onResetScript = viewModel::resetScriptDraftText,
            onDismiss = { viewModel.setScriptSheetVisible(false) }
        )
    }

    if (state.showConcreteColorDialog) {
        ConcreteColorDialog(
            onSaveColor = viewModel::updateConcreteColor,
            onResetDefault = viewModel::resetConcreteColor,
            onDismiss = { viewModel.setConcreteColorDialogVisible(false) }
        )
    }

    if (state.showExploderConfigDialog) {
        ExploderConfigDialog(
            onSaveConfig = viewModel::updateExploderConfig,
            onDismiss = { viewModel.setExploderConfigDialogVisible(false) }
        )
    }

    if (state.showBatteryConfigDialog) {
        BatteryConfigDialog(
            initialVoltage = state.batteryVoltage,
            initialAmps = state.batteryAmps,
            initialPolarityNormal = state.batteryPolarityNormal,
            onApply = viewModel::updateBatteryConfig,
            onPlaceBatteryPack = viewModel::stampBatteryPackAtCenter,
            onDismiss = { viewModel.setBatteryConfigDialogVisible(false) }
        )
    }

    if (state.showCustomDynamiteSheet) {
        CustomDynamiteSheet(
            specs = state.dynamiteSpecs,
            activeSpecId = state.activeDynamiteSpecId,
            onSelectSpec = viewModel::selectDynamiteSpec,
            onSaveAndHoldSpec = viewModel::saveCustomDynamiteSpec,
            onDeleteSpec = viewModel::deleteCustomDynamiteSpec,
            onSpawnActiveInHand = viewModel::spawnActiveDynamiteInHand,
            onDismiss = { viewModel.setCustomDynamiteSheetVisible(false) }
        )
    }
}

@Composable
private fun QuickFireAndEssentialsStrip(
    selectedMaterialId: Byte,
    toolMode: ToolMode,
    onSelectMaterialId: (Byte) -> Unit,
    modifier: Modifier = Modifier
) {
    val quickItems = remember {
        listOf(
            Triple(MaterialType.FIRE.id, "Fire", Color(0xFFF97316)),
            Triple(MaterialType.BLUE_FLAME.id, "Blue Fire", Color(0xFF38BDF8)),
            Triple(MaterialType.SPARK.id, "Spark", Color(0xFFFACC15)),
            Triple(MaterialType.WATER.id, "Water", Color(0xFF60A5FA)),
            Triple(MaterialType.SAND.id, "Sand", Color(0xFFFDE68A)),
            Triple(MaterialType.BATTERY_POS.id, "+ Pole", Color(0xFFEF4444)),
            Triple(MaterialType.BATTERY_NEG.id, "− Pole", Color(0xFF3B82F6)),
            Triple(MaterialType.WIRE.id, "Wire", Color(0xFFF59E0B)),
            Triple(MaterialType.LEAD.id, "Lead", Color(0xFF94A3B8)),
            Triple(MaterialType.DYNAMITE.id, "Dynamite", Color(0xFFFB7185)),
            Triple(MaterialType.T_REX.id, "T-Rex", Color(0xFF4ADE80)),
            Triple(MaterialType.CHICKEN.id, "Chicken", Color(0xFFF8FAFC)),
            Triple(MaterialType.HYDROCHLORIC_ACID.id, "Acid", Color(0xFFA3E635))
        )
    }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items(quickItems, key = { "shortcut_${it.first}" }) { (id, label, accent) ->
            val selected = selectedMaterialId == id && toolMode == ToolMode.PEN
            val isFlame = id == MaterialType.FIRE.id || id == MaterialType.BLUE_FLAME.id
            Surface(
                color = if (selected) accent.copy(alpha = 0.28f) else Color(0xFF171E2B),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(
                        width = if (selected) 1.5.dp else 0.8.dp,
                        color = if (selected) accent else Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelectMaterialId(id) }
                    .testTag("quick_shortcut_${label.lowercase().replace(' ', '_')}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 10.dp)
                ) {
                    when {
                        isFlame -> Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        id == MaterialType.SPARK.id -> Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        isMachineMaterialId(id) -> MachineIconBadge(materialId = id, size = 18.dp)
                        else -> Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(accent)
                        )
                    }
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) Color.White else Color(0xFFE2E8F0),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickMaterialStrip(
    selectedMaterialId: Byte,
    selectedCategory: MaterialCategory?,
    toolMode: ToolMode,
    customFuelSpecs: List<CustomFuelSpec>,
    customFuelsVersion: Int,
    blockConfigsVersion: Int,
    categoryOptions: List<Pair<MaterialCategory?, String>>,
    rootCoordsProvider: () -> LayoutCoordinates?,
    onOpenCategoryMenu: (Rect?) -> Unit,
    onSelectMaterialId: (Byte) -> Unit,
    onOpenAllMaterials: () -> Unit,
    modifier: Modifier = Modifier
) {
    var chipAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    val staticBeforeCustom = remember {
        listOf(
            // Instant everyday essentials first for one-tap sandbox flow
            MaterialType.WATER,
            MaterialType.SAND,
            MaterialType.BRICK,
            MaterialType.FIRE,
            MaterialType.KEROSENE,
            MaterialType.LAVA,
            // Thermal & Flame Elements
            MaterialType.BLUE_FLAME,
            MaterialType.CHEMICAL_FLAME,
            MaterialType.SPARK,
            MaterialType.TORCH,
            // Chemical & Radioactive Elements
            MaterialType.URANIUM,
            MaterialType.PLUTONIUM,
            MaterialType.RADIUM,
            MaterialType.TIN,
            MaterialType.SODIUM,
            MaterialType.LITHIUM,
            MaterialType.PHOSPHORUS,
            // Base & Metal Powders
            MaterialType.ALUMINUM_DUST,
            MaterialType.MAGNESIUM_GRAIN,
            MaterialType.SULFUR_POWDER,
            MaterialType.CHARCOAL_DUST,
            MaterialType.COPPER_SALT,
            MaterialType.WOOD_DUST,
            MaterialType.COAL_DUST,
            MaterialType.ASH,
            MaterialType.IRON_FILINGS,
            MaterialType.TITANIUM_POWDER,
            MaterialType.STRONTIUM_SALT,
            MaterialType.CLAY,
            MaterialType.SALT,
            MaterialType.CHALK,
            MaterialType.SOIL,
            MaterialType.MUD,
            MaterialType.SNOW,
            // Reactive & Craft Powders
            MaterialType.BLAST_POWDER,
            MaterialType.SPARKLER_DUST,
            MaterialType.THERMITE,
            MaterialType.FLASH_POWDER,
            MaterialType.SMOKE_FLARE,
            MaterialType.CALCIUM_CARBIDE,
            MaterialType.CRIMSON_FLARE_DUST,
            MaterialType.WHITE_FOUNTAIN_DUST,
            MaterialType.DRAGON_BREATH_DUST,
            MaterialType.POLYACRYLIC,
            // Oxidisers
            MaterialType.OXIDISER_SALT,
            MaterialType.IRON_OXIDE,
            MaterialType.LOX,
            MaterialType.HYDROX,
            MaterialType.NITROMETHANE,
            // Corrosive Liquids
            MaterialType.NITRIC_ACID,
            MaterialType.SULFURIC_ACID,
            MaterialType.HYDROCHLORIC_ACID,
            MaterialType.CITRIC_ACID,
            MaterialType.PEROXIDE,
            // Fuels & Oils
            MaterialType.METHANOL,
            MaterialType.ETHANOL,
            MaterialType.PETROL,
            MaterialType.DIESEL,
            MaterialType.CRUDE_OIL,
            MaterialType.JET_FUEL,
            MaterialType.BIODIESEL,
            MaterialType.MOTOR_OIL,
            MaterialType.TURPENTINE,
            MaterialType.AVGAS,
            MaterialType.HYDRAZINE,
            MaterialType.NAPALM,
            MaterialType.LIQUID_PROPANE,
            MaterialType.LIQUID_METHANE,
            MaterialType.BUNKER_OIL,
            MaterialType.ACETONE,
            MaterialType.MINERAL_OIL,
            MaterialType.TREE_SAP,
            // Coolants & Heavy Fluids
            MaterialType.LIQUID_NITROGEN,
            MaterialType.SUPERFLUID_HE,
            MaterialType.MERCURY,
            MaterialType.GLYCERIN,
            MaterialType.SILICONE_OIL,
            MaterialType.LIQUID_GALLIUM,
            MaterialType.HEAVY_BRINE,
            MaterialType.HONEY
        ).map { it.id }
    }
    val staticSolids = remember {
        listOf(
            // Walls & Solids
            MaterialType.CONCRETE,
            MaterialType.PLANK,
            MaterialType.EXPLODER,
            MaterialType.INDESTRUCTIBLE,
            MaterialType.BASALT,
            MaterialType.STEEL,
            MaterialType.GLASS,
            MaterialType.CERAMIC,
            MaterialType.COPPER_WALL,
            MaterialType.OBSIDIAN,
            MaterialType.ICE,
            MaterialType.LEAD,
            MaterialType.SOLID_ALUMINUM,
            MaterialType.SOLID_SODIUM,
            MaterialType.SOLID_POTASSIUM,
            MaterialType.SOLID_COAL,
            MaterialType.SOLID_TITANIUM,
            MaterialType.SOLID_GOLD,
            MaterialType.SOLID_GALLIUM,
            MaterialType.DRY_ICE,
            MaterialType.PARAFFIN_WAX,
            MaterialType.VULCANIZED_RUBBER
        ).map { it.id }
    }

    val staticMachines = remember {
        listOf(
            // Machines, Electricity & Creatures
            MaterialType.MIXER,
            MaterialType.BATTERY_POS,
            MaterialType.BATTERY_NEG,
            MaterialType.BATTERY,
            MaterialType.WIRE,
            MaterialType.SWITCH,
            MaterialType.DYNAMITE,
            MaterialType.T_REX,
            MaterialType.CHICKEN,
            MaterialType.CONVEYOR_R,
            MaterialType.CONVEYOR_L,
            MaterialType.VACUUM_FAN,
            MaterialType.CENTRIFUGE,
            MaterialType.SOLAR_CELL,
            MaterialType.MIXER_ROTOR,
            MaterialType.ARC_COIL,
            MaterialType.E_HEATER,
            MaterialType.CRYO_COOLER,
            MaterialType.TURBO_PUMP,
            MaterialType.GRINDER
        ).map { it.id }
    }

    val allOrderedIds = remember(customFuelSpecs, customFuelsVersion) {
        staticBeforeCustom + staticMachines + customFuelSpecs.map { it.slotId } + staticSolids
    }

    val quickList = remember(selectedCategory, allOrderedIds) {
        if (selectedCategory == null) allOrderedIds
        else allOrderedIds.filter { MaterialCatalog.category(it) == selectedCategory }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier.onGloballyPositioned { coords ->
                rootCoordsProvider()?.let { root ->
                    chipAnchorBounds = root.localBoundingBoxOf(coords, clipBounds = false)
                }
            }
        ) {
            val activeLabel = categoryOptions.firstOrNull { it.first == selectedCategory }?.second
                ?.substringBefore(" ") ?: "All"
            Surface(
                color = if (selectedCategory != null) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color(0xFF151C28)
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenCategoryMenu(chipAnchorBounds) }
                    .testTag("quick_category_filter_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp)
                ) {
                    Text(
                        text = activeLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selectedCategory != null) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            Color(0xFFE2E8F0)
                        },
                        maxLines = 1
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Filter category",
                        tint = if (selectedCategory != null) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            Color(0xFF94A3B8)
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Crisp readable material swatch tiles
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(quickList, key = { it.toInt() }) { id ->
                val isSelected = id == selectedMaterialId && (toolMode == ToolMode.PEN || toolMode == ToolMode.TAP)
                val labelText = remember(id, customFuelsVersion, blockConfigsVersion) {
                    val baseName = MaterialCatalog.displayName(id).substringBefore(" (")
                    val flameCode = MaterialCatalog.flameabilityCode(id)
                    if (flameCode != null) "$baseName $flameCode" else baseName
                }
                val swatchColor = remember(id, customFuelsVersion, blockConfigsVersion) {
                    Color(MaterialCatalog.baseColor(id))
                }
                val nameColor = remember(id, customFuelsVersion, blockConfigsVersion) {
                    MaterialCatalog.readableNameColor(id)
                }
                val isMachine = isMachineMaterialId(id)
                val accentColor = remember(id, customFuelsVersion, blockConfigsVersion) {
                    MaterialCatalog.composeAccentColor(id)
                }
                val enumMat = MaterialCatalog.enumOrNull(id)
                val tag = if (enumMat != null) "quick_mat_${enumMat.name.lowercase()}" else "quick_mat_custom_${id.toInt()}"

                Surface(
                    color = when {
                        isSelected -> swatchColor.copy(alpha = 0.28f)
                        isMachine -> Color(0xFF101C2E)
                        else -> Color(0xFF151C28)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            width = if (isSelected) 1.6.dp else if (isMachine) 1.dp else 0.75.dp,
                            color = when {
                                isSelected -> Color.White.copy(alpha = 0.92f)
                                isMachine -> accentColor.copy(alpha = 0.42f)
                                else -> Color.White.copy(alpha = 0.12f)
                            },
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectMaterialId(id) }
                        .testTag(tag)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        if (isMachine) {
                            MachineIconBadge(materialId = id, size = 22.dp)
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(swatchColor)
                                    .border(0.75.dp, Color.White.copy(alpha = 0.40f), RoundedCornerShape(4.dp))
                            )
                        }
                        Text(
                            text = labelText,
                            color = if (isSelected) Color.White else nameColor,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Surface(
            color = Color(0xFF1C2738),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .height(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenAllMaterials)
                .testTag("all_materials_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 11.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = "All materials",
                    tint = Color(0xFF93C5FD),
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = "All",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFE2E8F0),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun NativeToolPanel(
    state: FluidesUiState,
    onSelectTool: (ToolMode) -> Unit,
    onOpenPowderMix: () -> Unit,
    onCustomizeConcrete: () -> Unit,
    onConfigureExploder: () -> Unit,
    onConfigureBattery: () -> Unit,
    onOpenCustomDynamite: () -> Unit,
    onSelectBrushLevel: (Int) -> Unit,
    onInspectSelected: () -> Unit,
    onRequestClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        // Spacious Tool Bar + Contextual Action (Battery / Dynamite / Mix / Concrete / Exploder)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                val tools = listOf(
                    Triple(ToolMode.PEN, Icons.Rounded.Brush, "tool_pen_button"),
                    Triple(ToolMode.ERASER, Icons.Outlined.AutoFixHigh, "tool_eraser_button"),
                    Triple(ToolMode.PROBE, Icons.Rounded.Thermostat, "tool_probe_button"),
                    Triple(ToolMode.TAP, TapFaucetIcon, "tool_tap_button")
                )
                tools.forEachIndexed { index, (mode, icon, tag) ->
                    val isTap = mode == ToolMode.TAP
                    val tapYellow = Color(0xFFFACC15)
                    SegmentedButton(
                        selected = state.toolMode == mode,
                        onClick = { onSelectTool(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = tools.size),
                        colors = if (isTap) {
                            SegmentedButtonDefaults.colors(
                                activeContainerColor = Color(0xFF3B2E04),
                                activeContentColor = tapYellow,
                                inactiveContainerColor = Color(0xFF151C28)
                            )
                        } else {
                            SegmentedButtonDefaults.colors(
                                inactiveContainerColor = Color(0xFF151C28)
                            )
                        },
                        icon = {},
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(42.dp)
                            .testTag(tag)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = if (isTap) "Continuous Tap" else null,
                                tint = if (isTap) tapYellow else androidx.compose.material3.LocalContentColor.current,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = mode.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            if (state.toolMode == ToolMode.PEN &&
                (state.selectedMaterialId == MaterialType.BATTERY.id ||
                    state.selectedMaterialId == MaterialType.BATTERY_POS.id ||
                    state.selectedMaterialId == MaterialType.BATTERY_NEG.id)
            ) {
                Surface(
                    color = Color(0xFF064E3B),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0xFF34D399).copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onConfigureBattery)
                        .testTag("quick_battery_config_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryChargingFull,
                            contentDescription = "Battery settings",
                            tint = Color(0xFF6EE7B7),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${state.batteryVoltage.toInt()}V•${state.batteryAmps.toInt()}A",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            } else if (state.toolMode == ToolMode.PEN && state.selectedMaterialId == MaterialType.DYNAMITE.id) {
                Surface(
                    color = Color(0xFF7F1D1D),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0xFFF87171).copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenCustomDynamite)
                        .testTag("quick_custom_dynamite_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Custom bomb builder",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Build",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            } else if (state.selectedMaterialId == MaterialType.CONCRETE.id && state.toolMode == ToolMode.PEN) {
                val concreteSwatch = remember(state.blockConfigsVersion) {
                    Color(BlockConfigRegistry.concreteBaseColor)
                }
                FilterChip(
                    selected = true,
                    onClick = onCustomizeConcrete,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    trailingIcon = {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(concreteSwatch)
                                .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                        )
                    },
                    label = { Text("Color", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(42.dp)
                        .testTag("quick_concrete_color_button")
                )
            } else if (state.selectedMaterialId == MaterialType.EXPLODER.id && state.toolMode == ToolMode.PEN) {
                val power = remember(state.blockConfigsVersion) { BlockConfigRegistry.exploderPower }
                val sens = remember(state.blockConfigsVersion) { BlockConfigRegistry.exploderSensitivity }
                FilterChip(
                    selected = true,
                    onClick = onConfigureExploder,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("$power/$sens", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF7F1D1D),
                        selectedLabelColor = Color(0xFFFCA5A5),
                        selectedLeadingIconColor = Color(0xFFFCA5A5)
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(42.dp)
                        .testTag("quick_exploder_config_button")
                )
            } else if (state.toolMode == ToolMode.PEN && isMachineMaterialId(state.selectedMaterialId)) {
                val machineHint = when (state.selectedMaterialId) {
                    MaterialType.MIXER.id -> "2px Aim"
                    MaterialType.SWITCH.id -> "Tap Flip"
                    MaterialType.SOLAR_CELL.id -> "PV Cell"
                    MaterialType.T_REX.id -> "Hunt"
                    MaterialType.CHICKEN.id -> "Spawn"
                    else -> MaterialCatalog.formula(state.selectedMaterialId)
                }
                val accent = MaterialCatalog.composeAccentColor(state.selectedMaterialId)
                Surface(
                    color = Color(0xFF0E1B2E),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, accent.copy(alpha = 0.50f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onInspectSelected)
                        .testTag("quick_machine_badge_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 9.dp)
                    ) {
                        MachineIconBadge(materialId = state.selectedMaterialId, size = 18.dp)
                        Text(
                            text = machineHint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFE0F2FE),
                            maxLines = 1
                        )
                    }
                }
            }

            Surface(
                color = Color(0xFF1C2738),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenPowderMix)
                    .testTag("auto_powder_mix_shortcut_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Grain,
                        contentDescription = "Auto powder mix",
                        tint = Color(0xFFA5B4FC),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Mix",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE2E8F0),
                        maxLines = 1
                    )
                }
            }
        }

        val brushVolumeLabel = remember(state.brushLevel) {
            BrushSizeScale.formatBrushVolume(BrushSizeScale.volumeMlForLevel(state.brushLevel))
        }

        // Spacious Brush Size row + Info + Clear
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                color = Color(0xFF151C28),
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.testTag("brush_level_badge")
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${state.brushLevel}/${BrushSizeScale.MAX_LEVEL}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1
                    )
                    Text(
                        text = brushVolumeLabel,
                        fontSize = 10.5.sp,
                        color = Color(0xFF94A3B8),
                        maxLines = 1
                    )
                }
            }

            Slider(
                value = state.brushLevel.toFloat(),
                onValueChange = { raw ->
                    onSelectBrushLevel(raw.roundToInt())
                },
                valueRange = BrushSizeScale.MIN_LEVEL.toFloat()..BrushSizeScale.MAX_LEVEL.toFloat(),
                steps = BrushSizeScale.MAX_LEVEL - BrushSizeScale.MIN_LEVEL - 1,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .testTag("brush_size_slider")
            )

            IconButton(
                onClick = onInspectSelected,
                modifier = Modifier.size(48.dp).testTag("inspect_selected_material_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "Material thermodynamic specs",
                    tint = Color(0xFFCBD5E1),
                    modifier = Modifier.size(21.dp)
                )
            }

            Surface(
                color = Color(0xFF2B1217),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0xFFF87171).copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onRequestClear)
                    .testTag("clear_page_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 11.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteSweep,
                        contentDescription = null,
                        tint = Color(0xFFFCA5A5),
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "Clear",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFCA5A5),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun InWindowAnchoredMenu(
    expanded: Boolean,
    anchorBounds: Rect?,
    alignEnd: Boolean,
    preferAbove: Boolean,
    fixedWidth: Dp? = null,
    maxWidth: Dp = 240.dp,
    maxHeight: Dp = 350.dp,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    BackHandler(enabled = expanded) {
        onDismissRequest()
    }
    AnimatedVisibility(
        visible = expanded,
        enter = fadeIn(animationSpec = tween(120)) + scaleIn(animationSpec = tween(120), initialScale = 0.94f),
        exit = fadeOut(animationSpec = tween(90))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { onDismissRequest() }
                }
        ) {
            val widthModifier = if (fixedWidth != null) {
                Modifier.width(fixedWidth)
            } else {
                Modifier.widthIn(min = 180.dp, max = maxWidth)
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                        val placeable = measurable.measure(looseConstraints)
                        val padPx = 8.dp.roundToPx()
                        val gapPx = 4.dp.roundToPx()
                        val bounds = anchorBounds
                        val maxX = (constraints.maxWidth - placeable.width - padPx).coerceAtLeast(padPx)
                        val desiredX = when {
                            bounds != null && alignEnd -> bounds.right.roundToInt() - placeable.width
                            bounds != null -> bounds.left.roundToInt()
                            alignEnd -> maxX
                            else -> padPx
                        }
                        val x = desiredX.coerceIn(padPx, maxX)
                        val maxY = (constraints.maxHeight - placeable.height - padPx).coerceAtLeast(padPx)
                        val desiredY = when {
                            bounds != null && preferAbove -> bounds.top.roundToInt() - placeable.height - gapPx
                            bounds != null -> bounds.bottom.roundToInt() + gapPx
                            preferAbove -> maxY
                            else -> padPx * 4
                        }
                        val y = desiredY.coerceIn(padPx, maxY)
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeRelative(x, y)
                        }
                    }
                    .then(widthModifier)
                    .heightIn(max = maxHeight)
                    .pointerInput(Unit) {
                        detectTapGestures { /* keep menu open when tapping non-item spacing */ }
                    }
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun WorkflowColoredMenuItem(
    label: String,
    icon: ImageVector,
    tintColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val bgTint = tintColor.copy(alpha = if (isDark) 0.08f else 0.16f)
    val borderTint = tintColor.copy(alpha = if (isDark) 0.16f else 0.26f)
    val iconColor = if (isDark) tintColor.copy(alpha = 0.92f) else lerp(tintColor, Color.Black, 0.48f)
    val labelColor = if (isDark) {
        lerp(MaterialTheme.colorScheme.onSurface, tintColor, 0.14f)
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        colors = MenuDefaults.itemColors(
            textColor = labelColor,
            leadingIconColor = iconColor
        ),
        modifier = modifier
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .clip(MaterialTheme.shapes.small)
            .background(bgTint)
            .border(0.5.dp, borderTint, MaterialTheme.shapes.small)
    )
}
