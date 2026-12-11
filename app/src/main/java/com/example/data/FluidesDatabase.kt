package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [SimulationPageEntity::class], version = 2, exportSchema = false)
abstract class FluidesDatabase : RoomDatabase() {
    abstract fun simulationPageDao(): SimulationPageDao

    companion object {
        @Volatile
        private var INSTANCE: FluidesDatabase? = null

        fun getInstance(context: Context): FluidesDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FluidesDatabase::class.java,
                    "fluides_sandbox.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
