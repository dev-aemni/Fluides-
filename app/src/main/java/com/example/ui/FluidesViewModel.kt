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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FluidesDatabase
import com.example.data.GridCodec
import com.example.data.PresetScenario
import com.example.data.SimulationPageEntity
import com.example.data.SimulationRepository
import com.example.simulation.BlockConfigRegistry
import com.example.simulation.BrushSizeScale
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.FluidEngine
import com.example.simulation.MaterialCategory
import com.example.simulation.MaterialType
import com.example.simulation.PhaseState
import com.example.simulation.PowderRecipe
import com.example.simulation.ProbeSample
import com.example.ui.components.AutoPourItem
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
    PROBE("Probe")
}

data class FluidesUiState(
    val activePage: SimulationPageEntity? = null,
    val selectedMaterial: MaterialType = MaterialType.KEROSENE,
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
    val showAutoPourSheet: Boolean = false,
    val showAutoPowderMixSheet: Boolean = false,
    val showCustomFuelSheet: Boolean = false,
    val showHomeMenu: Boolean = true,
    val showHelpSheet: Boolean = false,
    val selectedQuickCategory: MaterialCategory? = null,
    val isAutoPouring: Boolean = false,
    val autoPourStatusText: String? = null,
    val customFuelsVersion: Int = 0,
    val showConcreteColorDialog: Boolean = false,
    val showExploderConfigDialog: Boolean = false,
    val blockConfigsVersion: Int = 0
)

class FluidesViewModel(
    application: Application
) : AndroidViewModel(application), SensorEventListener {

    private val repository = SimulationRepository(
        FluidesDatabase.getInstance(application).simulationPageDao()
    )

    private val sensorManager = application.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val engine = FluidEngine()
    val renderBitmap: Bitmap = Bitmap.createBitmap(
        engine.renderWidth,
        engine.renderHeight,
        Bitmap.Config.ARGB_8888
    )
    private val pixelCopy = IntArray(engine.renderSize)
    private val engineLock = Any()

    val pages: StateFlow<List<SimulationPageEntity>> = repository.allPages
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _uiState = MutableStateFlow(FluidesUiState())
    val uiState: StateFlow<FluidesUiState> = _uiState.asStateFlow()
    private var pourHideJob: Job? = null
    private var autoPourJob: Job? = null

    private fun pxToMilliliters(px: Int): Int {
        if (px <= 0) return 0
        return ((px / 4.5f) * 1000.0f).roundToInt()
    }

    private fun millilitersToPx(ml: Int): Int {
        if (ml <= 0) return 0
        return ((ml / 1000.0f) * 4.5f).roundToInt().coerceAtLeast(1)
    }

    init {
        CustomFuelRegistry.loadFromPrefs(application)
        BlockConfigRegistry.loadFromPrefs(application)
        registerGravitySensor()
        viewModelScope.launch {
            val prefs = application.getSharedPreferences("fluides_app_prefs", Context.MODE_PRIVATE)
            val seededId = withContext(Dispatchers.IO) {
                repository.ensureSeeded()
            }
            var currentPages = repository.allPages.first()
            if (!prefs.getBoolean("default_blank_page_v1", false)) {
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
                prefs.edit().putBoolean("default_blank_page_v1", true).apply()
            }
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
        if (planarSq < 2.2f) {
            engine.gravityX = 0f
            engine.gravityY = 1f
        } else {
            val mag = sqrt(planarSq).coerceAtLeast(0.01f)
            engine.gravityX = (-ax / mag).coerceIn(-1f, 1f)
            engine.gravityY = (ay / mag).coerceIn(-1f, 1f)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onCleared() {
        sensorManager?.unregisterListener(this)
        super.onCleared()
    }

    private fun startSimulationLoop() {
        viewModelScope.launch {
            while (isActive) {
                val state = _uiState.value
                if (state.isRunning && !state.showHomeMenu) {
                    val frameStartNs = System.nanoTime()
                    val speed = state.speedMultiplier
                    val steps = if (speed < 1.0f) 1 else speed.toInt().coerceIn(1, 4)
                    val targetFrameMs = if (speed < 1.0f) 42L else 20L

                    val stats = withContext(Dispatchers.Default) {
                        synchronized(engineLock) {
                            repeat(steps) {
                                engine.step()
                            }
                            engine.renderPixels()
                            System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
                            EngineStatsSnapshot(
                                activeParticles = engine.activeParticleCount,
                                liquidParticles = engine.liquidParticleCount,
                                avgTempC = engine.averageTempC,
                                maxTempC = engine.maxTempC
                            )
                        }
                    }
                    renderBitmap.setPixels(
                        pixelCopy,
                        0,
                        engine.renderWidth,
                        0,
                        0,
                        engine.renderWidth,
                        engine.renderHeight
                    )
                    val currentProbe = state.probeSample?.let { p ->
                        synchronized(engineLock) { engine.sampleAt(p.gridX, p.gridY) }
                    }
                    _uiState.update {
                        it.copy(
                            activeParticles = stats.activeParticles,
                            totalFluidMl = pxToMilliliters(stats.liquidParticles),
                            avgTempC = stats.avgTempC,
                            maxTempC = stats.maxTempC,
                            probeSample = currentProbe,
                            frameTick = it.frameTick + 1L
                        )
                    }
                    val elapsedMs = (System.nanoTime() - frameStartNs) / 1_000_000L
                    delay((targetFrameMs - elapsedMs).coerceAtLeast(2L))
                } else {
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
                    System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
                    EngineStatsSnapshot(
                        activeParticles = engine.activeParticleCount,
                        liquidParticles = engine.liquidParticleCount,
                        avgTempC = engine.averageTempC,
                        maxTempC = engine.maxTempC
                    )
                }
            }
            renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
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
        when (state.toolMode) {
            ToolMode.PEN, ToolMode.ERASER -> {
                val isErase = state.toolMode == ToolMode.ERASER
                val addedPx: Int
                synchronized(engineLock) {
                    addedPx = engine.paintLine(
                        x0 = fromX,
                        y0 = fromY,
                        x1 = toX,
                        y1 = toY,
                        radiusCells = BrushSizeScale.radiusCellsForLevel(state.brushLevel),
                        material = state.selectedMaterial,
                        erase = isErase
                    )
                    if (!state.isRunning) {
                        engine.renderPixels()
                        System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
                    }
                }
                if (!state.isRunning) {
                    renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
                }
                val isLiquidPour = !isErase && state.selectedMaterial.phase == PhaseState.LIQUID
                if (isLiquidPour && addedPx > 0) {
                    pourHideJob?.cancel()
                    pourHideJob = viewModelScope.launch {
                        delay(1800L)
                        _uiState.update {
                            it.copy(
                                activePourPx = 0,
                                activePourMl = 0,
                                activePourMaterial = null
                            )
                        }
                    }
                }
                _uiState.update {
                    val basePourPx = if (isNewStroke || it.activePourMaterial != state.selectedMaterial) 0 else it.activePourPx
                    val nextPourPx = if (isLiquidPour) basePourPx + addedPx else 0
                    it.copy(
                        activePourPx = nextPourPx,
                        activePourMl = pxToMilliliters(nextPourPx),
                        activePourMaterial = if (isLiquidPour && nextPourPx > 0) state.selectedMaterial else it.activePourMaterial.takeIf { !isErase && !isNewStroke && nextPourPx > 0 },
                        hasUnsavedChanges = true,
                        frameTick = if (!state.isRunning) it.frameTick + 1L else it.frameTick
                    )
                }
            }
            ToolMode.PROBE -> {
                val sample = synchronized(engineLock) { engine.sampleAt(toX, toY) }
                _uiState.update { it.copy(probeSample = sample) }
            }
        }
    }

    fun dismissProbe() {
        _uiState.update { it.copy(probeSample = null) }
    }

    fun selectMaterial(material: MaterialType) {
        _uiState.update {
            it.copy(
                selectedMaterial = material,
                toolMode = ToolMode.PEN,
                showMaterialSheet = false
            )
        }
    }

    fun setToolMode(mode: ToolMode) {
        _uiState.update {
            it.copy(
                toolMode = mode,
                probeSample = if (mode != ToolMode.PROBE) null else it.probeSample
            )
        }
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
        _uiState.update { it.copy(isRunning = !it.isRunning) }
    }

    fun toggleSpeedQuick() {
        val current = _uiState.value.speedMultiplier
        val next = if (current == 1.0f) 2.0f else 1.0f
        _uiState.update { it.copy(speedMultiplier = next) }
    }

    fun setSpeedMultiplier(speed: Float) {
        _uiState.update { it.copy(speedMultiplier = speed.coerceIn(0.5f, 4.0f)) }
    }

    fun toggleThermalVision() {
        val next = !_uiState.value.thermalVision
        synchronized(engineLock) {
            engine.thermalVision = next
            if (!_uiState.value.isRunning) {
                engine.renderPixels()
                System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
            }
        }
        if (!_uiState.value.isRunning) {
            renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
        }
        _uiState.update {
            it.copy(
                thermalVision = next,
                frameTick = it.frameTick + 1L
            )
        }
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
            System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
        }
        renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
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
        _uiState.update { it.copy(inspectMaterial = material) }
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

    fun setCustomFuelSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showCustomFuelSheet = visible) }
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
            engine.renderPixels()
            System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
        }
        renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
        _uiState.update {
            it.copy(
                selectedMaterial = MaterialType.CONCRETE,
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
            engine.renderPixels()
            System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
        }
        renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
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
                toolMode = ToolMode.PEN,
                showExploderConfigDialog = false,
                blockConfigsVersion = it.blockConfigsVersion + 1,
                statusBanner = "Exploder tuned: Power $power/10 • Sensitivity $sensitivity/10"
            )
        }
    }

    fun startFromHome() {
        _uiState.update { it.copy(showHomeMenu = false) }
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
                showSaveAsDialog = false,
                showConcreteColorDialog = false,
                showExploderConfigDialog = false
            )
        }
    }

    fun notifyHelpContextCopied() {
        _uiState.update {
            it.copy(statusBanner = "Help context copied to clipboard")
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
        viewModelScope.launch {
            val importedEntity = withContext(Dispatchers.IO) {
                try {
                    val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: return@withContext null
                    GridCodec.importFluds(text)
                } catch (_: Exception) {
                    null
                }
            }
            if (importedEntity == null) {
                _uiState.update { it.copy(statusBanner = "Invalid or corrupted .fluds project file") }
                return@launch
            }
            val newId = withContext(Dispatchers.IO) { repository.importPage(importedEntity) }
            val savedPage = withContext(Dispatchers.IO) { repository.getPage(newId) }
            if (savedPage != null && openImmediately) {
                loadPageIntoEngine(savedPage)
                _uiState.update {
                    it.copy(
                        showHomeMenu = false,
                        statusBanner = "Imported \"${savedPage.name}\""
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusBanner = "Imported \"${importedEntity.name}\"")
                }
            }
        }
    }

    fun saveCustomFuel(spec: CustomFuelSpec) {
        CustomFuelRegistry.updateSpec(getApplication(), spec)
        val equipped = MaterialType.fromId(spec.slotId)
        _uiState.update {
            it.copy(
                customFuelsVersion = it.customFuelsVersion + 1,
                selectedMaterial = if (equipped != MaterialType.EMPTY) equipped else it.selectedMaterial,
                toolMode = ToolMode.PEN,
                showCustomFuelSheet = false,
                statusBanner = "Custom fuel \"${spec.name}\" saved & equipped"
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
    }

    fun startAutoPowderMix(recipe: PowderRecipe, totalGrains: Int, autoCraftOnMix: Boolean) {
        val countTotal = totalGrains.coerceIn(40, 800)
        val ingredients = recipe.ingredients
        if (ingredients.isEmpty()) return

        autoPourJob?.cancel()

        // Exact proportional grain counts matching recipe percentages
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

        // Interleave grains using weighted Bresenham-like distribution so every scoop is uniformly blended!
        val dropQueue = ArrayDeque<MaterialType>(countTotal)
        val remaining = grainCounts.copyOf()
        val accum = DoubleArray(ingredients.size)
        var totalLeft = remaining.sum()
        while (totalLeft > 0) {
            var bestIdx = -1
            var bestScore = -1.0
            for (i in ingredients.indices) {
                if (remaining[i] > 0) {
                    accum[i] += ingredients[i].ratioPercent.toDouble()
                    if (accum[i] > bestScore) {
                        bestScore = accum[i]
                        bestIdx = i
                    }
                }
            }
            if (bestIdx < 0) break
            dropQueue.addLast(ingredients[bestIdx].material)
            remaining[bestIdx]--
            accum[bestIdx] -= 100.0
            totalLeft--
        }

        _uiState.update {
            it.copy(
                showAutoPowderMixSheet = false,
                isAutoPouring = true,
                isRunning = true,
                autoPourStatusText = "Mixing ${recipe.name} • $countTotal grains"
            )
        }

        autoPourJob = viewModelScope.launch {
            var sweepTick = 0
            val centerX = engine.width / 2
            while (isActive && dropQueue.isNotEmpty()) {
                val batchSize = 12
                synchronized(engineLock) {
                    var placed = 0
                    var attempts = 0
                    while (placed < batchSize && dropQueue.isNotEmpty() && attempts < batchSize * 3) {
                        attempts++
                        val mat = dropQueue.first()
                        val offsetX = ((attempts * 5 + sweepTick * 3) % 15) - 7
                        val offsetY = 4 + (attempts % 4)
                        val swirlVx = (offsetX * -0.045f) + if ((sweepTick and 1) == 0) 0.10f else -0.10f
                        if (engine.spawnDropCell(
                                x = centerX + offsetX,
                                y = offsetY,
                                material = mat,
                                initVx = swirlVx,
                                initVy = 0.78f,
                                preventAutoCraft = !autoCraftOnMix
                            )
                        ) {
                            dropQueue.removeFirst()
                            placed++
                        }
                    }
                }
                sweepTick++
                _uiState.update {
                    it.copy(
                        autoPourStatusText = if (dropQueue.isEmpty()) {
                            "Settling ${recipe.name}..."
                        } else {
                            "Blending ${recipe.name} • ${dropQueue.size} grains left"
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
                    statusBanner = if (autoCraftOnMix) {
                        "Auto-mixed & crafted ${recipe.name} ($countTotal grains)"
                    } else {
                        "Dispensed raw ${recipe.name} ratio ($countTotal grains)"
                    }
                )
            }
        }
    }

    fun startAutoPourMix(items: List<AutoPourItem>, preBlended: Boolean) {
        val validItems = items.filter { it.amountMl > 0 }
        if (validItems.isEmpty()) return

        autoPourJob?.cancel()
        val dropQueue = ArrayDeque<MaterialType>()
        if (preBlended) {
            val remaining = validItems.map { millilitersToPx(it.amountMl) }.toIntArray()
            var totalRemaining = remaining.sum()
            var cursor = 0
            while (totalRemaining > 0) {
                if (remaining[cursor] > 0) {
                    dropQueue.addLast(validItems[cursor].material)
                    remaining[cursor]--
                    totalRemaining--
                }
                cursor = (cursor + 1) % validItems.size
            }
        } else {
            validItems.forEach { item ->
                val count = millilitersToPx(item.amountMl)
                repeat(count) {
                    dropQueue.addLast(item.material)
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
            var droppedSoFar = 0
            var sweepTick = 0
            val centerX = engine.width / 2
            while (isActive && dropQueue.isNotEmpty()) {
                val batchSize = 14
                var currentMat: MaterialType? = null
                synchronized(engineLock) {
                    var placed = 0
                    var attempts = 0
                    while (placed < batchSize && dropQueue.isNotEmpty() && attempts < batchSize * 3) {
                        attempts++
                        val mat = dropQueue.first()
                        currentMat = mat
                        val offsetX = ((attempts * 5 + sweepTick * 3) % 13) - 6
                        val offsetY = 4 + (attempts % 4)
                        val swirlVx = (offsetX * -0.055f) + if ((sweepTick and 1) == 0) 0.14f else -0.14f
                        if (engine.spawnDropCell(centerX + offsetX, offsetY, mat, swirlVx, 0.85f)) {
                            dropQueue.removeFirst()
                            placed++
                            droppedSoFar++
                        }
                    }
                }
                sweepTick++
                val remainingMl = pxToMilliliters(dropQueue.size)
                val labelMat = currentMat?.effectiveDisplayName()?.substringBefore(" (") ?: "Mix"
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
            _uiState.update {
                it.copy(
                    isAutoPouring = false,
                    autoPourStatusText = null,
                    hasUnsavedChanges = true,
                    statusBanner = "Auto-poured ${formatFluidVolume(totalBatchMl)} ($totalCells px)"
                )
            }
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
        }
    }

    private suspend fun loadPageIntoEngine(page: SimulationPageEntity) {
        val decoded = withContext(Dispatchers.Default) {
            GridCodec.decode(page.compressedGridBase64, engine.size)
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
                System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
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
        renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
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
