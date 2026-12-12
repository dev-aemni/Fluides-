package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.simulation.BrushSizeScale
import com.example.simulation.MaterialCategory
import com.example.simulation.MaterialType
import com.example.ui.components.AutoPourMixSheet
import com.example.ui.components.AutoPowderMixSheet
import com.example.ui.components.ClearPageWarningDialog
import com.example.ui.components.CreatePageDialog
import com.example.ui.components.CustomFuelDesignerSheet
import com.example.ui.components.DeletePageWarningDialog
import com.example.ui.components.EditPageDialog
import com.example.ui.components.MaterialPaletteSheet
import com.example.ui.components.MaterialSpecsDialog
import com.example.ui.components.PagesManagerSheet
import com.example.ui.components.SimulationCanvas
import com.example.ui.components.formatFluidVolume
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FluidesScreen(
    viewModel: FluidesViewModel,
    onOpenHelp: () -> Unit = {},
    onCopyHelpContext: () -> Unit = {},
    onExportActiveFluds: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var showSpeedMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    val hasAnyModalOpen = state.showClearWarning ||
        state.showPagesSheet ||
        state.showMaterialSheet ||
        state.showCreatePageDialog ||
        state.pageBeingEdited != null ||
        state.pagePendingDelete != null ||
        state.inspectMaterial != null ||
        state.showAutoPourSheet ||
        state.showAutoPowderMixSheet ||
        state.showCustomFuelSheet ||
        state.showHelpSheet ||
        showSpeedMenu ||
        showOverflowMenu

    BackHandler(enabled = !hasAnyModalOpen) {
        viewModel.returnToHomeMenu()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.saveActivePage(showToast = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    Scaffold(
        containerColor = Color.Black,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.returnToHomeMenu() },
                        modifier = Modifier.testTag("sandbox_home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Home,
                            contentDescription = "Main Menu"
                        )
                    }
                },
                title = {
                    Column(
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable { viewModel.setPagesSheetVisible(true) }
                            .testTag("active_page_header")
                    ) {
                        Text(
                            text = state.activePage?.name ?: "Fluides",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val avgDisplay = if (state.avgTempC.isFinite()) state.avgTempC.roundToInt() else 22
                        val totalVolumeDisplay = formatFluidVolume(state.totalFluidMl)
                        Text(
                            text = "$totalVolumeDisplay • ${avgDisplay}°C",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    // Single compact Speed button: tap toggles 1x/2x, long-press opens 0.5x..4x menu!
                    Box {
                        val speedLabel = if (state.speedMultiplier == 0.5f) {
                            "0.5x"
                        } else {
                            "${state.speedMultiplier.toInt()}x"
                        }
                        Surface(
                            color = if (state.speedMultiplier != 1.0f) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .height(36.dp)
                                .clip(MaterialTheme.shapes.small)
                                .combinedClickable(
                                    onClick = { viewModel.toggleSpeedQuick() },
                                    onLongClick = { showSpeedMenu = true }
                                )
                                .testTag("speed_button")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = speedLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (state.speedMultiplier != 1.0f) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showSpeedMenu,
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
                                    text = { Text(label) },
                                    trailingIcon = {
                                        if (state.speedMultiplier == speedVal) {
                                            Icon(Icons.Rounded.Check, contentDescription = null)
                                        }
                                    },
                                    onClick = {
                                        viewModel.setSpeedMultiplier(speedVal)
                                        showSpeedMenu = false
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
                            contentDescription = if (state.isRunning) "Pause" else "Play"
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("top_overflow_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More lab options"
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            if (!state.isRunning) {
                                DropdownMenuItem(
                                    text = { Text("Step 1 Frame") },
                                    leadingIcon = { Icon(Icons.Rounded.SkipNext, contentDescription = null) },
                                    onClick = {
                                        viewModel.stepOnce()
                                        showOverflowMenu = false
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Auto-Pour Fluids (mL)") },
                                leadingIcon = { Icon(Icons.Rounded.Science, contentDescription = null) },
                                onClick = {
                                    viewModel.setAutoPourSheetVisible(true)
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Auto Powder Mix (Recipes)") },
                                leadingIcon = { Icon(Icons.Rounded.Grain, contentDescription = null) },
                                onClick = {
                                    viewModel.setAutoPowderMixSheetVisible(true)
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Custom Fuel Designer") },
                                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                onClick = {
                                    viewModel.setCustomFuelSheetVisible(true)
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (state.thermalVision) "IR Thermal: ON" else "IR Thermal: OFF") },
                                leadingIcon = { Icon(Icons.Rounded.Thermostat, contentDescription = null) },
                                onClick = {
                                    viewModel.toggleThermalVision()
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (state.tiltGravityEnabled) "Phone Tilt Gravity: ON" else "Phone Tilt Gravity: OFF") },
                                leadingIcon = { Icon(Icons.Rounded.ScreenRotation, contentDescription = null) },
                                onClick = {
                                    viewModel.toggleTiltGravity()
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Save Page") },
                                leadingIcon = { Icon(Icons.Outlined.Save, contentDescription = null) },
                                onClick = {
                                    viewModel.saveActivePage(showToast = true)
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rename / Edit Page") },
                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                onClick = {
                                    state.activePage?.let { viewModel.startEditingPage(it) }
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Pages Manager") },
                                leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
                                onClick = {
                                    viewModel.setPagesSheetVisible(true)
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Export .fluds") },
                                leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
                                onClick = {
                                    onExportActiveFluds()
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Help & AI Guide") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null) },
                                onClick = {
                                    onOpenHelp()
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy Help Context") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    onCopyHelpContext()
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Main Menu") },
                                leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                                onClick = {
                                    viewModel.returnToHomeMenu()
                                    showOverflowMenu = false
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.Black)
        ) {
            val isWide = maxWidth >= 720.dp

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(Color.Black)
                    ) {
                        SimulationCanvas(
                            bitmap = viewModel.renderBitmap,
                            frameTick = state.frameTick,
                            toolMode = state.toolMode,
                            brushRadius = state.brushRadius,
                            brushRadiusCells = state.brushRadiusCells,
                            selectedMaterial = state.selectedMaterial,
                            thermalVision = state.thermalVision,
                            probeSample = state.probeSample,
                            activePourMl = state.activePourMl,
                            activePourMaterial = state.activePourMaterial,
                            onStroke = viewModel::onCanvasStroke,
                            onDismissProbe = viewModel::dismissProbe,
                            autoPourStatusText = state.autoPourStatusText,
                            onStopAutoPour = viewModel::stopAutoPourMix,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .width(340.dp)
                            .fillMaxHeight()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            QuickMaterialStrip(
                                selectedMaterial = state.selectedMaterial,
                                selectedCategory = state.selectedQuickCategory,
                                toolMode = state.toolMode,
                                customFuelsVersion = state.customFuelsVersion,
                                onSelectCategory = viewModel::selectQuickCategory,
                                onSelectMaterial = viewModel::selectMaterial,
                                onOpenAllMaterials = { viewModel.setMaterialSheetVisible(true) }
                            )
                            NativeToolPanel(
                                state = state,
                                onSelectTool = viewModel::setToolMode,
                                onQuickFlame = { viewModel.selectMaterial(MaterialType.FIRE) },
                                onOpenPowderMix = { viewModel.setAutoPowderMixSheetVisible(true) },
                                onSelectBrushLevel = viewModel::setBrushLevel,
                                onInspectSelected = { viewModel.inspectMaterialInfo(state.selectedMaterial) },
                                onRequestClear = viewModel::requestClearPage
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    // Full-screen simulation space!
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(Color.Black)
                    ) {
                        SimulationCanvas(
                            bitmap = viewModel.renderBitmap,
                            frameTick = state.frameTick,
                            toolMode = state.toolMode,
                            brushRadius = state.brushRadius,
                            brushRadiusCells = state.brushRadiusCells,
                            selectedMaterial = state.selectedMaterial,
                            thermalVision = state.thermalVision,
                            probeSample = state.probeSample,
                            activePourMl = state.activePourMl,
                            activePourMaterial = state.activePourMaterial,
                            onStroke = viewModel::onCanvasStroke,
                            onDismissProbe = viewModel::dismissProbe,
                            autoPourStatusText = state.autoPourStatusText,
                            onStopAutoPour = viewModel::stopAutoPourMix,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Compact native M3 bottom control dock
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            QuickMaterialStrip(
                                selectedMaterial = state.selectedMaterial,
                                selectedCategory = state.selectedQuickCategory,
                                toolMode = state.toolMode,
                                customFuelsVersion = state.customFuelsVersion,
                                onSelectCategory = viewModel::selectQuickCategory,
                                onSelectMaterial = viewModel::selectMaterial,
                                onOpenAllMaterials = { viewModel.setMaterialSheetVisible(true) }
                            )
                            NativeToolPanel(
                                state = state,
                                onSelectTool = viewModel::setToolMode,
                                onQuickFlame = { viewModel.selectMaterial(MaterialType.FIRE) },
                                onOpenPowderMix = { viewModel.setAutoPowderMixSheetVisible(true) },
                                onSelectBrushLevel = viewModel::setBrushLevel,
                                onInspectSelected = { viewModel.inspectMaterialInfo(state.selectedMaterial) },
                                onRequestClear = viewModel::requestClearPage
                            )
                        }
                    }
                }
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
            selectedMaterial = state.selectedMaterial,
            onSelectMaterial = viewModel::selectMaterial,
            onInspectMaterial = { viewModel.inspectMaterialInfo(it) },
            onDismiss = { viewModel.setMaterialSheetVisible(false) }
        )
    }

    if (state.showCreatePageDialog) {
        CreatePageDialog(
            onCreate = viewModel::createNewPage,
            onDismiss = { viewModel.setCreatePageDialogVisible(false) }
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

    state.inspectMaterial?.let { mat ->
        MaterialSpecsDialog(
            material = mat,
            onSelectToPen = {
                viewModel.selectMaterial(mat)
                viewModel.inspectMaterialInfo(null)
            },
            onDismiss = { viewModel.inspectMaterialInfo(null) }
        )
    }

    if (state.showAutoPourSheet) {
        AutoPourMixSheet(
            onStartAutoPour = viewModel::startAutoPourMix,
            onDismiss = { viewModel.setAutoPourSheetVisible(false) }
        )
    }

    if (state.showAutoPowderMixSheet) {
        AutoPowderMixSheet(
            onStartAutoPowderMix = viewModel::startAutoPowderMix,
            onDismiss = { viewModel.setAutoPowderMixSheetVisible(false) }
        )
    }

    if (state.showCustomFuelSheet) {
        CustomFuelDesignerSheet(
            onSaveCustomFuel = viewModel::saveCustomFuel,
            onDismiss = { viewModel.setCustomFuelSheetVisible(false) }
        )
    }
}

@Composable
private fun QuickMaterialStrip(
    selectedMaterial: MaterialType,
    selectedCategory: MaterialCategory?,
    toolMode: ToolMode,
    customFuelsVersion: Int,
    onSelectCategory: (MaterialCategory?) -> Unit,
    onSelectMaterial: (MaterialType) -> Unit,
    onOpenAllMaterials: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCategoryMenu by remember { mutableStateOf(false) }
    val allOrdered = remember {
        listOf(
            // Thermal & Flame Elements
            MaterialType.FIRE,
            MaterialType.BLUE_FLAME,
            MaterialType.CHEMICAL_FLAME,
            MaterialType.SPARK,
            MaterialType.TORCH,
            MaterialType.LAVA,
            // Chemical & Radioactive Elements
            MaterialType.URANIUM,
            MaterialType.PLUTONIUM,
            MaterialType.RADIUM,
            MaterialType.TIN,
            MaterialType.SODIUM,
            MaterialType.LITHIUM,
            MaterialType.PHOSPHORUS,
            MaterialType.LEAD,
            // Base & Metal Powders
            MaterialType.SAND,
            MaterialType.ALUMINUM_DUST,
            MaterialType.MAGNESIUM_GRAIN,
            MaterialType.SULFUR_POWDER,
            MaterialType.CHARCOAL_DUST,
            MaterialType.COPPER_SALT,
            MaterialType.WOOD_DUST,
            MaterialType.COAL_DUST,
            MaterialType.ASH,
            // Reactive & Craft Powders
            MaterialType.BLAST_POWDER,
            MaterialType.SPARKLER_DUST,
            MaterialType.THERMITE,
            MaterialType.FLASH_POWDER,
            MaterialType.SMOKE_FLARE,
            // Oxidisers
            MaterialType.OXIDISER_SALT,
            MaterialType.IRON_OXIDE,
            MaterialType.LOX,
            MaterialType.HYDROX,
            MaterialType.PEROXIDE,
            MaterialType.NITROMETHANE,
            MaterialType.NITRIC_ACID,
            // Fuels & Oils
            MaterialType.KEROSENE,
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
            // Coolants & Heavy Fluids
            MaterialType.WATER,
            MaterialType.LIQUID_NITROGEN,
            MaterialType.SUPERFLUID_HE,
            MaterialType.MERCURY,
            MaterialType.GLYCERIN,
            // Custom Fuels
            MaterialType.CUSTOM_FUEL_1,
            MaterialType.CUSTOM_FUEL_2,
            MaterialType.CUSTOM_FUEL_3,
            MaterialType.CUSTOM_FUEL_4,
            // Walls & Solids
            MaterialType.BASALT,
            MaterialType.STEEL,
            MaterialType.GLASS,
            MaterialType.ICE
        )
    }

    val quickList = remember(selectedCategory) {
        if (selectedCategory == null) allOrdered
        else allOrdered.filter { it.category == selectedCategory }
    }

    val categoryOptions = remember {
        listOf<Pair<MaterialCategory?, String>>(
            null to "All Lists",
            MaterialCategory.ELEMENTS to "Elements & Nuclear",
            MaterialCategory.POWDERS_BASE to "Base Powders",
            MaterialCategory.POWDERS_REACTIVE to "Craft Powders",
            MaterialCategory.FUELS to "Fuels & Oils",
            MaterialCategory.OXIDISERS to "Oxidisers",
            MaterialCategory.COOLANTS to "Coolants",
            MaterialCategory.THERMAL to "Fire & Sparks",
            MaterialCategory.SOLIDS to "Solids",
            MaterialCategory.CUSTOM_FUELS to "Custom Fuels"
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Box {
            val activeLabel = categoryOptions.firstOrNull { it.first == selectedCategory }?.second ?: "All"
            FilterChip(
                selected = selectedCategory != null,
                onClick = { showCategoryMenu = true },
                label = { Text(activeLabel, maxLines = 1) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Filter category",
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.testTag("quick_category_filter_button")
            )
            DropdownMenu(
                expanded = showCategoryMenu,
                onDismissRequest = { showCategoryMenu = false }
            ) {
                categoryOptions.forEach { (cat, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        trailingIcon = {
                            if (selectedCategory == cat) {
                                Icon(Icons.Rounded.Check, contentDescription = null)
                            }
                        },
                        onClick = {
                            onSelectCategory(cat)
                            showCategoryMenu = false
                        }
                    )
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(quickList, key = { it.name }) { mat ->
                val isSelected = mat == selectedMaterial && toolMode == ToolMode.PEN
                val labelText = remember(mat, customFuelsVersion) {
                    val baseName = mat.effectiveDisplayName().substringBefore(" (")
                    val flameCode = mat.effectiveFlameabilityCode()
                    if (flameCode != null) "$baseName $flameCode" else baseName
                }
                val swatchColor = remember(mat, customFuelsVersion) {
                    mat.composeBaseColor
                }
                val nameColor = remember(mat, customFuelsVersion) {
                    mat.composeReadableNameColor
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectMaterial(mat) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = nameColor.copy(alpha = 0.22f),
                        selectedLabelColor = nameColor,
                        labelColor = nameColor
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        selectedBorderColor = nameColor.copy(alpha = 0.72f)
                    ),
                    label = {
                        Text(
                            text = labelText,
                            color = nameColor,
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        )
                    },
                    modifier = Modifier.testTag("quick_mat_${mat.name.lowercase()}")
                )
            }
        }

        FilledTonalButton(
            onClick = onOpenAllMaterials,
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier
                .height(40.dp)
                .testTag("all_materials_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Layers,
                contentDescription = "All materials",
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text("All")
        }
    }
}

@Composable
private fun NativeToolPanel(
    state: FluidesUiState,
    onSelectTool: (ToolMode) -> Unit,
    onQuickFlame: () -> Unit,
    onOpenPowderMix: () -> Unit,
    onSelectBrushLevel: (Int) -> Unit,
    onInspectSelected: () -> Unit,
    onRequestClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                val tools = listOf(
                    Triple(ToolMode.PEN, Icons.Rounded.Brush, "tool_pen_button"),
                    Triple(ToolMode.ERASER, Icons.Outlined.AutoFixHigh, "tool_eraser_button"),
                    Triple(ToolMode.PROBE, Icons.Rounded.Thermostat, "tool_probe_button")
                )
                tools.forEachIndexed { index, (mode, icon, tag) ->
                    SegmentedButton(
                        selected = state.toolMode == mode,
                        onClick = { onSelectTool(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = tools.size),
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag(tag)
                    ) {
                        Text(mode.label, maxLines = 1)
                    }
                }
            }

            // Dedicated 1-tap Auto Powder Mix tool button!
            FilledTonalIconButton(
                onClick = onOpenPowderMix,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("auto_powder_mix_shortcut_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Grain,
                    contentDescription = "Auto Powder Mix"
                )
            }

            // Dedicated 1-tap Flame shortcut right in the tool dock!
            val flameActive = state.selectedMaterial == MaterialType.FIRE && state.toolMode == ToolMode.PEN
            FilledTonalIconButton(
                onClick = onQuickFlame,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (flameActive) {
                        Color(0xFFEA580C)
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (flameActive) {
                        Color.White
                    } else {
                        Color(0xFFF97316)
                    }
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("quick_flame_shortcut_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = "Quick Flame Shortcut"
                )
            }
        }

        val brushVolumeLabel = remember(state.brushLevel) {
            BrushSizeScale.formatBrushVolume(BrushSizeScale.volumeMlForLevel(state.brushLevel))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Brush Size",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testTag("brush_level_badge")
                ) {
                    Text(
                        text = "${state.brushLevel}/${BrushSizeScale.MAX_LEVEL} • $brushVolumeLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onInspectSelected,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("inspect_selected_material_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Material thermodynamic specs"
                    )
                }

                OutlinedButton(
                    onClick = onRequestClear,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("clear_page_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteSweep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Clear",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Discrete 50-level stepped Brush Size slider (250 mL to 50L)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "250 mL",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = state.brushLevel.toFloat(),
                onValueChange = { raw ->
                    onSelectBrushLevel(raw.roundToInt())
                },
                valueRange = BrushSizeScale.MIN_LEVEL.toFloat()..BrushSizeScale.MAX_LEVEL.toFloat(),
                steps = BrushSizeScale.MAX_LEVEL - BrushSizeScale.MIN_LEVEL - 1,
                modifier = Modifier
                    .weight(1f)
                    .testTag("brush_size_slider")
            )
            Text(
                text = "50L",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
