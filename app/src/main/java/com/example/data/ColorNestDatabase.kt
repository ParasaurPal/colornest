package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [ArtEntity::class], version = 1, exportSchema = false)
abstract class ColorNestDatabase : RoomDatabase() {
    abstract fun artDao(): ArtDao

    companion object {
        @Volatile
        private var INSTANCE: ColorNestDatabase? = null

        fun getInstance(context: Context): ColorNestDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ColorNestDatabase::class.java,
                    "colornest.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
