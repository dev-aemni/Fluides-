package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.BackupCodec
import com.example.data.SimulationPageEntity
import com.example.simulation.AppReleaseInfo
import com.example.simulation.CustomFuelSpec
import com.example.simulation.HelpContextProvider
import com.example.simulation.PowderRecipe
import com.example.ui.FluidesScreen
import com.example.ui.FluidesViewModel
import com.example.ui.WelcomeHomeScreen
import com.example.ui.components.CreatePageDialog
import com.example.ui.components.DeletePageWarningDialog
import com.example.ui.components.EditPageDialog
import com.example.ui.components.HelpGuideSheet
import com.example.ui.components.MainMenuSettingsDialog
import com.example.ui.theme.FluidesTheme
import com.example.ui.theme.FluidesWelcomeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: FluidesViewModel = viewModel()
            FluidesAppRoot(vm)
        }
    }
}

@Composable
private fun FluidesAppRoot(viewModel: FluidesViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.persistLiveSessionAsync()
                Lifecycle.Event.ON_STOP -> viewModel.persistLiveSessionSync()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var pendingExportPage by remember { mutableStateOf<SimulationPageEntity?>(null) }
    var pendingExportCustomFluid by remember { mutableStateOf<CustomFuelSpec?>(null) }
    var pendingExportCustomPowder by remember { mutableStateOf<PowderRecipe?>(null) }

    val exportFludsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val page = pendingExportPage
        pendingExportPage = null
        if (uri != null && page != null) {
            viewModel.exportProjectFluds(page, uri, context.contentResolver)
        }
    }

    val exportCustomFluidLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val spec = pendingExportCustomFluid
        pendingExportCustomFluid = null
        if (uri != null && spec != null) {
            viewModel.exportSingleCustomFluid(spec, uri, context.contentResolver)
        }
    }

    val exportCustomPowderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val recipe = pendingExportCustomPowder
        pendingExportCustomPowder = null
        if (uri != null && recipe != null) {
            viewModel.exportSingleCustomPowder(recipe, uri, context.contentResolver)
        }
    }

    val exportFullMetadataLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.exportFullAppMetadata(uri, context.contentResolver)
        }
    }

    val importFludsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importProjectFluds(uri, context.contentResolver, openImmediately = true)
        }
    }

    val importBackupOrItemLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupOrItem(uri, context.contentResolver, openProjectIfSingle = false)
        }
    }

    fun copyHelpContext() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText("Fluides Help Context", HelpContextProvider.FULL_HELP_CONTEXT)
        )
        viewModel.notifyHelpContextCopied()
    }

    fun launchExportFluds(page: SimulationPageEntity) {
        pendingExportPage = page
        val safeName = BackupCodec.safeFilenamePart(page.name, "fluides_project")
        exportFludsLauncher.launch("$safeName.fluds")
    }

    fun launchExportCustomFluid(spec: CustomFuelSpec) {
        pendingExportCustomFluid = spec
        val safeName = BackupCodec.safeFilenamePart(spec.name, "custom_fluid")
        exportCustomFluidLauncher.launch("$safeName.fludsfuel")
    }

    fun launchExportCustomPowder(recipe: PowderRecipe) {
        pendingExportCustomPowder = recipe
        val safeName = BackupCodec.safeFilenamePart(recipe.name, "custom_powder")
        exportCustomPowderLauncher.launch("$safeName.fludspowder")
    }

    fun launchExportFullMetadata() {
        val safeVer = BackupCodec.safeFilenamePart(AppReleaseInfo.appVersionName, "2.0.0")
        exportFullMetadataLauncher.launch("fluides_backup_v$safeVer.fludsbackup")
    }

    if (state.showHomeMenu) {
        FluidesWelcomeTheme {
            WelcomeHomeScreen(
                activePage = state.activePage,
                pages = pages,
                statusBanner = state.statusBanner,
                onClearStatusBanner = viewModel::clearStatusBanner,
                onStartClick = viewModel::startFromHome,
                onOpenProject = viewModel::openProjectFromHome,
                onCreateNewProject = { viewModel.setCreatePageDialogVisible(true) },
                onImportFludsClick = { importFludsLauncher.launch(arrayOf("*/*")) },
                onExportFludsClick = ::launchExportFluds,
                onEditProjectClick = viewModel::startEditingPage,
                onDeleteProjectClick = viewModel::requestDeletePage,
                onHelpClick = { viewModel.setHelpSheetVisible(true) },
                onCopyHelpContextClick = ::copyHelpContext,
                onSettingsClick = { viewModel.setHomeSettingsDialogVisible(true) }
            )

            if (state.showHomeSettingsDialog) {
                MainMenuSettingsDialog(
                    savedProjectsCount = pages.size,
                    customFluidsCount = state.customFuelSpecs.count { it.isCustomized },
                    customPowdersCount = state.powderRecipes.count { it.isCustom },
                    savedScriptsCount = state.savedScripts.size,
                    alkaliVaporSensitivityEnabled = state.alkaliVaporSensitivityEnabled,
                    onToggleAlkaliVaporSensitivity = viewModel::toggleAlkaliVaporSensitivity,
                    canvasSizeScale = state.canvasSizeScale,
                    onSelectCanvasSizeScale = viewModel::setCanvasSizeScale,
                    onExportAppMetadata = ::launchExportFullMetadata,
                    onImportAppMetadata = { importBackupOrItemLauncher.launch(arrayOf("*/*")) },
                    onDismiss = { viewModel.setHomeSettingsDialogVisible(false) }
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

            if (state.showHelpSheet) {
                HelpGuideSheet(
                    onCopyHelpContext = ::copyHelpContext,
                    onDismiss = { viewModel.setHelpSheetVisible(false) }
                )
            }
        }
    } else {
        FluidesTheme {
            FluidesScreen(
                viewModel = viewModel,
                onOpenHelp = { viewModel.setHelpSheetVisible(true) },
                onCopyHelpContext = ::copyHelpContext,
                onExportActiveFluds = {
                    state.activePage?.let(::launchExportFluds)
                },
                onExportCustomFluid = ::launchExportCustomFluid,
                onExportCustomPowder = ::launchExportCustomPowder,
                onImportCustomItem = { importBackupOrItemLauncher.launch(arrayOf("*/*")) },
                onOpenSettings = { viewModel.setHomeSettingsDialogVisible(true) }
            )

            if (state.showHomeSettingsDialog) {
                MainMenuSettingsDialog(
                    savedProjectsCount = pages.size,
                    customFluidsCount = state.customFuelSpecs.count { it.isCustomized },
                    customPowdersCount = state.powderRecipes.count { it.isCustom },
                    savedScriptsCount = state.savedScripts.size,
                    alkaliVaporSensitivityEnabled = state.alkaliVaporSensitivityEnabled,
                    onToggleAlkaliVaporSensitivity = viewModel::toggleAlkaliVaporSensitivity,
                    canvasSizeScale = state.canvasSizeScale,
                    onSelectCanvasSizeScale = viewModel::setCanvasSizeScale,
                    onExportAppMetadata = ::launchExportFullMetadata,
                    onImportAppMetadata = { importBackupOrItemLauncher.launch(arrayOf("*/*")) },
                    onDismiss = { viewModel.setHomeSettingsDialogVisible(false) }
                )
            }

            if (state.showHelpSheet) {
                HelpGuideSheet(
                    onCopyHelpContext = ::copyHelpContext,
                    onDismiss = { viewModel.setHelpSheetVisible(false) }
                )
            }
        }
    }
}
