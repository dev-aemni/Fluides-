package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

import androidx.room.Transaction

@Dao
interface SimulationPageDao {
    @Query("SELECT * FROM simulation_pages ORDER BY updatedAt DESC")
    fun observeAllPages(): Flow<List<SimulationPageEntity>>

    @Query("SELECT * FROM simulation_pages ORDER BY updatedAt DESC")
    suspend fun getAllPagesSnapshot(): List<SimulationPageEntity>

    @Query("SELECT * FROM simulation_pages WHERE id = :id LIMIT 1")
    suspend fun getPageById(id: Long): SimulationPageEntity?

    @Query("SELECT COUNT(*) FROM simulation_pages")
    suspend fun getPageCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPage(page: SimulationPageEntity): Long

    @Update
    suspend fun updatePage(page: SimulationPageEntity)

    @Query(
        """
        UPDATE simulation_pages
        SET name = :name,
            notes = :notes,
            ambientTempC = :ambientTempC,
            gravityScale = :gravityScale,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updatePageMetadata(
        id: Long,
        name: String,
        notes: String,
        ambientTempC: Float,
        gravityScale: Float,
        updatedAt: Long
    )

    @Query("DELETE FROM simulation_pages WHERE id = :id")
    suspend fun deletePageById(id: Long)

    @Query("DELETE FROM simulation_pages")
    suspend fun deleteAllPages()

    @Transaction
    suspend fun replaceAllPages(pages: List<SimulationPageEntity>): List<Long> {
        deleteAllPages()
        return pages.map { insertPage(it.copy(id = 0)) }
    }
}
