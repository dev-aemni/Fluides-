package com.example.ui

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BackupCodec
import com.example.data.FluidesDatabase
import com.example.data.GridCodec
import com.example.data.LiveSessionSnapshot
import com.example.data.LiveSessionStore
import com.example.data.ParsedImportPayload
import com.example.data.PresetScenario
import com.example.data.SimulationPageEntity
import com.example.data.SimulationRepository
import com.example.simulation.AutoPourDraft
import com.example.simulation.AutoPourDraftEntry
import com.example.simulation.BlockConfigRegistry
import com.example.simulation.BrushSizeScale
import com.example.simulation.CanvasScaleSpec
import com.example.simulation.CanvasSizeScale
import com.example.simulation.CustomFuelDraft
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.FlameabilityMath
import com.example.simulation.FluidEngine
import com.example.simulation.FluidesScriptParser
import com.example.simulation.FluidesScriptSamples
import com.example.simulation.MaterialCatalog
import com.example.simulation.MaterialCategory
import com.example.simulation.MaterialType
import com.example.simulation.MiscibilityGroup
import com.example.simulation.MixerDraftsStore
import com.example.simulation.PhaseState
import com.example.simulation.PowderDispenseMode
import com.example.simulation.PowderMixDraft
import com.example.simulation.PowderRecipe
import com.example.simulation.PowderRecipeRegistry
import com.example.simulation.ProbeSample
import com.example.simulation.SavedFluidesScript
import com.example.simulation.ScriptAmountUnit
import com.example.simulation.ScriptBlockKind
import com.example.ui.components.AutoPourItem
import com.example.ui.components.SimulationGlBridge
import com.example.ui.components.formatFluidVolume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ToolMode(val label: String) {
    PEN("Pen"),
    ERASER("Eraser"),
    PROBE("Probe"),
    TAP("Tap")
}

private data class PendingCanvasStroke(
    val fromX: Int,
    val fromY: Int,
    val toX: Int,
    val toY: Int,
    val isNewStroke: Boolean,
    val brushLevel: Int,
    val materialId: Byte,
    val lastDispensableMaterialId: Byte,
    val toolMode: ToolMode
)

data class FluidesUiState(
    val activePage: SimulationPageEntity? = null,
    val selectedMaterial: MaterialType = MaterialType.KEROSENE,
    val selectedMaterialId: Byte = MaterialType.KEROSENE.id,
    val lastDispensableMaterial: MaterialType = MaterialType.WATER,
    val lastDispensableMaterialId: Byte = MaterialType.WATER.id,
    val toolMode: ToolMode = ToolMode.PEN,
    val brushLevel: Int = BrushSizeScale.DEFAULT_LEVEL,
    val brushRadiusCells: Float = BrushSizeScale.radiusCellsForLevel(BrushSizeScale.DEFAULT_LEVEL),
    val brushRadius: Int = BrushSizeScale.radiusCellsForLevel(BrushSizeScale.DEFAULT_LEVEL).roundToInt(),
    val isRunning: Boolean = true,
    val speedMultiplier: Float = 1.0f, // 0.5x, 1x, 2x, 3x, 4x
    val thermalVision: Boolean = false,
    val tiltGravityEnabled: Boolean = true,
    val ambientTempC: Float = 22f,
    val gravityScale: Float = 1.0f,
    val activeParticles: Int = 0,
    val totalFluidMl: Int = 0,
    val activePourPx: Int = 0,
    val activePourMl: Int = 0,
    val activePourMaterial: MaterialType? = null,
    val activePourMaterialId: Byte? = null,
    val avgTempC: Float = 22f,
    val maxTempC: Float = 22f,
    val probeSample: ProbeSample? = null,
    val frameTick: Long = 0L,
    val hasUnsavedChanges: Boolean = false,
    val statusBanner: String? = null,
    val showClearWarning: Boolean = false,
    val showPagesSheet: Boolean = false,
    val showMaterialSheet: Boolean = false,
    val showCreatePageDialog: Boolean = false,
    val showSaveAsDialog: Boolean = false,
    val pageBeingEdited: SimulationPageEntity? = null,
    val pagePendingDelete: SimulationPageEntity? = null,
    val inspectMaterial: MaterialType? = null,
    val inspectMaterialId: Byte? = null,
    val showAutoPourSheet: Boolean = false,
    val showAutoPowderMixSheet: Boolean = false,
    val showCustomFuelSheet: Boolean = false,
    val showScriptSheet: Boolean = false,
    val customFuelEditingSlotId: Byte? = null,
    val customFuelSpecs: List<CustomFuelSpec> = CustomFuelRegistry.getAllSpecs(),
    val powderRecipes: List<PowderRecipe> = PowderRecipeRegistry.allRecipes(),
    val autoPourDraft: AutoPourDraft = AutoPourDraft(),
    val customFuelDraft: CustomFuelDraft = CustomFuelDraft(),
    val powderMixDraft: PowderMixDraft = PowderMixDraft(),
    val scriptDraftText: String = FluidesScriptSamples.DEFAULT_SCRIPT,
    val savedScripts: List<SavedFluidesScript> = emptyList(),
    val showHomeMenu: Boolean = true,
    val showHomeSettingsDialog: Boolean = false,
    val showHelpSheet: Boolean = false,
    val selectedQuickCategory: MaterialCategory? = null,
    val isAutoPouring: Boolean = false,
    val autoPourStatusText: String? = null,
    val customFuelsVersion: Int = 0,
    val showConcreteColorDialog: Boolean = false,
    val showExploderConfigDialog: Boolean = false,
    val blockConfigsVersion: Int = 0,
    val liveFps: Int = 0,
    val alkaliVaporSensitivityEnabled: Boolean = BlockConfigRegistry.alkaliVaporSensitivityEnabled,
    val canvasSizeScale: Int = BlockConfigRegistry.canvasSizeScale,
    val canvasGridWidth: Int = BlockConfigRegistry.canvasWidth(),
    val canvasGridHeight: Int = BlockConfigRegistry.canvasHeight(),
    val showBatteryConfigDialog: Boolean = false,
    val showCustomDynamiteSheet: Boolean = false,
    val batteryVoltage: Float = BlockConfigRegistry.batteryVoltage,
    val batteryAmps: Float = BlockConfigRegistry.batteryAmps,
    val batteryPolarityNormal: Boolean = BlockConfigRegistry.batteryPolarityNormal,
    val dynamiteSpecs: List<com.example.simulation.DynamiteSpec> = com.example.simulation.DynamicEntityRegistry.allSpecs(),
    val activeDynamiteSpecId: String = com.example.simulation.DynamicEntityRegistry.activeSpecId
)

class FluidesViewModel(
    application: Application
) : AndroidViewModel(application), SensorEventListener {

    private val repository = SimulationRepository(
        FluidesDatabase.getInstance(application).simulationPageDao()
    )

    private val sensorManager = application.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val initialScaleSpec: CanvasScaleSpec = run {
        CustomFuelRegistry.loadFromPrefs(application)
        BlockConfigRegistry.loadFromPrefs(application)
        PowderRecipeRegistry.loadFromPrefs(application)
        com.example.simulation.DynamicEntityRegistry.loadFromPrefs(application)
        BlockConfigRegistry.canvasScaleSpec()
    }

    @Volatile
    var engine = FluidEngine(width = initialScaleSpec.width, height = initialScaleSpec.height)
        private set

    private class FrameBitmapRef(
        val bitmap: Bitmap,
        val imageBitmap: ImageBitmap
    )

    val glBridge = SimulationGlBridge()

    @Volatile
    private var renderBitmaps = Array(2) {
        Bitmap.createBitmap(
            engine.renderWidth,
            engine.renderHeight,
            Bitmap.Config.ARGB_8888
        )
    }
    @Volatile
    private var renderImageBitmaps = Array(2) { renderBitmaps[it].asImageBitmap() }
    @Volatile
    private var frontBitmapIdx = 0
    @Volatile
    private var frontFrame = FrameBitmapRef(renderBitmaps[0], renderImageBitmaps[0])

    val renderBitmap: Bitmap
        get() = frontFrame.bitmap

    fun currentRenderImageBitmap(): ImageBitmap = frontFrame.imageBitmap

    private fun publishEnginePixelsLocked() {
        glBridge.publishPixels(engine.pixelBuffer, engine.renderWidth, engine.renderHeight)
        if (!glBridge.isAttached) {
            val backIdx = 1 - frontBitmapIdx
            renderBitmaps[backIdx].setPixels(
                engine.pixelBuffer,
                0,
                engine.renderWidth,
                0,
                0,
                engine.renderWidth,
                engine.renderHeight
            )
            frontBitmapIdx = backIdx
            frontFrame = FrameBitmapRef(renderBitmaps[backIdx], renderImageBitmaps[backIdx])
        }
    }

    private fun reallocateRenderBuffersLocked(targetEngine: FluidEngine) {
        val nextBitmaps = Array(2) {
            Bitmap.createBitmap(
                targetEngine.renderWidth,
                targetEngine.renderHeight,
                Bitmap.Config.ARGB_8888
            )
        }
        val nextImages = Array(2) { nextBitmaps[it].asImageBitmap() }
        renderBitmaps = nextBitmaps
        renderImageBitmaps = nextImages
        frontBitmapIdx = 0
        frontFrame = FrameBitmapRef(nextBitmaps[0], nextImages[0])
    }

    private val engineLock = Any()

    val pages: StateFlow<List<SimulationPageEntity>> = repository.allPages
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _uiState = MutableStateFlow(FluidesUiState())
    val uiState: StateFlow<FluidesUiState> = _uiState.asStateFlow()
    val renderFrameTick = mutableLongStateOf(0L)
    private var pourHideJob: Job? = null
    private var autoPourJob: Job? = null
    private var autosaveJob: Job? = null
    private val sessionFile = LiveSessionStore.sessionFile(application.filesDir)
    private val sessionWriteLock = Any()
    private val strokeQueueLock = Any()
    private val pendingStrokes = ArrayDeque<PendingCanvasStroke>(32)
    @Volatile
    private var isTouchingCanvas = false
    @Volatile
    private var suppressActiveStrokeDrag = false
    @Volatile
    private var sessionRestored = false
    private var lastPeriodicSaveAtMs = 0L
    private var lastHudSyncAtMs = 0L

    private fun pxToMilliliters(px: Int): Int {
        if (px <= 0) return 0
        return ((px / 4.5f) * 1000.0f).roundToInt()
    }

    private fun millilitersToPx(ml: Int): Int {
        if (ml <= 0) return 0
        return ((ml / 1000.0f) * 4.5f).roundToInt().coerceAtLeast(1)
    }

    init {
        val drafts = MixerDraftsStore.loadAll(application)
        val appPrefs = application.getSharedPreferences("fluides_app_prefs", Context.MODE_PRIVATE)
        val initialShowHome = if (sessionFile.exists()) {
            appPrefs.getBoolean("last_show_home_menu", true)
        } else {
            true
        }
        _uiState.update {
            it.copy(
                showHomeMenu = initialShowHome,
                customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                powderRecipes = PowderRecipeRegistry.allRecipes(),
                autoPourDraft = drafts.autoPourDraft,
                customFuelDraft = drafts.customFuelDraft,
                powderMixDraft = drafts.powderMixDraft,
                scriptDraftText = drafts.scriptDraftText,
                savedScripts = drafts.savedScripts,
                alkaliVaporSensitivityEnabled = BlockConfigRegistry.alkaliVaporSensitivityEnabled,
                canvasSizeScale = BlockConfigRegistry.canvasSizeScale,
                canvasGridWidth = engine.width,
                canvasGridHeight = engine.height
            )
        }
        registerGravitySensor()
        viewModelScope.launch {
            val savedSession = withContext(Dispatchers.IO) {
                LiveSessionStore.loadFromFile(sessionFile)
            }
            val seededId = withContext(Dispatchers.IO) {
                repository.ensureSeeded()
            }
            var currentPages = repository.allPages.first()
            if (!appPrefs.getBoolean("default_blank_page_v1", false)) {
                val hasBlank = currentPages.any {
                    it.name.equals("Blank Page", ignoreCase = true) ||
                        it.name.equals("Blank Chamber", ignoreCase = true) ||
                        it.particleCount == 0
                }
                if (!hasBlank) {
                    withContext(Dispatchers.IO) {
                        repository.createPage(
                            name = "Blank Page",
                            notes = "Empty 2D sandbox chamber ready for building.",
                            scenario = PresetScenario.BLANK
                        )
                    }
                    currentPages = repository.allPages.first()
                }
                appPrefs.edit().putBoolean("default_blank_page_v1", true).apply()
            }

            if (savedSession != null) {
                restoreLiveSession(savedSession, currentPages, seededId)
                sessionRestored = true
            } else {
                val initial = if (seededId > 0L) {
                    currentPages.firstOrNull { it.id == seededId } ?: currentPages.firstOrNull()
                } else {
                    currentPages.firstOrNull {
                        it.name.equals("Blank Page", ignoreCase = true) || it.name.equals("Blank Chamber", ignoreCase = true)
                    } ?: currentPages.firstOrNull()
                }
                if (initial != null) {
                    loadPageIntoEngine(initial)
                } else {
                    val createdId = withContext(Dispatchers.IO) {
                        repository.createPage(
                            name = "Blank Page",
                            notes = "Empty 2D sandbox chamber ready for building.",
                            scenario = PresetScenario.BLANK
                        )
                    }
                    val created = withContext(Dispatchers.IO) { repository.getPage(createdId) }
                    if (created != null) loadPageIntoEngine(created)
                }
                _uiState.update { it.copy(showHomeMenu = true) }
                sessionRestored = true
                scheduleLiveSessionSave()
            }
            startSimulationLoop()
        }
    }

    private fun registerGravitySensor() {
        accelerometer?.let { sensor ->
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !_uiState.value.tiltGravityEnabled) return
        val ax = event.values.getOrNull(0) ?: return
        val ay = event.values.getOrNull(1) ?: return
        if (!ax.isFinite() || !ay.isFinite()) return
        val planarSq = ax * ax + ay * ay
        var targetGx: Float
        var targetGy: Float
        if (planarSq < 1.8f) {
            targetGx = 0f
            targetGy = 1f
        } else {
            val mag = sqrt(planarSq).coerceAtLeast(0.01f)
            targetGx = (-ax / mag).coerceIn(-1f, 1f)
            targetGy = (ay / mag).coerceIn(-1f, 1f)
            // Snap small hand tilt (< ~11 deg) cleanly to vertical or horizontal cardinal axis so straight drops never drift sideways
            if (kotlin.math.abs(targetGx) < 0.20f && targetGy > 0.85f) {
                targetGx = 0f
                targetGy = 1f
            } else if (kotlin.math.abs(targetGx) < 0.20f && targetGy < -0.85f) {
                targetGx = 0f
                targetGy = -1f
            } else if (kotlin.math.abs(targetGy) < 0.20f && kotlin.math.abs(targetGx) > 0.85f) {
                targetGx = if (targetGx > 0f) 1f else -1f
                targetGy = 0f
            }
        }
        val smooth = 0.35f
        val nextGx = engine.gravityX + (targetGx - engine.gravityX) * smooth
        val nextGy = engine.gravityY + (targetGy - engine.gravityY) * smooth
        val norm = sqrt(nextGx * nextGx + nextGy * nextGy).coerceAtLeast(0.01f)
        val outGx = (nextGx / norm).coerceIn(-1f, 1f)
        val outGy = (nextGy / norm).coerceIn(-1f, 1f)
        engine.gravityX = if (kotlin.math.abs(outGx) < 0.06f && kotlin.math.abs(outGy) > 0.90f) 0f else outGx
        engine.gravityY = if (kotlin.math.abs(outGy) < 0.06f && kotlin.math.abs(outGx) > 0.90f) 0f else outGy
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onCleared() {
        persistLiveSessionSync()
        sensorManager?.unregisterListener(this)
        super.onCleared()
    }

    fun persistLiveSessionAsync() {
        scheduleLiveSessionSave(debounceMs = 0L)
    }

    fun persistLiveSessionSync() {
        if (!sessionRestored) return
        val state = _uiState.value
        val engineState = synchronized(engineLock) {
            engine.captureFullState()
        }
        val snapshot = LiveSessionSnapshot(
            activePageId = state.activePage?.id ?: -1L,
            showHomeMenu = state.showHomeMenu,
            selectedMaterialId = state.selectedMaterialId,
            lastDispensableMaterialId = state.lastDispensableMaterialId,
            toolModeName = state.toolMode.name,
            brushLevel = state.brushLevel,
            isRunning = state.isRunning,
            speedMultiplier = state.speedMultiplier,
            thermalVision = state.thermalVision,
            tiltGravityEnabled = state.tiltGravityEnabled,
            hasUnsavedChanges = state.hasUnsavedChanges,
            probeGridX = state.probeSample?.gridX ?: -1,
            probeGridY = state.probeSample?.gridY ?: -1,
            engineState = engineState
        )
        getApplication<Application>()
            .getSharedPreferences("fluides_app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("last_show_home_menu", state.showHomeMenu)
            .apply()
        synchronized(sessionWriteLock) {
            LiveSessionStore.saveToFile(sessionFile, snapshot)
        }
    }

    private fun scheduleLiveSessionSave(debounceMs: Long = 0L) {
        if (!sessionRestored) return
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch(Dispatchers.IO) {
            if (debounceMs > 0L) delay(debounceMs)
            persistLiveSessionSync()
        }
    }

    private suspend fun restoreLiveSession(
        saved: LiveSessionSnapshot,
        currentPages: List<SimulationPageEntity>,
        seededId: Long
    ) {
        val fallbackPage = if (seededId > 0L) {
            currentPages.firstOrNull { it.id == seededId } ?: currentPages.firstOrNull()
        } else {
            currentPages.firstOrNull {
                it.name.equals("Blank Page", ignoreCase = true) || it.name.equals("Blank Chamber", ignoreCase = true)
            } ?: currentPages.firstOrNull()
        }
        val matchedPage = currentPages.firstOrNull { it.id == saved.activePageId }
            ?: fallbackPage
            ?: run {
                val createdId = withContext(Dispatchers.IO) {
                    repository.createPage(
                        name = "Blank Page",
                        notes = "Empty 2D sandbox chamber ready for building.",
                        scenario = PresetScenario.BLANK
                    )
                }
                withContext(Dispatchers.IO) { repository.getPage(createdId) }
            }

        val stats = withContext(Dispatchers.Default) {
            synchronized(engineLock) {
                engine.restoreFullState(saved.engineState)
                engine.renderPixels()
                publishEnginePixelsLocked()
                EngineStatsSnapshot(
                    activeParticles = engine.activeParticleCount,
                    liquidParticles = engine.liquidParticleCount,
                    avgTempC = engine.averageTempC,
                    maxTempC = engine.maxTempC
                )
            }
        }

        val validSelectedId = if (
            MaterialCatalog.enumOrNull(saved.selectedMaterialId) != null ||
            CustomFuelRegistry.getSpec(saved.selectedMaterialId) != null
        ) saved.selectedMaterialId else MaterialType.KEROSENE.id
        val validDispensableId = if (
            MaterialCatalog.enumOrNull(saved.lastDispensableMaterialId) != null ||
            CustomFuelRegistry.getSpec(saved.lastDispensableMaterialId) != null
        ) saved.lastDispensableMaterialId else MaterialType.WATER.id

        val restoredTool = ToolMode.entries.firstOrNull { it.name == saved.toolModeName } ?: ToolMode.PEN
        val restoredBrushLevel = BrushSizeScale.clampLevel(saved.brushLevel)
        val restoredBrushRadiusCells = BrushSizeScale.radiusCellsForLevel(restoredBrushLevel)
        val restoredProbe = if (restoredTool == ToolMode.PROBE && saved.probeGridX >= 0 && saved.probeGridY >= 0) {
            synchronized(engineLock) {
                val srcW = saved.engineState.width.coerceAtLeast(1)
                val srcH = saved.engineState.height.coerceAtLeast(1)
                val px = ((saved.probeGridX * engine.width) / srcW).coerceIn(0, engine.width - 1)
                val py = ((saved.probeGridY * engine.height) / srcH).coerceIn(0, engine.height - 1)
                engine.sampleAt(px, py)
            }
        } else {
            null
        }

        renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                activePage = matchedPage,
                showHomeMenu = saved.showHomeMenu,
                selectedMaterial = MaterialCatalog.enumOrNull(validSelectedId) ?: MaterialType.CUSTOM_FUEL_1,
                selectedMaterialId = validSelectedId,
                lastDispensableMaterial = MaterialCatalog.enumOrNull(validDispensableId) ?: MaterialType.CUSTOM_FUEL_1,
                lastDispensableMaterialId = validDispensableId,
                toolMode = restoredTool,
                brushLevel = restoredBrushLevel,
                brushRadiusCells = restoredBrushRadiusCells,
                brushRadius = restoredBrushRadiusCells.roundToInt(),
                isRunning = saved.isRunning,
                speedMultiplier = saved.speedMultiplier.coerceIn(0.5f, 4.0f),
                thermalVision = saved.thermalVision,
                tiltGravityEnabled = saved.tiltGravityEnabled,
                ambientTempC = saved.engineState.ambientTempC,
                gravityScale = saved.engineState.gravityScale,
                activeParticles = stats.activeParticles,
                totalFluidMl = pxToMilliliters(stats.liquidParticles),
                avgTempC = stats.avgTempC,
                maxTempC = stats.maxTempC,
                probeSample = restoredProbe,
                hasUnsavedChanges = saved.hasUnsavedChanges,
                frameTick = it.frameTick + 1L
            )
        }
    }

    private fun startSimulationLoop() {
        viewModelScope.launch(Dispatchers.Default) {
            var fpsWindowStartNs = System.nanoTime()
            var fpsFrameCounter = 0
            var smoothedFps = 0
            var lastPublishedWasBlank = false
            var lastLoopStepNs = System.nanoTime()
            var stepAccumulator = 1.0
            var hadActivitySinceLastHudSync = true
            while (isActive) {
                val state = _uiState.value
                if (state.isRunning && !state.showHomeMenu) {
                    val frameStartNs = System.nanoTime()
                    val dtSec = ((frameStartNs - lastLoopStepNs).coerceIn(1_000_000L, 80_000_000L)) / 1_000_000_000.0
                    lastLoopStepNs = frameStartNs
                    val speed = state.speedMultiplier.coerceIn(0.5f, 4.0f).toDouble()
                    // Calibrated physical baseline: 1.0x = 26 steps/sec, 0.5x = 13 steps/sec,
                    // 2.0x = 52 steps/sec, 3.0x = 78 steps/sec, 4.0x = 104 steps/sec.
                    val baseStepsPerSecond = 26.0
                    stepAccumulator = (stepAccumulator + dtSec * baseStepsPerSecond * speed).coerceAtMost(4.0)
                    val steps = stepAccumulator.toInt().coerceIn(0, 4)
                    if (steps > 0) {
                        stepAccumulator -= steps
                    }
                    val targetFrameMs = 16L

                    val nowMsBefore = System.currentTimeMillis()
                    val hudIntervalMs = if (state.probeSample != null) 180L else 280L
                    val hudSyncDue = (nowMsBefore - lastHudSyncAtMs >= hudIntervalMs) || state.probeSample != null

                    var drainedLiquidPx = 0
                    var drainedLiquidMatId: Byte? = null
                    var sawNewLiquidStroke = false
                    var didPaintAny = false
                    var uploadedFrame = false
                    var currentProbeSnapshot: ProbeSample? = null

                    val stats: EngineStatsSnapshot? = synchronized(engineLock) {
                        synchronized(strokeQueueLock) {
                            while (pendingStrokes.isNotEmpty()) {
                                val s = pendingStrokes.removeFirst()
                                val rCells = BrushSizeScale.radiusCellsForLevel(s.brushLevel)
                                when (s.toolMode) {
                                    ToolMode.PEN, ToolMode.ERASER -> {
                                        val isErase = s.toolMode == ToolMode.ERASER
                                        if (s.isNewStroke) {
                                            suppressActiveStrokeDrag = false
                                        }
                                        val isCreatureOrBombTool = s.materialId == MaterialType.MIXER.id ||
                                            s.materialId == MaterialType.DYNAMITE.id ||
                                            s.materialId == MaterialType.T_REX.id ||
                                            s.materialId == MaterialType.CHICKEN.id
                                        val toggledSwitch = !isErase &&
                                            s.isNewStroke &&
                                            !isCreatureOrBombTool &&
                                            engine.sampleAt(s.fromX, s.fromY)?.materialId == MaterialType.SWITCH.id &&
                                            engine.toggleSwitchAt(s.fromX, s.fromY) != null
                                        if (toggledSwitch) {
                                            suppressActiveStrokeDrag = true
                                            didPaintAny = true
                                        } else if (!(!isErase && !s.isNewStroke && (isCreatureOrBombTool || suppressActiveStrokeDrag))) {
                                            val added = engine.paintLine(
                                                x0 = s.fromX,
                                                y0 = s.fromY,
                                                x1 = s.toX,
                                                y1 = s.toY,
                                                radiusCells = rCells,
                                                materialId = s.materialId,
                                                erase = isErase
                                            )
                                            if (added > 0) didPaintAny = true
                                            if (!isErase && MaterialCatalog.phase(s.materialId) == PhaseState.LIQUID && added > 0) {
                                                if (s.isNewStroke || drainedLiquidMatId != s.materialId) {
                                                    drainedLiquidPx = added
                                                    sawNewLiquidStroke = true
                                                } else {
                                                    drainedLiquidPx += added
                                                }
                                                drainedLiquidMatId = s.materialId
                                            }
                                        }
                                    }
                                    ToolMode.TAP -> {
                                        val selPhase = MaterialCatalog.phase(s.materialId)
                                        val tapMat = if (selPhase == PhaseState.LIQUID || selPhase == PhaseState.POWDER) {
                                            s.materialId
                                        } else {
                                            s.lastDispensableMaterialId
                                        }
                                        val added = engine.paintTapLine(
                                            x0 = s.fromX,
                                            y0 = s.fromY,
                                            x1 = s.toX,
                                            y1 = s.toY,
                                            radiusCells = rCells,
                                            dispenseMaterialId = tapMat
                                        )
                                        if (added > 0) didPaintAny = true
                                    }
                                    ToolMode.PROBE -> Unit
                                }
                            }
                        }
                        val physicsStartNs = System.nanoTime()
                        val stepBudgetNs = 120_000_000L
                        var executed = 0
                        while (executed < steps) {
                            if (executed > 0 && (System.nanoTime() - physicsStartNs) >= stepBudgetNs) break
                            engine.step(computeStats = false)
                            executed++
                        }
                        val hasRenderWork = engine.hasRenderActivity() || didPaintAny
                        if (hasRenderWork) hadActivitySinceLastHudSync = true
                        val needStats = (hudSyncDue && hadActivitySinceLastHudSync) || didPaintAny || drainedLiquidPx > 0
                        if (needStats) {
                            engine.refreshStats()
                            hadActivitySinceLastHudSync = hasRenderWork
                        }
                        if ((executed > 0 && hasRenderWork) || didPaintAny || !lastPublishedWasBlank) {
                            engine.renderPixels()
                            publishEnginePixelsLocked()
                            lastPublishedWasBlank = !hasRenderWork
                            uploadedFrame = true
                        }
                        if (hudSyncDue) {
                            currentProbeSnapshot = state.probeSample?.let { p -> engine.sampleAt(p.gridX, p.gridY) }
                        }
                        if (needStats) {
                            EngineStatsSnapshot(
                                activeParticles = engine.activeParticleCount,
                                liquidParticles = engine.liquidParticleCount,
                                avgTempC = engine.averageTempC,
                                maxTempC = engine.maxTempC
                            )
                        } else {
                            null
                        }
                    }

                    if (uploadedFrame && !glBridge.isAttached) {
                        renderFrameTick.longValue = renderFrameTick.longValue + 1L
                    }

                    if (drainedLiquidPx > 0 && drainedLiquidMatId != null) {
                        pourHideJob?.cancel()
                        pourHideJob = viewModelScope.launch {
                            delay(1800L)
                            _uiState.update {
                                it.copy(
                                    activePourPx = 0,
                                    activePourMl = 0,
                                    activePourMaterial = null,
                                    activePourMaterialId = null
                                )
                            }
                        }
                    }

                    fpsFrameCounter++
                    val nowNs = System.nanoTime()
                    val fpsElapsedNs = nowNs - fpsWindowStartNs
                    val fpsUpdated: Boolean
                    if (fpsElapsedNs >= 350_000_000L) {
                        smoothedFps = ((fpsFrameCounter * 1_000_000_000.0) / fpsElapsedNs).roundToInt().coerceIn(1, 120)
                        fpsWindowStartNs = nowNs
                        fpsFrameCounter = 0
                        fpsUpdated = true
                    } else {
                        fpsUpdated = false
                    }

                    val nowMs = System.currentTimeMillis()
                    if (fpsUpdated || stats != null || drainedLiquidPx > 0 || didPaintAny || (hudSyncDue && state.probeSample != null)) {
                        if (hudSyncDue) lastHudSyncAtMs = nowMs
                        val nextFluidMl = stats?.let { pxToMilliliters(it.liquidParticles) } ?: state.totalFluidMl
                        val pourChanged = drainedLiquidPx > 0 && drainedLiquidMatId != null
                        val fpsChanged = state.liveFps != smoothedFps && smoothedFps > 0
                        val probeChanged = hudSyncDue && currentProbeSnapshot != state.probeSample
                        val statsChanged = stats != null && (
                            state.activeParticles != stats.activeParticles ||
                                state.totalFluidMl != nextFluidMl ||
                                kotlin.math.abs(state.avgTempC - stats.avgTempC) >= 0.4f ||
                                kotlin.math.abs(state.maxTempC - stats.maxTempC) >= 0.5f
                            )
                        val unsavedChanged = didPaintAny && !state.hasUnsavedChanges
                        if (pourChanged || statsChanged || probeChanged || unsavedChanged || fpsChanged) {
                            _uiState.update { cur ->
                                val basePx = if (sawNewLiquidStroke || cur.activePourMaterialId != drainedLiquidMatId) 0 else cur.activePourPx
                                val nextPourPx = if (pourChanged) basePx + drainedLiquidPx else cur.activePourPx
                                val nextPourMatId = if (pourChanged) drainedLiquidMatId else cur.activePourMaterialId
                                val nextPourMatEnum = nextPourMatId?.let { id -> MaterialCatalog.enumOrNull(id) ?: MaterialType.CUSTOM_FUEL_1 }
                                cur.copy(
                                    activeParticles = stats?.activeParticles ?: cur.activeParticles,
                                    totalFluidMl = nextFluidMl,
                                    avgTempC = stats?.avgTempC ?: cur.avgTempC,
                                    maxTempC = stats?.maxTempC ?: cur.maxTempC,
                                    probeSample = if (hudSyncDue) currentProbeSnapshot else cur.probeSample,
                                    activePourPx = nextPourPx,
                                    activePourMl = pxToMilliliters(nextPourPx),
                                    activePourMaterialId = nextPourMatId,
                                    activePourMaterial = nextPourMatEnum,
                                    liveFps = if (smoothedFps > 0) smoothedFps else cur.liveFps,
                                    hasUnsavedChanges = cur.hasUnsavedChanges || didPaintAny
                                )
                            }
                        }
                    }
                    if (!isTouchingCanvas && !state.isAutoPouring && nowMs - lastPeriodicSaveAtMs >= 10_000L && autosaveJob?.isActive != true) {
                        lastPeriodicSaveAtMs = nowMs
                        autosaveJob = viewModelScope.launch(Dispatchers.IO) {
                            persistLiveSessionSync()
                        }
                    }
                    val elapsedMs = (System.nanoTime() - frameStartNs) / 1_000_000L
                    delay((targetFrameMs - elapsedMs).coerceAtLeast(1L))
                } else {
                    if (state.liveFps != 0) {
                        _uiState.update { it.copy(liveFps = 0) }
                    }
                    lastLoopStepNs = System.nanoTime()
                    stepAccumulator = 1.0
                    fpsWindowStartNs = lastLoopStepNs
                    fpsFrameCounter = 0
                    smoothedFps = 0
                    hadActivitySinceLastHudSync = true
                    delay(50L)
                }
            }
        }
    }

    private fun snapshotEngineForExport(page: SimulationPageEntity): SimulationPageEntity {
        val snap = synchronized(engineLock) {
            EngineSaveSnapshot(
                encoded = GridCodec.encode(engine),
                particleCount = engine.activeParticleCount,
                ambientTempC = engine.ambientTempC,
                gravityScale = engine.gravityScale,
                width = engine.width,
                height = engine.height
            )
        }
        return page.copy(
            ambientTempC = snap.ambientTempC,
            gravityScale = snap.gravityScale,
            gridWidth = snap.width,
            gridHeight = snap.height,
            compressedGridBase64 = snap.encoded,
            particleCount = snap.particleCount,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun stepOnce() {
        if (_uiState.value.isRunning) return
        viewModelScope.launch {
            val stats = withContext(Dispatchers.Default) {
                synchronized(engineLock) {
                    engine.step()
                    engine.renderPixels()
                    publishEnginePixelsLocked()
                    EngineStatsSnapshot(
                        activeParticles = engine.activeParticleCount,
                        liquidParticles = engine.liquidParticleCount,
                        avgTempC = engine.averageTempC,
                        maxTempC = engine.maxTempC
                    )
                }
            }
            renderFrameTick.longValue = renderFrameTick.longValue + 1L
            val currentProbe = _uiState.value.probeSample?.let { p ->
                synchronized(engineLock) { engine.sampleAt(p.gridX, p.gridY) }
            }
            _uiState.update {
                it.copy(
                    activeParticles = stats.activeParticles,
                    totalFluidMl = pxToMilliliters(stats.liquidParticles),
                    avgTempC = stats.avgTempC,
                    maxTempC = stats.maxTempC,
                    probeSample = currentProbe,
                    frameTick = it.frameTick + 1L,
                    hasUnsavedChanges = true
                )
            }
            scheduleLiveSessionSave(debounceMs = 150L)
        }
    }

    fun onCanvasStroke(
        fromX: Int,
        fromY: Int,
        toX: Int,
        toY: Int,
        isNewStroke: Boolean = false
    ) {
        val state = _uiState.value
        val activeMatId = state.selectedMaterialId
        isTouchingCanvas = true

        if (state.isRunning && state.toolMode != ToolMode.PROBE) {
            synchronized(strokeQueueLock) {
                if (pendingStrokes.size < 256) {
                    pendingStrokes.addLast(
                        PendingCanvasStroke(
                            fromX = fromX,
                            fromY = fromY,
                            toX = toX,
                            toY = toY,
                            isNewStroke = isNewStroke,
                            brushLevel = state.brushLevel,
                            materialId = activeMatId,
                            lastDispensableMaterialId = state.lastDispensableMaterialId,
                            toolMode = state.toolMode
                        )
                    )
                }
            }
            return
        }

        when (state.toolMode) {
            ToolMode.PEN, ToolMode.ERASER -> {
                val isErase = state.toolMode == ToolMode.ERASER
                if (isNewStroke) {
                    suppressActiveStrokeDrag = false
                }
                var toggledSwitch = false
                var addedPx = 0
                var skippedDragStamp = false
                synchronized(engineLock) {
                    val isCreatureOrBombTool = activeMatId == MaterialType.MIXER.id ||
                        activeMatId == MaterialType.DYNAMITE.id ||
                        activeMatId == MaterialType.T_REX.id ||
                        activeMatId == MaterialType.CHICKEN.id
                    toggledSwitch = !isErase &&
                        isNewStroke &&
                        !isCreatureOrBombTool &&
                        engine.sampleAt(fromX, fromY)?.materialId == MaterialType.SWITCH.id &&
                        engine.toggleSwitchAt(fromX, fromY) != null
                    if (toggledSwitch) {
                        suppressActiveStrokeDrag = true
                        engine.renderPixels()
                        publishEnginePixelsLocked()
                    } else if (!isErase && !isNewStroke && (isCreatureOrBombTool || suppressActiveStrokeDrag)) {
                        skippedDragStamp = true
                    } else {
                        addedPx = engine.paintLine(
                            x0 = fromX,
                            y0 = fromY,
                            x1 = toX,
                            y1 = toY,
                            radiusCells = BrushSizeScale.radiusCellsForLevel(state.brushLevel),
                            materialId = activeMatId,
                            erase = isErase
                        )
                        engine.renderPixels()
                        publishEnginePixelsLocked()
                    }
                }
                if (!skippedDragStamp) {
                    if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
                    val isLiquidPour = !toggledSwitch && !isErase && MaterialCatalog.phase(activeMatId) == PhaseState.LIQUID
                    if (isLiquidPour && addedPx > 0) {
                        pourHideJob?.cancel()
                        pourHideJob = viewModelScope.launch {
                            delay(1800L)
                            _uiState.update {
                                it.copy(
                                    activePourPx = 0,
                                    activePourMl = 0,
                                    activePourMaterial = null,
                                    activePourMaterialId = null
                                )
                            }
                        }
                    }
                    _uiState.update {
                        val basePourPx = if (isNewStroke || it.activePourMaterialId != activeMatId) 0 else it.activePourPx
                        val nextPourPx = if (isLiquidPour) basePourPx + addedPx else 0
                        val enumMatch = MaterialCatalog.enumOrNull(activeMatId) ?: MaterialType.CUSTOM_FUEL_1
                        it.copy(
                            activePourPx = nextPourPx,
                            activePourMl = pxToMilliliters(nextPourPx),
                            activePourMaterial = if (isLiquidPour && nextPourPx > 0) enumMatch else it.activePourMaterial.takeIf { !toggledSwitch && !isErase && !isNewStroke && nextPourPx > 0 },
                            activePourMaterialId = if (isLiquidPour && nextPourPx > 0) activeMatId else it.activePourMaterialId.takeIf { !toggledSwitch && !isErase && !isNewStroke && nextPourPx > 0 },
                            hasUnsavedChanges = true,
                            frameTick = it.frameTick + 1L
                        )
                    }
                }
            }
            ToolMode.TAP -> {
                val selectedPhase = MaterialCatalog.phase(activeMatId)
                val tapMatId = if (selectedPhase == PhaseState.LIQUID || selectedPhase == PhaseState.POWDER) {
                    activeMatId
                } else {
                    state.lastDispensableMaterialId
                }
                synchronized(engineLock) {
                    engine.paintTapLine(
                        x0 = fromX,
                        y0 = fromY,
                        x1 = toX,
                        y1 = toY,
                        radiusCells = BrushSizeScale.radiusCellsForLevel(state.brushLevel),
                        dispenseMaterialId = tapMatId
                    )
                    engine.renderPixels()
                    publishEnginePixelsLocked()
                }
                if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
                _uiState.update {
                    it.copy(
                        hasUnsavedChanges = true,
                        frameTick = it.frameTick + 1L
                    )
                }
            }
            ToolMode.PROBE -> {
                val sample = synchronized(engineLock) { engine.sampleAt(toX, toY) }
                _uiState.update { it.copy(probeSample = sample) }
            }
        }
    }

    fun onCanvasStrokeEnded() {
        isTouchingCanvas = false
        suppressActiveStrokeDrag = false
        scheduleLiveSessionSave(debounceMs = 600L)
    }

    fun dismissProbe() {
        _uiState.update { it.copy(probeSample = null) }
        scheduleLiveSessionSave()
    }

    fun selectMaterial(material: MaterialType, closeSheet: Boolean = false) {
        selectMaterialId(material.id, closeSheet)
    }

    fun selectMaterialId(materialId: Byte, closeSheet: Boolean = false) {
        val phase = MaterialCatalog.phase(materialId)
        val isDispensable = phase == PhaseState.LIQUID || phase == PhaseState.POWDER
        val enumFallback = MaterialCatalog.enumOrNull(materialId) ?: MaterialType.CUSTOM_FUEL_1
        _uiState.update {
            val nextTool = when {
                it.toolMode == ToolMode.TAP && isDispensable -> ToolMode.TAP
                else -> ToolMode.PEN
            }
            it.copy(
                selectedMaterial = enumFallback,
                selectedMaterialId = materialId,
                lastDispensableMaterial = if (isDispensable) enumFallback else it.lastDispensableMaterial,
                lastDispensableMaterialId = if (isDispensable) materialId else it.lastDispensableMaterialId,
                toolMode = nextTool,
                showMaterialSheet = if (closeSheet) false else it.showMaterialSheet
            )
        }
        scheduleLiveSessionSave()
    }

    fun setToolMode(mode: ToolMode) {
        _uiState.update {
            val selectedPhase = MaterialCatalog.phase(it.selectedMaterialId)
            val isDispensable = selectedPhase == PhaseState.LIQUID || selectedPhase == PhaseState.POWDER
            val nextSelectedId = if (mode == ToolMode.TAP && !isDispensable) it.lastDispensableMaterialId else it.selectedMaterialId
            val nextSelectedEnum = MaterialCatalog.enumOrNull(nextSelectedId) ?: MaterialType.CUSTOM_FUEL_1
            val banner = if (mode == ToolMode.TAP && !isDispensable) {
                "Tap releases ${MaterialCatalog.displayName(nextSelectedId).substringBefore(" (")} — pick any fluid or powder"
            } else {
                it.statusBanner
            }
            it.copy(
                toolMode = mode,
                selectedMaterial = nextSelectedEnum,
                selectedMaterialId = nextSelectedId,
                statusBanner = banner,
                probeSample = if (mode != ToolMode.PROBE) null else it.probeSample
            )
        }
        scheduleLiveSessionSave()
    }

    fun setBrushLevel(level: Int) {
        val clamped = BrushSizeScale.clampLevel(level)
        val radiusCells = BrushSizeScale.radiusCellsForLevel(clamped)
        _uiState.update {
            it.copy(
                brushLevel = clamped,
                brushRadiusCells = radiusCells,
                brushRadius = radiusCells.roundToInt()
            )
        }
        scheduleLiveSessionSave(debounceMs = 200L)
    }

    fun setBrushRadius(radius: Int) {
        val targetLevel = when {
            radius <= 1 -> 1
            radius <= 3 -> 12
            else -> 30
        }
        setBrushLevel(targetLevel)
    }

    fun togglePlayPause() {
        _uiState.update { cur ->
            val nextRunning = !cur.isRunning
            cur.copy(
                isRunning = nextRunning,
                liveFps = if (nextRunning) cur.liveFps else 0
            )
        }
        scheduleLiveSessionSave()
    }

    fun toggleSpeedQuick() {
        val current = _uiState.value.speedMultiplier
        val next = when {
            current < 0.75f -> 1.0f
            current < 1.5f -> 2.0f
            current < 2.5f -> 3.0f
            current < 3.5f -> 4.0f
            else -> 0.5f
        }
        _uiState.update { it.copy(speedMultiplier = next) }
        scheduleLiveSessionSave()
    }

    fun setSpeedMultiplier(speed: Float) {
        _uiState.update { it.copy(speedMultiplier = speed.coerceIn(0.5f, 4.0f)) }
        scheduleLiveSessionSave()
    }

    fun toggleThermalVision() {
        val next = !_uiState.value.thermalVision
        synchronized(engineLock) {
            engine.thermalVision = next
            engine.markAllRowsDirty()
            if (!_uiState.value.isRunning) {
                engine.renderPixels()
                publishEnginePixelsLocked()
            }
        }
        if (!_uiState.value.isRunning && !glBridge.isAttached) {
            renderFrameTick.longValue = renderFrameTick.longValue + 1L
        }
        _uiState.update {
            it.copy(
                thermalVision = next,
                frameTick = it.frameTick + 1L
            )
        }
        scheduleLiveSessionSave()
    }

    fun toggleTiltGravity() {
        val next = !_uiState.value.tiltGravityEnabled
        if (!next) {
            synchronized(engineLock) {
                engine.gravityX = 0f
                engine.gravityY = if (engine.gravityScale < 0f) -1f else 1f
            }
        }
        _uiState.update {
            it.copy(
                tiltGravityEnabled = next,
                statusBanner = if (next) "Tilt gravity ON — rotate phone to slosh fluids" else "Tilt gravity OFF"
            )
        }
        scheduleLiveSessionSave()
    }

    fun toggleAlkaliVaporSensitivity() {
        val next = !BlockConfigRegistry.alkaliVaporSensitivityEnabled
        BlockConfigRegistry.updateAlkaliVaporSensitivity(getApplication(), next)
        _uiState.update {
            it.copy(
                alkaliVaporSensitivityEnabled = next,
                blockConfigsVersion = it.blockConfigsVersion + 1,
                statusBanner = if (next) {
                    "Alkali Vapor Trigger ON — ambient water mist can set off Na/K"
                } else {
                    "Alkali Vapor Trigger OFF — only direct liquid water or hot boiling steam sets off Na/K"
                }
            )
        }
    }

    fun setBatteryConfigDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showBatteryConfigDialog = visible) }
    }

    fun updateBatteryConfig(voltage: Float, amps: Float, polarityNormal: Boolean) {
        BlockConfigRegistry.updateBatteryConfig(getApplication(), voltage, amps, polarityNormal)
        _uiState.update {
            it.copy(
                batteryVoltage = BlockConfigRegistry.batteryVoltage,
                batteryAmps = BlockConfigRegistry.batteryAmps,
                batteryPolarityNormal = BlockConfigRegistry.batteryPolarityNormal,
                blockConfigsVersion = it.blockConfigsVersion + 1,
                statusBanner = String.format(
                    java.util.Locale.US,
                    "Battery set: %.1fV • %.1fA (%s)",
                    BlockConfigRegistry.batteryVoltage,
                    BlockConfigRegistry.batteryAmps,
                    if (BlockConfigRegistry.batteryPolarityNormal) "+ / −" else "− / +"
                )
            )
        }
    }

    fun stampBatteryPackAtCenter() {
        synchronized(engineLock) {
            engine.paintBatteryPack(engine.width / 2, engine.height / 2)
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                showBatteryConfigDialog = false,
                hasUnsavedChanges = true,
                statusBanner = "Battery pack stamped — connect wires to + and − poles"
            )
        }
    }

    fun setCustomDynamiteSheetVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showCustomDynamiteSheet = visible,
                dynamiteSpecs = com.example.simulation.DynamicEntityRegistry.allSpecs(),
                activeDynamiteSpecId = com.example.simulation.DynamicEntityRegistry.activeSpecId
            )
        }
    }

    fun selectDynamiteSpec(specId: String) {
        com.example.simulation.DynamicEntityRegistry.selectSpec(specId)
        _uiState.update {
            it.copy(
                activeDynamiteSpecId = com.example.simulation.DynamicEntityRegistry.activeSpecId,
                selectedMaterial = MaterialType.DYNAMITE,
                selectedMaterialId = MaterialType.DYNAMITE.id,
                toolMode = ToolMode.PEN
            )
        }
    }

    fun saveCustomDynamiteSpec(spec: com.example.simulation.DynamiteSpec) {
        val saved = com.example.simulation.DynamicEntityRegistry.saveCustomSpec(getApplication(), spec)
        synchronized(engineLock) {
            engine.spawnDynamite((engine.width / 2).toFloat(), (engine.height / 3).toFloat(), spec = saved, hold = false)
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                dynamiteSpecs = com.example.simulation.DynamicEntityRegistry.allSpecs(),
                activeDynamiteSpecId = saved.id,
                selectedMaterial = MaterialType.DYNAMITE,
                selectedMaterialId = MaterialType.DYNAMITE.id,
                toolMode = ToolMode.PEN,
                showCustomDynamiteSheet = false,
                statusBanner = "Saved & spawned ${saved.name}"
            )
        }
    }

    fun deleteCustomDynamiteSpec(specId: String) {
        com.example.simulation.DynamicEntityRegistry.deleteCustomSpec(getApplication(), specId)
        _uiState.update {
            it.copy(
                dynamiteSpecs = com.example.simulation.DynamicEntityRegistry.allSpecs(),
                activeDynamiteSpecId = com.example.simulation.DynamicEntityRegistry.activeSpecId
            )
        }
    }

    fun spawnActiveDynamiteInHand() {
        val spec = com.example.simulation.DynamicEntityRegistry.activeSpec()
        synchronized(engineLock) {
            engine.spawnDynamite((engine.width / 2).toFloat(), (engine.height / 3).toFloat(), spec = spec, hold = false)
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                selectedMaterial = MaterialType.DYNAMITE,
                selectedMaterialId = MaterialType.DYNAMITE.id,
                toolMode = ToolMode.PEN,
                showCustomDynamiteSheet = false,
                statusBanner = "Drag ${spec.name} to move, tap to light, flick to throw"
            )
        }
    }

    private var activeHeldDynamiteUid: Int? = null

    fun tryGrabOrSpawnDynamite(gx: Float, gy: Float): Boolean {
        val state = _uiState.value
        if (state.toolMode == ToolMode.ERASER || state.toolMode == ToolMode.PROBE || state.toolMode == ToolMode.TAP) {
            return false
        }
        synchronized(engineLock) {
            val grabbed = engine.grabDynamiteAt(gx, gy, maxRadius = 7.0f)
            if (grabbed != null) {
                activeHeldDynamiteUid = grabbed
                engine.renderPixels()
                publishEnginePixelsLocked()
                if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
                return true
            }
            if (state.selectedMaterialId == MaterialType.DYNAMITE.id) {
                val created = engine.spawnDynamite(gx, gy, hold = true)
                activeHeldDynamiteUid = created.uid
                engine.renderPixels()
                publishEnginePixelsLocked()
                if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
                return true
            }
        }
        return false
    }

    fun moveHeldDynamite(gx: Float, gy: Float) {
        val uid = activeHeldDynamiteUid ?: return
        synchronized(engineLock) {
            engine.moveHeldDynamite(uid, gx, gy)
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
    }

    fun releaseHeldDynamite(throwVx: Float, throwVy: Float, wasTap: Boolean) {
        val uid = activeHeldDynamiteUid ?: return
        activeHeldDynamiteUid = null
        synchronized(engineLock) {
            if (wasTap) {
                engine.lightDynamiteById(uid)
            }
            engine.releaseHeldDynamite(uid, throwVx, throwVy)
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
    }

    fun setCanvasSizeScale(scale: Int) {
        val app = getApplication<Application>()
        val clamped = CanvasSizeScale.clampScale(scale)
        BlockConfigRegistry.updateCanvasSizeScale(app, clamped)
        val spec = CanvasSizeScale.specFor(clamped)
        synchronized(strokeQueueLock) {
            pendingStrokes.clear()
        }
        var updatedProbe: ProbeSample?
        val stats: EngineStatsSnapshot
        synchronized(engineLock) {
            if (engine.width != spec.width || engine.height != spec.height) {
                val prevState = engine.captureFullState()
                val nextEngine = FluidEngine(width = spec.width, height = spec.height)
                nextEngine.restoreFullState(prevState)
                engine = nextEngine
                reallocateRenderBuffersLocked(nextEngine)
                nextEngine.markAllRowsDirty()
                nextEngine.renderPixels()
                publishEnginePixelsLocked()
                val oldProbe = _uiState.value.probeSample
                updatedProbe = if (oldProbe != null) {
                    val px = ((oldProbe.gridX * nextEngine.width) / prevState.width.coerceAtLeast(1))
                        .coerceIn(0, nextEngine.width - 1)
                    val py = ((oldProbe.gridY * nextEngine.height) / prevState.height.coerceAtLeast(1))
                        .coerceIn(0, nextEngine.height - 1)
                    nextEngine.sampleAt(px, py)
                } else {
                    null
                }
            } else {
                updatedProbe = _uiState.value.probeSample
            }
            stats = EngineStatsSnapshot(
                activeParticles = engine.activeParticleCount,
                liquidParticles = engine.liquidParticleCount,
                avgTempC = engine.averageTempC,
                maxTempC = engine.maxTempC
            )
        }
        renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                canvasSizeScale = clamped,
                canvasGridWidth = spec.width,
                canvasGridHeight = spec.height,
                activeParticles = stats.activeParticles,
                totalFluidMl = pxToMilliliters(stats.liquidParticles),
                avgTempC = stats.avgTempC,
                maxTempC = stats.maxTempC,
                probeSample = updatedProbe,
                blockConfigsVersion = it.blockConfigsVersion + 1,
                frameTick = it.frameTick + 1L,
                statusBanner = "Canvas Size ${spec.scale}/5 (${spec.width}×${spec.height} • ${spec.label})"
            )
        }
        scheduleLiveSessionSave()
    }

    fun setGravityScale(scale: Float) {
        synchronized(engineLock) {
            engine.gravityScale = scale
            if (scale <= 0f) {
                engine.gravityX = 0f
                engine.gravityY = if (scale < 0f) -1f else 0f
            }
        }
        _uiState.update {
            it.copy(
                gravityScale = scale,
                tiltGravityEnabled = scale > 0.1f,
                hasUnsavedChanges = true
            )
        }
        scheduleLiveSessionSave()
    }

    fun requestClearPage() {
        _uiState.update { it.copy(showClearWarning = true) }
    }

    fun dismissClearWarning() {
        _uiState.update { it.copy(showClearWarning = false) }
    }

    fun confirmClearPage() {
        pourHideJob?.cancel()
        autoPourJob?.cancel()
        synchronized(engineLock) {
            engine.clear()
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                showClearWarning = false,
                isAutoPouring = false,
                autoPourStatusText = null,
                activeParticles = 0,
                totalFluidMl = 0,
                activePourPx = 0,
                activePourMl = 0,
                activePourMaterial = null,
                avgTempC = it.ambientTempC,
                maxTempC = it.ambientTempC,
                probeSample = null,
                hasUnsavedChanges = true,
                frameTick = it.frameTick + 1L,
                statusBanner = "Canvas cleared (tap Save to overwrite blueprint)"
            )
        }
        scheduleLiveSessionSave()
    }

    fun setSaveAsDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showSaveAsDialog = visible) }
    }

    fun saveActivePage(showToast: Boolean = true) {
        val active = _uiState.value.activePage ?: return
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.Default) {
                snapshotEngineForExport(active)
            }
            withContext(Dispatchers.IO) {
                repository.updatePageSnapshotDirect(snapshot)
            }
            val refreshed = withContext(Dispatchers.IO) { repository.getPage(active.id) }
            _uiState.update {
                it.copy(
                    activePage = refreshed ?: snapshot,
                    hasUnsavedChanges = false,
                    statusBanner = if (showToast) "Saved \"${(refreshed ?: snapshot).name}\"" else it.statusBanner
                )
            }
            scheduleLiveSessionSave()
        }
    }

    fun saveAsNewPage(name: String, notes: String) {
        viewModelScope.launch {
            val snap = withContext(Dispatchers.Default) {
                synchronized(engineLock) {
                    EngineSaveSnapshot(
                        encoded = GridCodec.encode(engine),
                        particleCount = engine.activeParticleCount,
                        ambientTempC = engine.ambientTempC,
                        gravityScale = engine.gravityScale,
                        width = engine.width,
                        height = engine.height
                    )
                }
            }
            val newId = withContext(Dispatchers.IO) {
                repository.insertSnapshotAsNewPage(
                    name = name,
                    notes = notes,
                    ambientTempC = snap.ambientTempC,
                    gravityScale = snap.gravityScale,
                    gridWidth = snap.width,
                    gridHeight = snap.height,
                    compressedGridBase64 = snap.encoded,
                    particleCount = snap.particleCount
                )
            }
            val created = withContext(Dispatchers.IO) { repository.getPage(newId) }
            _uiState.update {
                it.copy(
                    activePage = created ?: it.activePage,
                    showSaveAsDialog = false,
                    hasUnsavedChanges = false,
                    statusBanner = "Saved new blueprint \"${created?.name ?: name}\""
                )
            }
            scheduleLiveSessionSave()
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun setPagesSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showPagesSheet = visible) }
    }

    fun setMaterialSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showMaterialSheet = visible) }
    }

    fun setCreatePageDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showCreatePageDialog = visible) }
    }

    fun startEditingPage(page: SimulationPageEntity) {
        _uiState.update { it.copy(pageBeingEdited = page) }
    }

    fun dismissEditPage() {
        _uiState.update { it.copy(pageBeingEdited = null) }
    }

    fun requestDeletePage(page: SimulationPageEntity) {
        _uiState.update { it.copy(pagePendingDelete = page) }
    }

    fun dismissDeletePage() {
        _uiState.update { it.copy(pagePendingDelete = null) }
    }

    fun inspectMaterialInfo(material: MaterialType?) {
        inspectMaterialId(material?.id)
    }

    fun inspectMaterialId(materialId: Byte?) {
        _uiState.update {
            it.copy(
                inspectMaterialId = materialId,
                inspectMaterial = materialId?.let { id -> MaterialCatalog.enumOrNull(id) ?: MaterialType.CUSTOM_FUEL_1 }
            )
        }
    }

    fun setAutoPourSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showAutoPourSheet = visible) }
    }

    fun setAutoPowderMixSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showAutoPowderMixSheet = visible) }
    }

    fun selectQuickCategory(category: MaterialCategory?) {
        _uiState.update { it.copy(selectedQuickCategory = category) }
    }

    fun setCustomFuelSheetVisible(visible: Boolean, initialSlotId: Byte? = null) {
        _uiState.update { cur ->
            val nextDraft = if (visible && initialSlotId != null) {
                if (cur.customFuelDraft.activeSlotId == initialSlotId && !cur.customFuelDraft.creatingNew) {
                    cur.customFuelDraft
                } else {
                    val found = CustomFuelRegistry.getSpec(initialSlotId) ?: cur.customFuelSpecs.first()
                    val updated = CustomFuelDraft(activeSlotId = found.slotId, creatingNew = false, spec = found)
                    MixerDraftsStore.saveCustomFuelDraft(getApplication(), updated)
                    updated
                }
            } else {
                cur.customFuelDraft
            }
            cur.copy(
                showCustomFuelSheet = visible,
                customFuelEditingSlotId = if (visible) initialSlotId else null,
                customFuelDraft = nextDraft
            )
        }
    }

    fun setScriptSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showScriptSheet = visible) }
    }

    fun updateAutoPourDraft(draft: AutoPourDraft) {
        _uiState.update { it.copy(autoPourDraft = draft) }
        MixerDraftsStore.saveAutoPourDraft(getApplication(), draft)
    }

    fun resetAutoPourDraft() {
        val fresh = AutoPourDraft()
        updateAutoPourDraft(fresh)
    }

    fun updateCustomFuelDraft(draft: CustomFuelDraft) {
        _uiState.update { it.copy(customFuelDraft = draft) }
        MixerDraftsStore.saveCustomFuelDraft(getApplication(), draft)
    }

    fun resetCustomFuelDraft() {
        val cur = _uiState.value.customFuelDraft
        val freshSpec = CustomFuelRegistry.getSpec(cur.activeSlotId)
            ?: CustomFuelRegistry.getAllSpecs().first()
        val fresh = CustomFuelDraft(activeSlotId = freshSpec.slotId, creatingNew = false, spec = freshSpec)
        updateCustomFuelDraft(fresh)
    }

    fun updatePowderMixDraft(draft: PowderMixDraft) {
        _uiState.update { it.copy(powderMixDraft = draft) }
        MixerDraftsStore.savePowderMixDraft(getApplication(), draft)
    }

    fun resetPowderMixDraft() {
        val fresh = PowderMixDraft()
        updatePowderMixDraft(fresh)
    }

    fun updateScriptDraftText(text: String) {
        _uiState.update { it.copy(scriptDraftText = text) }
        MixerDraftsStore.saveScriptDraftText(getApplication(), text)
    }

    fun resetScriptDraftText() {
        updateScriptDraftText(FluidesScriptSamples.DEFAULT_SCRIPT)
    }

    fun saveCurrentScript(scriptText: String) {
        val parsed = FluidesScriptParser.parse(scriptText)
        val firstBlock = parsed.blocks.firstOrNull()
        val derivedName = firstBlock?.name?.takeIf { it.isNotBlank() }
            ?: firstBlock?.kind?.label?.let { "$it Script" }
            ?: "Custom Script #${_uiState.value.savedScripts.size + 1}"
        val existingIdx = _uiState.value.savedScripts.indexOfFirst {
            it.name.equals(derivedName, ignoreCase = true)
        }
        val nextList = _uiState.value.savedScripts.toMutableList()
        if (existingIdx >= 0) {
            nextList[existingIdx] = nextList[existingIdx].copy(
                scriptText = scriptText,
                updatedAt = System.currentTimeMillis()
            )
        } else {
            nextList.add(
                0,
                SavedFluidesScript(
                    id = "script_${System.currentTimeMillis()}",
                    name = derivedName,
                    scriptText = scriptText
                )
            )
        }
        MixerDraftsStore.saveScriptsList(getApplication(), nextList)
        _uiState.update {
            it.copy(
                savedScripts = nextList,
                statusBanner = "Saved script \"$derivedName\""
            )
        }
    }

    fun deleteSavedScript(id: String) {
        val nextList = _uiState.value.savedScripts.filterNot { it.id == id }
        MixerDraftsStore.saveScriptsList(getApplication(), nextList)
        _uiState.update {
            it.copy(
                savedScripts = nextList,
                statusBanner = "Deleted saved script"
            )
        }
    }

    fun runFluidesScript(scriptText: String) {
        updateScriptDraftText(scriptText)
        val parsed = FluidesScriptParser.parse(scriptText)
        if (!parsed.isValid) {
            val firstErr = parsed.diagnostics.firstOrNull()?.message ?: "Invalid script syntax"
            _uiState.update { it.copy(statusBanner = "Script error: $firstErr") }
            return
        }

        val app = getApplication<Application>()
        val summaryParts = mutableListOf<String>()

        for (block in parsed.blocks) {
            when (block.kind) {
                ScriptBlockKind.POWDER -> {
                    val entries: List<Pair<MaterialType, Int>> = if (block.ingredients.isEmpty()) {
                        block.baseMaterialId?.let { baseId ->
                            val mat = MaterialType.fromId(baseId)
                            if (mat.phase == PhaseState.POWDER) listOf(mat to (block.amount ?: 120)) else emptyList()
                        } ?: emptyList()
                    } else if (block.unit == ScriptAmountUnit.GRAMS) {
                        val rawSum = block.ingredients.sumOf { it.quantity }.coerceAtLeast(1)
                        val scale = if (rawSum > 1200) 1200.0 / rawSum else 1.0
                        block.ingredients.map {
                            MaterialType.fromId(it.materialId) to (it.quantity * scale).roundToInt().coerceAtLeast(1)
                        }
                    } else {
                        val targetGrains = (block.amount ?: 240).coerceIn(20, 1200)
                        val pcts = PowderRecipeRegistry.computeNormalizedPercentages(block.ingredients.map { it.quantity })
                        block.ingredients.mapIndexed { idx, entry ->
                            val grains = ((targetGrains * pcts[idx]) / 100f).roundToInt().coerceAtLeast(1)
                            MaterialType.fromId(entry.materialId) to grains
                        }
                    }
                    if (entries.isEmpty()) continue
                    val mixName = block.name?.takeIf { it.isNotBlank() } ?: "Script Powder"
                    val flameHint = if (block.flameabilityXX != null && block.flameabilityYY != null) {
                        "${block.flameabilityXX.toString().padStart(2, '0')}/${block.flameabilityYY.toString().padStart(2, '0')}"
                    } else null
                    val existingCustom = PowderRecipeRegistry.customRecipes().firstOrNull {
                        it.name.equals(mixName, ignoreCase = true)
                    }
                    val recipe = if (block.saveItem != false) {
                        saveCustomPowderRecipe(
                            id = existingCustom?.id,
                            name = mixName,
                            entries = entries,
                            customColorArgb = block.colorArgb,
                            flameabilityHint = flameHint
                        )
                    } else {
                        PowderRecipeRegistry.buildCustomRecipe(
                            id = existingCustom?.id ?: "script_${System.currentTimeMillis()}",
                            name = mixName,
                            entries = entries,
                            customColorArgb = block.colorArgb,
                            flameabilityHint = flameHint
                        )
                    }
                    val dispenseMode = when {
                        block.mode.equals("pocketed", ignoreCase = true) ||
                            block.mode.equals("layered", ignoreCase = true) -> PowderDispenseMode.POCKETED
                        block.craftOnMix == false || block.mode.equals("raw", ignoreCase = true) -> PowderDispenseMode.RAW
                        else -> PowderDispenseMode.CRAFT
                    }
                    val draft = PowderMixDraft.fromRecipe(recipe).copy(
                        autoCraftOnMix = dispenseMode == PowderDispenseMode.CRAFT,
                        dispenseMode = dispenseMode
                    )
                    updatePowderMixDraft(draft)
                    if (block.spawnNow != false) {
                        startAutoPowderMix(
                            mixName = recipe.name,
                            entries = entries,
                            autoCraftOnMix = draft.autoCraftOnMix,
                            dispenseMode = dispenseMode,
                            centerXOverride = block.posX,
                            startYOverride = block.posY
                        )
                    }
                    summaryParts += "Powder \"$mixName\""
                }

                ScriptBlockKind.FLUID_MIX -> {
                    val pourItems = block.ingredients.mapNotNull { entry ->
                        val matId = entry.materialId
                        if (MaterialCatalog.phase(matId) != PhaseState.LIQUID) return@mapNotNull null
                        val ml = when (block.unit) {
                            ScriptAmountUnit.LITERS -> (entry.quantity * 1000).coerceIn(250, 60000)
                            ScriptAmountUnit.MILLILITERS -> entry.quantity.coerceIn(250, 60000)
                            ScriptAmountUnit.GRAMS -> (entry.quantity * 100).coerceIn(250, 60000)
                            ScriptAmountUnit.PERCENT -> {
                                val totalBatchMl = (block.amount ?: 30000).coerceIn(500, 120000)
                                val sumPct = block.ingredients.sumOf { it.quantity }.coerceAtLeast(1)
                                ((totalBatchMl.toLong() * entry.quantity) / sumPct).toInt().coerceIn(250, 60000)
                            }
                        }
                        AutoPourItem(materialId = matId, amountMl = ml)
                    }
                    if (pourItems.isNotEmpty()) {
                        val preBlended = block.mode != "sequential"
                        updateAutoPourDraft(
                            AutoPourDraft(
                                items = pourItems.map { AutoPourDraftEntry(it.materialId, it.amountMl) },
                                preBlended = preBlended
                            )
                        )
                        startAutoPourMix(
                            items = pourItems,
                            preBlended = preBlended,
                            centerXOverride = block.posX,
                            startYOverride = block.posY
                        )
                        summaryParts += "FluidMix (${pourItems.size} fluids)"
                    }
                }

                ScriptBlockKind.FLUID -> {
                    val fluidName = block.name?.takeIf { it.isNotBlank() } ?: "Script Fluid"
                    val existingSpec = CustomFuelRegistry.getAllSpecs().firstOrNull {
                        it.name.equals(fluidName, ignoreCase = true)
                    }
                    val targetSlot = existingSpec?.slotId
                        ?: CustomFuelRegistry.allocateNextSlotId()
                        ?: 46.toByte()

                    val liquidIngs = block.ingredients.filter { MaterialCatalog.phase(it.materialId) == PhaseState.LIQUID }
                    var spec = when {
                        block.baseMaterialId != null -> {
                            CustomFuelRegistry.specFromBaseMaterial(block.baseMaterialId, targetSlot, fluidName)
                        }
                        liquidIngs.isNotEmpty() -> {
                            val totalW = liquidIngs.sumOf { it.quantity }.coerceAtLeast(1).toFloat()
                            val dominant = liquidIngs.maxByOrNull { it.quantity }!!.materialId
                            val domSpec = CustomFuelRegistry.specFromBaseMaterial(dominant, targetSlot, fluidName)
                            var sumDens = 0f
                            var sumVisc = 0f
                            var sumFlash = 0f
                            var sumBurn = 0f
                            var sumBoil = 0f
                            var sumFreeze = 0f
                            var sumDefT = 0f
                            var sumCp = 0f
                            var sumCond = 0f
                            var anyFlammable = false
                            var rSum = 0f
                            var gSum = 0f
                            var bSum = 0f
                            liquidIngs.forEach { e ->
                                val w = e.quantity / totalW
                                val sub = CustomFuelRegistry.specFromBaseMaterial(e.materialId, targetSlot, fluidName)
                                sumDens += sub.density * w
                                sumVisc += sub.viscosity * w
                                sumFlash += sub.flashPointC * w
                                sumBurn += sub.burnRatePerTick * w
                                sumBoil += sub.boilingPointC * w
                                sumFreeze += (sub.freezingPointC ?: -40f) * w
                                sumDefT += sub.defaultTempC * w
                                sumCp += sub.specificHeat * w
                                sumCond += sub.thermalConductivity * w
                                if (sub.isFlammable) anyFlammable = true
                                rSum += ((sub.baseColor ushr 16) and 0xFF) * w
                                gSum += ((sub.baseColor ushr 8) and 0xFF) * w
                                bSum += (sub.baseColor and 0xFF) * w
                            }
                            val blendedColor = (0xFF shl 24) or
                                (rSum.roundToInt().coerceIn(0, 255) shl 16) or
                                (gSum.roundToInt().coerceIn(0, 255) shl 8) or
                                bSum.roundToInt().coerceIn(0, 255)
                            domSpec.copy(
                                name = fluidName,
                                baseColor = blendedColor,
                                accentColor = FluidesScriptParser.brightenColor(blendedColor),
                                density = sumDens.coerceIn(0.12f, 14.0f),
                                viscosity = sumVisc.roundToInt().coerceIn(1, 10),
                                flashPointC = sumFlash,
                                burnRatePerTick = if (anyFlammable) sumBurn.coerceAtLeast(0.02f) else 0f,
                                isFlammable = anyFlammable,
                                boilingPointC = sumBoil,
                                freezingPointC = sumFreeze,
                                defaultTempC = sumDefT,
                                specificHeat = sumCp.coerceIn(0.1f, 6.0f),
                                thermalConductivity = sumCond.coerceIn(0.02f, 0.98f)
                            )
                        }
                        existingSpec != null -> existingSpec.copy(name = fluidName)
                        else -> CustomFuelRegistry.specFromBaseMaterial(MaterialType.KEROSENE.id, targetSlot, fluidName)
                    }

                    val col = block.colorArgb
                    if (col != null) {
                        spec = spec.copy(
                            baseColor = col,
                            accentColor = block.accentArgb ?: FluidesScriptParser.brightenColor(col)
                        )
                    } else if (block.accentArgb != null) {
                        spec = spec.copy(accentColor = block.accentArgb)
                    }

                    val effectiveBurn = when {
                        block.flammable == false -> 0f
                        block.flameabilityXX != null -> FlameabilityMath.burnRateForXX(block.flameabilityXX)
                        else -> spec.burnRatePerTick
                    }
                    val effectiveFlash = when {
                        block.flashPointC != null -> block.flashPointC
                        block.flameabilityYY != null -> FlameabilityMath.flashPointForYY(block.flameabilityYY)
                        else -> spec.flashPointC
                    }
                    val effectiveFlammable = block.flammable
                        ?: if (block.flameabilityXX != null || block.flameabilityYY != null) true else spec.isFlammable

                    spec = spec.copy(
                        formula = block.formula ?: spec.formula,
                        density = block.density ?: spec.density,
                        viscosity = block.viscosity ?: spec.viscosity,
                        isFlammable = effectiveFlammable,
                        burnRatePerTick = if (effectiveFlammable) effectiveBurn.coerceAtLeast(0.0002f) else 0f,
                        flashPointC = effectiveFlash,
                        autoIgnitionC = block.autoIgnitionC ?: spec.autoIgnitionC.coerceAtLeast(effectiveFlash + 25f),
                        boilingPointC = block.boilingPointC ?: spec.boilingPointC,
                        freezingPointC = block.freezingPointC ?: spec.freezingPointC,
                        combustionTempC = block.burnTempC ?: spec.combustionTempC,
                        defaultTempC = block.defaultTempC ?: spec.defaultTempC,
                        specificHeat = block.specificHeat ?: spec.specificHeat,
                        thermalConductivity = block.thermalConductivity ?: spec.thermalConductivity,
                        flameColorStyle = block.flameColorStyle ?: spec.flameColorStyle,
                        miscibility = block.miscibility ?: spec.miscibility,
                        isOxidizer = block.isOxidizer ?: spec.isOxidizer,
                        producesSmoke = block.producesSmoke ?: spec.producesSmoke,
                        isRocketPropellant = block.isRocketPropellant ?: spec.isRocketPropellant,
                        isCustomized = true
                    )

                    val savedSpec = if (existingSpec != null) {
                        CustomFuelRegistry.updateSpec(app, spec)
                        spec
                    } else {
                        CustomFuelRegistry.createNewSpec(app, spec)
                    }
                    val equippedEnum = MaterialCatalog.enumOrNull(savedSpec.slotId) ?: MaterialType.CUSTOM_FUEL_1
                    val nextDraft = CustomFuelDraft(
                        activeSlotId = savedSpec.slotId,
                        creatingNew = false,
                        spec = savedSpec
                    )
                    MixerDraftsStore.saveCustomFuelDraft(app, nextDraft)
                    _uiState.update {
                        it.copy(
                            customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                            customFuelsVersion = it.customFuelsVersion + 1,
                            customFuelDraft = nextDraft,
                            selectedMaterial = equippedEnum,
                            selectedMaterialId = savedSpec.slotId,
                            lastDispensableMaterial = equippedEnum,
                            lastDispensableMaterialId = savedSpec.slotId,
                            toolMode = ToolMode.PEN
                        )
                    }
                    if (block.spawnNow == true || block.posX != null || block.amount != null) {
                        val defaultSpawnY = (engine.height * 0.11f).roundToInt().coerceIn(2, engine.height - 1)
                        val sx = (block.posX ?: (engine.width / 2)).coerceIn(0, engine.width - 1)
                        val sy = (block.posY ?: defaultSpawnY).coerceIn(0, engine.height - 1)
                        val rad = (block.radius ?: 5).toFloat().coerceIn(1f, 16f)
                        synchronized(engineLock) {
                            engine.paintDisc(sx, sy, rad, savedSpec.slotId)
                        }
                    }
                    summaryParts += "Fluid \"${savedSpec.name}\""
                }

                ScriptBlockKind.TAP -> {
                    val dispenseId = block.baseMaterialId
                        ?: block.ingredients.firstOrNull()?.materialId
                        ?: _uiState.value.lastDispensableMaterialId
                    val phase = MaterialCatalog.phase(dispenseId)
                    if (phase == PhaseState.LIQUID || phase == PhaseState.POWDER) {
                        val defaultTapY = (engine.height * 0.11f).roundToInt().coerceIn(2, engine.height - 1)
                        val tx = (block.posX ?: (engine.width / 2)).coerceIn(0, engine.width - 1)
                        val ty = (block.posY ?: defaultTapY).coerceIn(0, engine.height - 1)
                        val rad = (block.radius ?: 2).toFloat().coerceIn(0f, 8f)
                        synchronized(engineLock) {
                            engine.paintTapDisc(tx, ty, rad, dispenseId)
                        }
                        summaryParts += "Tap (${MaterialCatalog.displayName(dispenseId).substringBefore(" (")})"
                    }
                }

                ScriptBlockKind.SOLID, ScriptBlockKind.SCENE -> {
                    val matId = block.baseMaterialId ?: block.ingredients.firstOrNull()?.materialId
                    if (matId == MaterialType.CONCRETE.id || (block.colorArgb != null && matId == null)) {
                        block.colorArgb?.let { BlockConfigRegistry.updateConcreteColor(app, it) }
                    }
                    if (matId == MaterialType.EXPLODER.id || block.power != null || block.sensitivity != null) {
                        BlockConfigRegistry.updateExploderConfig(
                            app,
                            block.power ?: BlockConfigRegistry.exploderPower,
                            block.sensitivity ?: BlockConfigRegistry.exploderSensitivity
                        )
                    }
                    val targetDrawId = matId ?: if (block.power != null || block.sensitivity != null) {
                        MaterialType.EXPLODER.id
                    } else if (block.colorArgb != null) {
                        MaterialType.CONCRETE.id
                    } else null
                    if (targetDrawId != null && (block.posX != null || block.spawnNow != false)) {
                        val sx = (block.posX ?: (engine.width / 2)).coerceIn(0, engine.width - 1)
                        val sy = (block.posY ?: (engine.height / 2)).coerceIn(0, engine.height - 1)
                        val rad = (block.radius ?: 6).toFloat().coerceIn(0f, 24f)
                        synchronized(engineLock) {
                            engine.paintDisc(sx, sy, rad, targetDrawId)
                            block.defaultTempC?.let { customT ->
                                for (dy in -rad.roundToInt()..rad.roundToInt()) {
                                    for (dx in -rad.roundToInt()..rad.roundToInt()) {
                                        val px = sx + dx
                                        val py = sy + dy
                                        if (px in 0 until engine.width && py in 0 until engine.height) {
                                            engine.temps[py * engine.width + px] = customT
                                        }
                                    }
                                }
                            }
                        }
                        summaryParts += MaterialCatalog.displayName(targetDrawId).substringBefore(" (")
                    }
                }
            }
        }

        synchronized(engineLock) {
            engine.markAllRowsDirty()
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        renderFrameTick.longValue = renderFrameTick.longValue + 1L

        _uiState.update {
            it.copy(
                showScriptSheet = false,
                blockConfigsVersion = it.blockConfigsVersion + 1,
                hasUnsavedChanges = true,
                frameTick = it.frameTick + 1L,
                statusBanner = if (summaryParts.isNotEmpty()) {
                    "Script applied: ${summaryParts.joinToString(", ")}"
                } else {
                    "Script executed"
                }
            )
        }
        scheduleLiveSessionSave(debounceMs = 200L)
    }

    fun setHelpSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showHelpSheet = visible) }
    }

    fun setConcreteColorDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showConcreteColorDialog = visible) }
    }

    fun updateConcreteColor(baseColor: Int) {
        BlockConfigRegistry.updateConcreteColor(getApplication(), baseColor)
        synchronized(engineLock) {
            engine.markAllRowsDirty()
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                selectedMaterial = MaterialType.CONCRETE,
                selectedMaterialId = MaterialType.CONCRETE.id,
                toolMode = ToolMode.PEN,
                showConcreteColorDialog = false,
                blockConfigsVersion = it.blockConfigsVersion + 1,
                frameTick = it.frameTick + 1L,
                statusBanner = "Solid Concrete color updated"
            )
        }
    }

    fun resetConcreteColor() {
        BlockConfigRegistry.resetConcreteColor(getApplication())
        synchronized(engineLock) {
            engine.markAllRowsDirty()
            engine.renderPixels()
            publishEnginePixelsLocked()
        }
        if (!glBridge.isAttached) renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                blockConfigsVersion = it.blockConfigsVersion + 1,
                frameTick = it.frameTick + 1L,
                statusBanner = "Solid Concrete reset to default gray"
            )
        }
    }

    fun setExploderConfigDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showExploderConfigDialog = visible) }
    }

    fun updateExploderConfig(power: Int, sensitivity: Int) {
        BlockConfigRegistry.updateExploderConfig(getApplication(), power, sensitivity)
        _uiState.update {
            it.copy(
                selectedMaterial = MaterialType.EXPLODER,
                selectedMaterialId = MaterialType.EXPLODER.id,
                toolMode = ToolMode.PEN,
                showExploderConfigDialog = false,
                blockConfigsVersion = it.blockConfigsVersion + 1,
                statusBanner = "Exploder tuned: Power $power/10 • Sensitivity $sensitivity/10"
            )
        }
    }

    fun startFromHome() {
        _uiState.update { it.copy(showHomeMenu = false) }
        scheduleLiveSessionSave()
    }

    fun openProjectFromHome(page: SimulationPageEntity) {
        viewModelScope.launch {
            val fresh = withContext(Dispatchers.IO) { repository.getPage(page.id) } ?: page
            loadPageIntoEngine(fresh)
            _uiState.update {
                it.copy(
                    showHomeMenu = false,
                    showPagesSheet = false
                )
            }
            scheduleLiveSessionSave()
        }
    }

    fun returnToHomeMenu() {
        _uiState.update {
            it.copy(
                showHomeMenu = true,
                showPagesSheet = false,
                showMaterialSheet = false,
                showAutoPourSheet = false,
                showAutoPowderMixSheet = false,
                showCustomFuelSheet = false,
                showScriptSheet = false,
                showSaveAsDialog = false,
                showConcreteColorDialog = false,
                showExploderConfigDialog = false
            )
        }
        scheduleLiveSessionSave()
    }

    fun notifyHelpContextCopied() {
        _uiState.update {
            it.copy(statusBanner = "Help context copied to clipboard")
        }
    }

    fun setHomeSettingsDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showHomeSettingsDialog = visible) }
    }

    fun exportSingleCustomFluid(spec: CustomFuelSpec, uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    val payload = BackupCodec.exportSingleCustomFluid(spec)
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } != null
                } catch (_: Exception) {
                    false
                }
            }
            _uiState.update {
                it.copy(
                    statusBanner = if (success) "Exported custom fluid \"${spec.name}\"" else "Could not export custom fluid"
                )
            }
        }
    }

    fun exportSingleCustomPowder(recipe: PowderRecipe, uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    val payload = BackupCodec.exportSingleCustomPowder(recipe)
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } != null
                } catch (_: Exception) {
                    false
                }
            }
            _uiState.update {
                it.copy(
                    statusBanner = if (success) "Exported custom powder \"${recipe.name}\"" else "Could not export custom powder"
                )
            }
        }
    }

    fun exportFullAppMetadata(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val active = _uiState.value.activePage
            val liveSnapshotPage = if (!_uiState.value.showHomeMenu && active != null) {
                withContext(Dispatchers.Default) { snapshotEngineForExport(active) }
            } else {
                null
            }
            val success = withContext(Dispatchers.IO) {
                try {
                    val allPages = repository.getAllPagesSnapshot().map { p ->
                        if (liveSnapshotPage != null && p.id == liveSnapshotPage.id) liveSnapshotPage else p
                    }
                    val payload = BackupCodec.exportFullAppMetadata(
                        context = app,
                        pages = allPages,
                        activePageName = active?.name
                    )
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } != null
                } catch (_: Exception) {
                    false
                }
            }
            _uiState.update {
                it.copy(
                    statusBanner = if (success) "Exported full app metadata backup" else "Could not export app backup"
                )
            }
        }
    }

    fun importBackupOrItem(
        uri: Uri,
        contentResolver: ContentResolver,
        openProjectIfSingle: Boolean = false
    ) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val parsed = withContext(Dispatchers.IO) {
                try {
                    val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: return@withContext null
                    BackupCodec.parseAnyImport(text, app)
                } catch (_: Exception) {
                    null
                }
            }

            when (parsed) {
                null -> {
                    _uiState.update { it.copy(statusBanner = "Invalid or unsupported Fluides backup file") }
                }
                is ParsedImportPayload.SingleCustomFluid -> {
                    val imported = CustomFuelRegistry.importSingleSpec(app, parsed.spec)
                    val nextDraft = CustomFuelDraft(activeSlotId = imported.slotId, creatingNew = false, spec = imported)
                    MixerDraftsStore.saveCustomFuelDraft(app, nextDraft)
                    val importedEnum = MaterialCatalog.enumOrNull(imported.slotId) ?: MaterialType.CUSTOM_FUEL_1
                    _uiState.update {
                        it.copy(
                            customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                            customFuelsVersion = it.customFuelsVersion + 1,
                            customFuelDraft = nextDraft,
                            selectedMaterial = importedEnum,
                            selectedMaterialId = imported.slotId,
                            lastDispensableMaterial = importedEnum,
                            lastDispensableMaterialId = imported.slotId,
                            statusBanner = "Imported custom fluid \"${imported.name}\""
                        )
                    }
                    scheduleLiveSessionSave()
                }
                is ParsedImportPayload.SingleCustomPowder -> {
                    val imported = PowderRecipeRegistry.importCustomRecipe(app, parsed.recipe)
                    val nextDraft = PowderMixDraft.fromRecipe(imported).copy(autoCraftOnMix = _uiState.value.powderMixDraft.autoCraftOnMix)
                    MixerDraftsStore.savePowderMixDraft(app, nextDraft)
                    _uiState.update {
                        it.copy(
                            powderRecipes = PowderRecipeRegistry.allRecipes(),
                            powderMixDraft = nextDraft,
                            statusBanner = "Imported custom powder \"${imported.name}\""
                        )
                    }
                }
                is ParsedImportPayload.SingleFludsProject -> {
                    val newId = withContext(Dispatchers.IO) { repository.importPage(parsed.page) }
                    val savedPage = withContext(Dispatchers.IO) { repository.getPage(newId) }
                    if (savedPage != null && openProjectIfSingle) {
                        loadPageIntoEngine(savedPage)
                        _uiState.update {
                            it.copy(
                                customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                                customFuelsVersion = it.customFuelsVersion + 1,
                                showHomeMenu = false,
                                statusBanner = "Imported \"${savedPage.name}\""
                            )
                        }
                        scheduleLiveSessionSave()
                    } else {
                        _uiState.update {
                            it.copy(
                                customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                                customFuelsVersion = it.customFuelsVersion + 1,
                                statusBanner = "Imported project \"${parsed.page.name}\""
                            )
                        }
                    }
                }
                is ParsedImportPayload.FullMetadataBackup -> {
                    val backup = parsed.backup
                    CustomFuelRegistry.replaceAllSpecs(app, backup.customFuels)
                    PowderRecipeRegistry.replaceAllCustomRecipes(app, backup.customPowders)
                    backup.blockConfigJson?.let { BlockConfigRegistry.restoreFromJsonObject(app, it) }
                    val restoredSpec = BlockConfigRegistry.canvasScaleSpec()
                    synchronized(engineLock) {
                        if (engine.width != restoredSpec.width || engine.height != restoredSpec.height) {
                            val nextEngine = FluidEngine(width = restoredSpec.width, height = restoredSpec.height)
                            engine = nextEngine
                            reallocateRenderBuffersLocked(nextEngine)
                        }
                    }
                    val restoredDrafts = backup.labDraftsJson
                        ?.let { MixerDraftsStore.restoreAllFromJsonObject(app, it) }
                        ?: MixerDraftsStore.loadAll(app)
                    app.getSharedPreferences("fluides_app_prefs", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("default_blank_page_v1", backup.defaultBlankPageSeeded)
                        .apply()

                    val restoredPages = withContext(Dispatchers.IO) {
                        if (backup.pages.isNotEmpty()) {
                            repository.replaceAllPages(backup.pages)
                        }
                        repository.getAllPagesSnapshot()
                    }
                    val targetActivePage = restoredPages.firstOrNull {
                        backup.activePageName != null && it.name.equals(backup.activePageName, ignoreCase = true)
                    } ?: restoredPages.firstOrNull()
                    if (targetActivePage != null) {
                        loadPageIntoEngine(targetActivePage)
                    }
                    _uiState.update {
                        it.copy(
                            showHomeSettingsDialog = false,
                            customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                            powderRecipes = PowderRecipeRegistry.allRecipes(),
                            autoPourDraft = restoredDrafts.autoPourDraft,
                            customFuelDraft = restoredDrafts.customFuelDraft,
                            powderMixDraft = restoredDrafts.powderMixDraft,
                            scriptDraftText = restoredDrafts.scriptDraftText,
                            savedScripts = restoredDrafts.savedScripts,
                            customFuelsVersion = it.customFuelsVersion + 1,
                            blockConfigsVersion = it.blockConfigsVersion + 1,
                            alkaliVaporSensitivityEnabled = BlockConfigRegistry.alkaliVaporSensitivityEnabled,
                            canvasSizeScale = BlockConfigRegistry.canvasSizeScale,
                            canvasGridWidth = engine.width,
                            canvasGridHeight = engine.height,
                            statusBanner = "Restored backup: ${restoredPages.size} projects, ${backup.customFuels.count { f -> f.isCustomized }} fluids, ${backup.customPowders.size} mixes"
                        )
                    }
                    scheduleLiveSessionSave()
                }
            }
        }
    }

    fun exportProjectFluds(page: SimulationPageEntity, uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            val exportTarget = if (!_uiState.value.showHomeMenu && page.id == _uiState.value.activePage?.id) {
                withContext(Dispatchers.Default) { snapshotEngineForExport(page) }
            } else {
                page
            }
            val success = withContext(Dispatchers.IO) {
                try {
                    val payload = GridCodec.exportFluds(exportTarget)
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } != null
                } catch (_: Exception) {
                    false
                }
            }
            _uiState.update {
                it.copy(
                    statusBanner = if (success) "Exported \"${exportTarget.name}.fluds\"" else "Could not export .fluds file"
                )
            }
        }
    }

    fun importProjectFluds(uri: Uri, contentResolver: ContentResolver, openImmediately: Boolean = true) {
        importBackupOrItem(uri, contentResolver, openProjectIfSingle = openImmediately)
    }

    fun saveCustomFuel(spec: CustomFuelSpec, saveAsNew: Boolean = false) {
        val app = getApplication<Application>()
        val savedSpec: CustomFuelSpec = if (saveAsNew) {
            CustomFuelRegistry.createNewSpec(app, spec)
        } else {
            CustomFuelRegistry.updateSpec(app, spec)
            spec.copy(isCustomized = true)
        }
        val equippedId = savedSpec.slotId
        val equippedEnum = MaterialCatalog.enumOrNull(equippedId) ?: MaterialType.CUSTOM_FUEL_1
        val savedDraft = CustomFuelDraft(activeSlotId = equippedId, creatingNew = false, spec = savedSpec)
        MixerDraftsStore.saveCustomFuelDraft(app, savedDraft)
        _uiState.update {
            it.copy(
                customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                customFuelsVersion = it.customFuelsVersion + 1,
                customFuelDraft = savedDraft,
                selectedMaterial = equippedEnum,
                selectedMaterialId = equippedId,
                lastDispensableMaterial = equippedEnum,
                lastDispensableMaterialId = equippedId,
                toolMode = ToolMode.PEN,
                showCustomFuelSheet = false,
                customFuelEditingSlotId = null,
                statusBanner = "Custom fluid \"${savedSpec.name}\" saved & equipped"
            )
        }
        scheduleLiveSessionSave()
    }

    fun deleteCustomFuel(slotId: Byte) {
        val app = getApplication<Application>()
        if (!CustomFuelRegistry.deleteSpec(app, slotId)) return
        val fallbackSpec = CustomFuelRegistry.getSpec(43) ?: CustomFuelRegistry.getAllSpecs().first()
        _uiState.update { state ->
            val resetSelection = state.selectedMaterialId == slotId
            val nextId = if (resetSelection) MaterialType.CUSTOM_FUEL_1.id else state.selectedMaterialId
            val nextEnum = if (resetSelection) MaterialType.CUSTOM_FUEL_1 else state.selectedMaterial
            val nextDraft = if (state.customFuelDraft.activeSlotId == slotId) {
                CustomFuelDraft(activeSlotId = fallbackSpec.slotId, creatingNew = false, spec = fallbackSpec)
            } else {
                state.customFuelDraft
            }
            MixerDraftsStore.saveCustomFuelDraft(app, nextDraft)
            state.copy(
                customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                customFuelsVersion = state.customFuelsVersion + 1,
                customFuelDraft = nextDraft,
                selectedMaterial = nextEnum,
                selectedMaterialId = nextId,
                statusBanner = "Deleted custom fluid"
            )
        }
    }

    fun resetLegacyCustomFuels() {
        val app = getApplication<Application>()
        CustomFuelRegistry.resetLegacySlots(app)
        val curId = _uiState.value.customFuelDraft.activeSlotId
        val refreshed = CustomFuelRegistry.getSpec(curId) ?: CustomFuelRegistry.getAllSpecs().first()
        val nextDraft = CustomFuelDraft(activeSlotId = refreshed.slotId, creatingNew = false, spec = refreshed)
        MixerDraftsStore.saveCustomFuelDraft(app, nextDraft)
        _uiState.update {
            it.copy(
                customFuelSpecs = CustomFuelRegistry.getAllSpecs(),
                customFuelsVersion = it.customFuelsVersion + 1,
                customFuelDraft = nextDraft,
                statusBanner = "Reset default Blends A–D"
            )
        }
    }

    fun saveCustomPowderRecipe(
        id: String?,
        name: String,
        entries: List<Pair<MaterialType, Int>>,
        customColorArgb: Int? = null,
        flameabilityHint: String? = null
    ): PowderRecipe {
        val recipe = PowderRecipeRegistry.buildCustomRecipe(
            id = id ?: "custom_${System.currentTimeMillis()}",
            name = name,
            entries = entries,
            customColorArgb = customColorArgb,
            flameabilityHint = flameabilityHint
        )
        val saved = PowderRecipeRegistry.saveCustomRecipe(getApplication(), recipe)
        _uiState.update {
            it.copy(
                powderRecipes = PowderRecipeRegistry.allRecipes(),
                statusBanner = "Saved custom powder mix \"${saved.name}\""
            )
        }
        return saved
    }

    fun deleteCustomPowderRecipe(id: String) {
        if (!PowderRecipeRegistry.deleteCustomRecipe(getApplication(), id)) return
        _uiState.update {
            it.copy(
                powderRecipes = PowderRecipeRegistry.allRecipes(),
                statusBanner = "Deleted custom powder mix"
            )
        }
    }

    fun stopAutoPourMix() {
        autoPourJob?.cancel()
        autoPourJob = null
        _uiState.update {
            it.copy(
                isAutoPouring = false,
                autoPourStatusText = null,
                statusBanner = "Auto-Dispenser stopped"
            )
        }
        scheduleLiveSessionSave()
    }

    fun startAutoPowderMix(recipe: PowderRecipe, totalGrains: Int, autoCraftOnMix: Boolean) {
        val countTotal = totalGrains.coerceIn(20, 1200)
        val ingredients = recipe.ingredients
        if (ingredients.isEmpty()) return

        val grainCounts = IntArray(ingredients.size)
        var assigned = 0
        for (i in ingredients.indices) {
            val c = (countTotal * ingredients[i].ratioPercent) / 100
            grainCounts[i] = c
            assigned += c
        }
        var remainder = countTotal - assigned
        var idx = 0
        while (remainder > 0) {
            grainCounts[idx % ingredients.size]++
            remainder--
            idx++
        }
        val exactEntries = ingredients.mapIndexed { i, ing -> ing.material to grainCounts[i] }
        startAutoPowderMix(
            mixName = recipe.name,
            entries = exactEntries,
            autoCraftOnMix = autoCraftOnMix,
            dispenseMode = if (autoCraftOnMix) PowderDispenseMode.CRAFT else PowderDispenseMode.RAW
        )
    }

    fun startAutoPowderMix(
        mixName: String,
        entries: List<Pair<MaterialType, Int>>,
        autoCraftOnMix: Boolean,
        dispenseMode: PowderDispenseMode = if (autoCraftOnMix) PowderDispenseMode.CRAFT else PowderDispenseMode.RAW,
        centerXOverride: Int? = null,
        startYOverride: Int? = null
    ) {
        val validEntries = entries.filter { it.first.phase == PhaseState.POWDER && it.second > 0 }
        if (validEntries.isEmpty()) return
        val countTotal = validEntries.sumOf { it.second }.coerceIn(1, 1500)
        val effectiveCraft = dispenseMode == PowderDispenseMode.CRAFT

        autoPourJob?.cancel()

        val dropQueue = ArrayDeque<MaterialType>(countTotal)
        val carrierMat = validEntries.maxWithOrNull(
            compareBy<Pair<MaterialType, Int>>(
                { it.second },
                {
                    val m = it.first
                    if (m == MaterialType.CHARCOAL_DUST || m == MaterialType.SMOKE_FLARE ||
                        m == MaterialType.WOOD_DUST || m == MaterialType.COAL_DUST ||
                        m == MaterialType.SAND || m == MaterialType.SOIL
                    ) 1 else 0
                }
            )
        )!!.first

        if (dispenseMode == PowderDispenseMode.POCKETED) {
            engine.buildPocketedDropSequence(validEntries).forEach { dropQueue.addLast(it) }
        } else {
            // Weighted Bresenham-like interleaving using exact per-powder grain counts so every scoop is uniformly mixed!
            val remaining = validEntries.map { it.second }.toIntArray()
            val accum = DoubleArray(validEntries.size)
            var totalLeft = remaining.sum()
            while (totalLeft > 0) {
                var bestIdx = -1
                var bestScore = -1.0
                for (i in validEntries.indices) {
                    if (remaining[i] > 0) {
                        accum[i] += validEntries[i].second.toDouble()
                        if (accum[i] > bestScore) {
                            bestScore = accum[i]
                            bestIdx = i
                        }
                    }
                }
                if (bestIdx < 0) break
                dropQueue.addLast(validEntries[bestIdx].first)
                remaining[bestIdx]--
                accum[bestIdx] -= countTotal.toDouble()
                totalLeft--
            }
        }

        _uiState.update {
            it.copy(
                showAutoPowderMixSheet = false,
                isAutoPouring = true,
                isRunning = true,
                autoPourStatusText = if (dispenseMode == PowderDispenseMode.POCKETED) {
                    "Layering pockets $mixName • $countTotal grains"
                } else {
                    "Mixing $mixName • $countTotal grains"
                }
            )
        }

        autoPourJob = viewModelScope.launch {
            var sweepTick = 0
            var pocketSeed = 0
            var pocketOffsetX = 0
            var inPocketCluster = false
            var stalledTicks = 0
            val centerX = (centerXOverride ?: (engine.width / 2)).coerceIn(8, engine.width - 9)
            val baseY = (startYOverride ?: 4).coerceIn(2, engine.height - 12)
            while (isActive && dropQueue.isNotEmpty()) {
                val batchSize = 12
                var placed = 0
                synchronized(engineLock) {
                    var attempts = 0
                    while (placed < batchSize && dropQueue.isNotEmpty() && attempts < batchSize * 3) {
                        attempts++
                        val mat = dropQueue.first()
                        val isPocketMinor = dispenseMode == PowderDispenseMode.POCKETED && mat != carrierMat
                        val offsetX: Int
                        val offsetY: Int
                        val swirlVx: Float
                        if (isPocketMinor) {
                            if (!inPocketCluster) {
                                pocketSeed++
                                pocketOffsetX = ((pocketSeed * 5) % 15) - 7
                                inPocketCluster = true
                            }
                            offsetX = pocketOffsetX + (attempts and 1)
                            offsetY = baseY + ((attempts shr 1) and 1)
                            swirlVx = 0f
                        } else {
                            inPocketCluster = false
                            offsetX = ((attempts * 5 + sweepTick * 3) % 15) - 7
                            offsetY = baseY + (attempts % 4)
                            swirlVx = (offsetX * -0.045f) + if ((sweepTick and 1) == 0) 0.10f else -0.10f
                        }
                        if (engine.spawnDropCell(
                                x = centerX + offsetX,
                                y = offsetY,
                                materialId = mat.id,
                                initVx = swirlVx,
                                initVy = 0.78f,
                                preventAutoCraft = !effectiveCraft
                            )
                        ) {
                            dropQueue.removeFirst()
                            placed++
                        }
                    }
                }
                if (placed == 0) {
                    stalledTicks++
                    if (stalledTicks >= 30) break
                } else {
                    stalledTicks = 0
                }
                sweepTick++
                _uiState.update {
                    it.copy(
                        autoPourStatusText = if (dropQueue.isEmpty()) {
                            "Settling $mixName..."
                        } else if (dispenseMode == PowderDispenseMode.POCKETED) {
                            "Pocket layering $mixName • ${dropQueue.size} grains left"
                        } else {
                            "Blending $mixName • ${dropQueue.size} grains left"
                        },
                        hasUnsavedChanges = true
                    )
                }
                delay(24L)
            }
            _uiState.update {
                it.copy(
                    isAutoPouring = false,
                    autoPourStatusText = null,
                    hasUnsavedChanges = true,
                    statusBanner = if (dropQueue.isEmpty()) {
                        when (dispenseMode) {
                            PowderDispenseMode.CRAFT -> "Auto-mixed & crafted $mixName ($countTotal grains)"
                            PowderDispenseMode.RAW -> "Dispensed exact powder mix $mixName ($countTotal grains)"
                            PowderDispenseMode.POCKETED -> "Layered pocketed $mixName ($countTotal grains)"
                        }
                    } else {
                        "Chamber full — dispensed ${countTotal - dropQueue.size}/$countTotal grains"
                    }
                )
            }
            scheduleLiveSessionSave()
        }
    }

    fun startAutoPourMix(
        items: List<AutoPourItem>,
        preBlended: Boolean,
        centerXOverride: Int? = null,
        startYOverride: Int? = null
    ) {
        val validItems = items.filter { it.amountMl > 0 }
        if (validItems.isEmpty()) return

        autoPourJob?.cancel()
        val dropQueue = ArrayDeque<Byte>()
        if (preBlended) {
            val remaining = validItems.map { millilitersToPx(it.amountMl) }.toIntArray()
            var totalRemaining = remaining.sum()
            var cursor = 0
            while (totalRemaining > 0) {
                if (remaining[cursor] > 0) {
                    dropQueue.addLast(validItems[cursor].materialId)
                    remaining[cursor]--
                    totalRemaining--
                }
                cursor = (cursor + 1) % validItems.size
            }
        } else {
            validItems.forEach { item ->
                val count = millilitersToPx(item.amountMl)
                repeat(count) {
                    dropQueue.addLast(item.materialId)
                }
            }
        }

        val totalBatchMl = validItems.sumOf { it.amountMl }
        val totalCells = dropQueue.size.coerceAtLeast(1)

        _uiState.update {
            it.copy(
                showAutoPourSheet = false,
                isAutoPouring = true,
                isRunning = true,
                autoPourStatusText = "Auto-Pouring ${formatFluidVolume(totalBatchMl)}..."
            )
        }

        autoPourJob = viewModelScope.launch {
            var sweepTick = 0
            var stalledTicks = 0
            val centerX = (centerXOverride ?: (engine.width / 2)).coerceIn(8, engine.width - 9)
            val baseY = (startYOverride ?: 4).coerceIn(2, engine.height - 12)
            while (isActive && dropQueue.isNotEmpty()) {
                val batchSize = 14
                var currentMatId: Byte? = null
                var placed = 0
                synchronized(engineLock) {
                    var attempts = 0
                    while (placed < batchSize && dropQueue.isNotEmpty() && attempts < batchSize * 3) {
                        attempts++
                        val matId = dropQueue.first()
                        currentMatId = matId
                        val offsetX = ((attempts * 5 + sweepTick * 3) % 13) - 6
                        val offsetY = baseY + (attempts % 4)
                        val swirlVx = (offsetX * -0.055f) + if ((sweepTick and 1) == 0) 0.14f else -0.14f
                        if (engine.spawnDropCell(centerX + offsetX, offsetY, matId, swirlVx, 0.85f)) {
                            dropQueue.removeFirst()
                            placed++
                        }
                    }
                }
                if (placed == 0) {
                    stalledTicks++
                    if (stalledTicks >= 30) break
                } else {
                    stalledTicks = 0
                }
                sweepTick++
                val remainingMl = pxToMilliliters(dropQueue.size)
                val labelMat = currentMatId?.let { MaterialCatalog.displayName(it).substringBefore(" (") } ?: "Mix"
                _uiState.update {
                    it.copy(
                        autoPourStatusText = if (dropQueue.isEmpty()) {
                            "Mixing ${formatFluidVolume(totalBatchMl)}..."
                        } else {
                            "Dropping $labelMat • ${formatFluidVolume(remainingMl)} left"
                        },
                        hasUnsavedChanges = true
                    )
                }
                delay(24L)
            }
            val dispensedPx = (totalCells - dropQueue.size).coerceAtLeast(0)
            _uiState.update {
                it.copy(
                    isAutoPouring = false,
                    autoPourStatusText = null,
                    hasUnsavedChanges = true,
                    statusBanner = if (dropQueue.isEmpty()) {
                        "Auto-poured ${formatFluidVolume(totalBatchMl)} ($totalCells px)"
                    } else {
                        "Chamber full — poured ${formatFluidVolume(pxToMilliliters(dispensedPx))} ($dispensedPx px)"
                    }
                )
            }
            scheduleLiveSessionSave()
        }
    }

    fun selectPage(page: SimulationPageEntity) {
        viewModelScope.launch {
            val fresh = withContext(Dispatchers.IO) { repository.getPage(page.id) } ?: page
            loadPageIntoEngine(fresh)
            _uiState.update {
                it.copy(
                    showPagesSheet = false,
                    statusBanner = "Loaded \"${fresh.name}\""
                )
            }
            scheduleLiveSessionSave()
        }
    }

    fun createNewPage(
        name: String,
        notes: String,
        scenario: PresetScenario,
        ambientTempC: Float,
        gravityScale: Float
    ) {
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) {
                repository.createPage(
                    name = name,
                    notes = notes,
                    scenario = scenario,
                    ambientTempC = ambientTempC,
                    gravityScale = gravityScale
                )
            }
            val created = withContext(Dispatchers.IO) { repository.getPage(id) }
            if (created != null) {
                loadPageIntoEngine(created)
            }
            _uiState.update {
                it.copy(
                    showCreatePageDialog = false,
                    showPagesSheet = false,
                    showHomeMenu = false,
                    statusBanner = "Created \"${created?.name ?: name}\""
                )
            }
            scheduleLiveSessionSave()
        }
    }

    fun saveEditedPageDetails(
        page: SimulationPageEntity,
        newName: String,
        newNotes: String,
        newAmbientTempC: Float,
        newGravityScale: Float
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.updatePageDetails(
                    id = page.id,
                    name = newName,
                    notes = newNotes,
                    ambientTempC = newAmbientTempC,
                    gravityScale = newGravityScale
                )
            }
            val updated = withContext(Dispatchers.IO) { repository.getPage(page.id) }
            val isActive = _uiState.value.activePage?.id == page.id
            if (isActive && updated != null) {
                synchronized(engineLock) {
                    engine.ambientTempC = updated.ambientTempC
                    engine.gravityScale = updated.gravityScale
                }
                _uiState.update {
                    it.copy(
                        activePage = updated,
                        ambientTempC = updated.ambientTempC,
                        gravityScale = updated.gravityScale,
                        pageBeingEdited = null,
                        statusBanner = "Updated \"${updated.name}\""
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        pageBeingEdited = null,
                        statusBanner = "Renamed to \"${updated?.name ?: newName}\""
                    )
                }
            }
            scheduleLiveSessionSave()
        }
    }

    fun confirmDeletePage() {
        val target = _uiState.value.pagePendingDelete ?: return
        viewModelScope.launch {
            val wasActive = _uiState.value.activePage?.id == target.id
            withContext(Dispatchers.IO) {
                repository.deletePage(target.id)
            }
            val remaining = repository.allPages.first()
            if (wasActive) {
                val fallback = remaining.firstOrNull() ?: run {
                    val id = withContext(Dispatchers.IO) {
                        repository.createPage(
                            name = "Chamber 01",
                            notes = "Fresh simulation page.",
                            scenario = PresetScenario.BLANK
                        )
                    }
                    withContext(Dispatchers.IO) { repository.getPage(id) }
                }
                if (fallback != null) {
                    loadPageIntoEngine(fallback)
                }
            }
            _uiState.update {
                it.copy(
                    pagePendingDelete = null,
                    statusBanner = "Deleted \"${target.name}\""
                )
            }
            scheduleLiveSessionSave()
        }
    }

    private suspend fun loadPageIntoEngine(page: SimulationPageEntity) {
        val targetSize: Int
        val targetW: Int
        val targetH: Int
        synchronized(engineLock) {
            targetSize = engine.size
            targetW = engine.width
            targetH = engine.height
        }
        val decoded = withContext(Dispatchers.Default) {
            GridCodec.decode(
                base64 = page.compressedGridBase64,
                expectedSize = targetSize,
                srcWidth = page.gridWidth,
                srcHeight = page.gridHeight,
                dstWidth = targetW,
                dstHeight = targetH
            )
        }
        val stats = withContext(Dispatchers.Default) {
            synchronized(engineLock) {
                engine.ambientTempC = page.ambientTempC
                engine.gravityScale = page.gravityScale
                if (decoded != null) {
                    engine.loadSnapshot(decoded.types, decoded.temps, decoded.life)
                } else {
                    engine.clear()
                }
                engine.renderPixels()
                publishEnginePixelsLocked()
                EngineStatsSnapshot(
                    activeParticles = engine.activeParticleCount,
                    liquidParticles = engine.liquidParticleCount,
                    avgTempC = engine.averageTempC,
                    maxTempC = engine.maxTempC
                )
            }
        }
        pourHideJob?.cancel()
        autoPourJob?.cancel()
        renderFrameTick.longValue = renderFrameTick.longValue + 1L
        _uiState.update {
            it.copy(
                activePage = page,
                ambientTempC = page.ambientTempC,
                gravityScale = page.gravityScale,
                isAutoPouring = false,
                autoPourStatusText = null,
                activeParticles = stats.activeParticles,
                totalFluidMl = pxToMilliliters(stats.liquidParticles),
                activePourPx = 0,
                activePourMl = 0,
                activePourMaterial = null,
                activePourMaterialId = null,
                avgTempC = stats.avgTempC,
                maxTempC = stats.maxTempC,
                probeSample = null,
                hasUnsavedChanges = false,
                frameTick = it.frameTick + 1L
            )
        }
    }
}

private data class EngineStatsSnapshot(
    val activeParticles: Int,
    val liquidParticles: Int,
    val avgTempC: Float,
    val maxTempC: Float
)

private data class EngineSaveSnapshot(
    val encoded: String,
    val particleCount: Int,
    val ambientTempC: Float,
    val gravityScale: Float,
    val width: Int,
    val height: Int
)
