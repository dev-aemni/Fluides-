package com.example.data

import com.example.simulation.BlockConfigRegistry
import com.example.simulation.FluidEngine
import kotlinx.coroutines.flow.Flow

class SimulationRepository(private val dao: SimulationPageDao) {

    val allPages: Flow<List<SimulationPageEntity>> = dao.observeAllPages()

    suspend fun ensureSeeded(
        width: Int = BlockConfigRegistry.canvasWidth(),
        height: Int = BlockConfigRegistry.canvasHeight()
    ): Long {
        if (dao.getPageCount() == 0) {
            val now = System.currentTimeMillis()
            val blankEngine = GridCodec.buildPreset(PresetScenario.BLANK, width = width, height = height)
            val blankId = dao.insertPage(
                SimulationPageEntity(
                    name = "Blank Page",
                    notes = "Empty 2D sandbox chamber ready for building.",
                    ambientTempC = 22f,
                    gravityScale = 1.0f,
                    gridWidth = blankEngine.width,
                    gridHeight = blankEngine.height,
                    compressedGridBase64 = GridCodec.encode(blankEngine),
                    particleCount = 0,
                    createdAt = now,
                    updatedAt = now
                )
            )
            val rocketEngine = GridCodec.buildPreset(PresetScenario.ROCKET_NOZZLE, width = width, height = height)
            dao.insertPage(
                SimulationPageEntity(
                    name = "Rocket Engine Nozzle",
                    notes = "RP-1 Kerosene + LOX twin-feed chamber with basalt nozzle.",
                    ambientTempC = 22f,
                    gravityScale = 1.0f,
                    gridWidth = rocketEngine.width,
                    gridHeight = rocketEngine.height,
                    compressedGridBase64 = GridCodec.encode(rocketEngine),
                    particleCount = countOccupied(rocketEngine),
                    createdAt = now - 3000,
                    updatedAt = now - 1000
                )
            )
            val densityEngine = GridCodec.buildPreset(PresetScenario.DENSITY_COLUMN, width = width, height = height)
            dao.insertPage(
                SimulationPageEntity(
                    name = "Hydrocarbon Density Tower",
                    notes = "Crude, Diesel, Water, Kerosene, Methanol, Petrol & Hydrox.",
                    ambientTempC = 22f,
                    gravityScale = 1.0f,
                    gridWidth = densityEngine.width,
                    gridHeight = densityEngine.height,
                    compressedGridBase64 = GridCodec.encode(densityEngine),
                    particleCount = countOccupied(densityEngine),
                    createdAt = now - 2000,
                    updatedAt = now - 2000
                )
            )
            val volcanoEngine = GridCodec.buildPreset(PresetScenario.VOLCANO_CRYO, width = width, height = height)
            dao.insertPage(
                SimulationPageEntity(
                    name = "Magma & Steel Boiler",
                    notes = "Conductive steel wall transferring 1,150°C magma heat to water & kerosene.",
                    ambientTempC = 22f,
                    gravityScale = 1.0f,
                    gridWidth = volcanoEngine.width,
                    gridHeight = volcanoEngine.height,
                    compressedGridBase64 = GridCodec.encode(volcanoEngine),
                    particleCount = countOccupied(volcanoEngine),
                    createdAt = now - 1000,
                    updatedAt = now - 3000
                )
            )
            return blankId
        }
        return -1L
    }

    suspend fun getPage(id: Long): SimulationPageEntity? = dao.getPageById(id)

    suspend fun createPage(
        name: String,
        notes: String,
        scenario: PresetScenario,
        ambientTempC: Float = 22f,
        gravityScale: Float = 1.0f,
        width: Int = BlockConfigRegistry.canvasWidth(),
        height: Int = BlockConfigRegistry.canvasHeight()
    ): Long {
        val engine = GridCodec.buildPreset(scenario, width = width, height = height)
        engine.ambientTempC = ambientTempC
        engine.gravityScale = gravityScale
        val now = System.currentTimeMillis()
        return dao.insertPage(
            SimulationPageEntity(
                name = name.trim().ifBlank { "Untitled Chamber" },
                notes = notes.trim(),
                ambientTempC = ambientTempC,
                gravityScale = gravityScale,
                gridWidth = engine.width,
                gridHeight = engine.height,
                compressedGridBase64 = GridCodec.encode(engine),
                particleCount = countOccupied(engine),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updatePageSnapshotDirect(snapshot: SimulationPageEntity) {
        dao.updatePage(snapshot)
    }

    suspend fun insertSnapshotAsNewPage(
        name: String,
        notes: String,
        ambientTempC: Float,
        gravityScale: Float,
        gridWidth: Int,
        gridHeight: Int,
        compressedGridBase64: String,
        particleCount: Int
    ): Long {
        val now = System.currentTimeMillis()
        return dao.insertPage(
            SimulationPageEntity(
                name = name.trim().ifBlank { "Untitled Blueprint" },
                notes = notes.trim(),
                ambientTempC = ambientTempC,
                gravityScale = gravityScale,
                gridWidth = gridWidth,
                gridHeight = gridHeight,
                compressedGridBase64 = compressedGridBase64,
                particleCount = particleCount,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updatePageDetails(
        id: Long,
        name: String,
        notes: String,
        ambientTempC: Float,
        gravityScale: Float
    ) {
        dao.updatePageMetadata(
            id = id,
            name = name.trim().ifBlank { "Untitled Chamber" },
            notes = notes.trim(),
            ambientTempC = ambientTempC,
            gravityScale = gravityScale,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun getAllPagesSnapshot(): List<SimulationPageEntity> = dao.getAllPagesSnapshot()

    suspend fun importPage(page: SimulationPageEntity): Long {
        return dao.insertPage(page.copy(id = 0))
    }

    suspend fun replaceAllPages(pages: List<SimulationPageEntity>): List<Long> {
        return dao.replaceAllPages(pages)
    }

    suspend fun deletePage(id: Long) {
        dao.deletePageById(id)
    }

    private fun countOccupied(engine: FluidEngine): Int {
        var c = 0
        for (b in engine.types) {
            if (b.toInt() != 0) c++
        }
        return c
    }
}
