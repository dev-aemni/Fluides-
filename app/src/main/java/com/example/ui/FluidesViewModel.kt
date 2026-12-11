package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FluidesDatabase
import com.example.data.GridCodec
import com.example.data.PresetScenario
import com.example.data.SimulationPageEntity
import com.example.data.SimulationRepository
import com.example.simulation.FluidEngine
import com.example.simulation.MaterialType
import com.example.simulation.PhaseState
import com.example.simulation.ProbeSample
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
    val brushRadius: Int = 3,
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
    val pageBeingEdited: SimulationPageEntity? = null,
    val pagePendingDelete: SimulationPageEntity? = null,
    val inspectMaterial: MaterialType? = null
)

class FluidesViewModel @JvmOverloads constructor(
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

    private fun pxToMilliliters(px: Int): Int {
        if (px <= 0) return 0
        return ((px / 4.5f) * 1000.0f).roundToInt()
    }

    init {
        registerGravitySensor()
        viewModelScope.launch {
            val seededId = withContext(Dispatchers.IO) {
                repository.ensureSeeded()
            }
            val currentPages = repository.allPages.first()
            val initial = if (seededId > 0L) {
                currentPages.firstOrNull { it.id == seededId } ?: currentPages.firstOrNull()
            } else {
                currentPages.firstOrNull()
            }
            if (initial != null) {
                loadPageIntoEngine(initial)
            } else {
                val createdId = withContext(Dispatchers.IO) {
                    repository.createPage(
                        name = "Chamber 01",
                        notes = "2D fluid & thermodynamics sandbox.",
                        scenario = PresetScenario.BLANK
                    )
                }
                val created = withContext(Dispatchers.IO) { repository.getPage(createdId) }
                if (created != null) loadPageIntoEngine(created)
            }
            startSimulationLoop()
            startAutoSaveLoop()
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
                if (state.isRunning) {
                    val speed = state.speedMultiplier
                    val steps = if (speed < 1.0f) 1 else speed.toInt().coerceIn(1, 4)
                    val frameDelayMs = if (speed < 1.0f) 46L else 22L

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
                    delay(frameDelayMs)
                } else {
                    delay(50L)
                }
            }
        }
    }

    private fun startAutoSaveLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(12_000L)
                if (_uiState.value.hasUnsavedChanges) {
                    saveActivePage(showToast = false)
                }
            }
        }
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
                        radius = state.brushRadius,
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

    fun setBrushRadius(radius: Int) {
        _uiState.update { it.copy(brushRadius = radius.coerceIn(1, 7)) }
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
        synchronized(engineLock) {
            engine.clear()
            engine.renderPixels()
            System.arraycopy(engine.pixelBuffer, 0, pixelCopy, 0, engine.renderSize)
        }
        renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
        _uiState.update {
            it.copy(
                showClearWarning = false,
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
                statusBanner = "Page cleared"
            )
        }
        saveActivePage(showToast = false)
    }

    fun saveActivePage(showToast: Boolean = true) {
        val active = _uiState.value.activePage ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.savePageSnapshot(active, engine)
            }
            val refreshed = withContext(Dispatchers.IO) { repository.getPage(active.id) }
            _uiState.update {
                it.copy(
                    activePage = refreshed ?: active,
                    hasUnsavedChanges = false,
                    statusBanner = if (showToast) "Saved \"${(refreshed ?: active).name}\"" else it.statusBanner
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

    fun selectPage(page: SimulationPageEntity) {
        val current = _uiState.value.activePage
        viewModelScope.launch {
            if (current != null && current.id != page.id && _uiState.value.hasUnsavedChanges) {
                withContext(Dispatchers.IO) {
                    repository.savePageSnapshot(current, engine)
                }
            }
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
        val current = _uiState.value.activePage
        viewModelScope.launch {
            if (current != null && _uiState.value.hasUnsavedChanges) {
                withContext(Dispatchers.IO) {
                    repository.savePageSnapshot(current, engine)
                }
            }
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
        renderBitmap.setPixels(pixelCopy, 0, engine.renderWidth, 0, 0, engine.renderWidth, engine.renderHeight)
        _uiState.update {
            it.copy(
                activePage = page,
                ambientTempC = page.ambientTempC,
                gravityScale = page.gravityScale,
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
