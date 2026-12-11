package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "simulation_pages")
data class SimulationPageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val notes: String = "",
    val ambientTempC: Float = 22f,
    val gravityScale: Float = 1.0f,
    val gridWidth: Int,
    val gridHeight: Int,
    val compressedGridBase64: String,
    val particleCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
