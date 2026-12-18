package com.colornest.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [IllustrationEntity::class], version = 8, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun illustrationDao(): IllustrationDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE illustrations ADD COLUMN isCopy INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE illustrations ADD COLUMN originalId INTEGER")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE illustrations ADD COLUMN category TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE illustrations ADD COLUMN subcategory TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE illustrations ADD COLUMN topic TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    UPDATE illustrations
                    SET category = 'Metaphysical & Magic',
                        topic = CASE WHEN topic = 'Tarot Imagery' THEN 'Tarot' ELSE topic END
                    WHERE category = 'Gothic, Dark & Macabre'
                      AND (
                        subcategory = 'Occult & Mystical'
                        OR topic IN ('Tarot', 'Tarot Imagery', 'Moon Symbols', 'Magical Symbols', 'Alchemical Designs')
                      )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    UPDATE illustrations
                    SET category = 'Metaphysical & Magic',
                        subcategory = 'Mystical Nature'
                    WHERE category = 'Gothic, Dark & Macabre'
                      AND topic = 'Night Gardens'
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE illustrations ADD COLUMN colorPaletteJson TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE illustrations ADD COLUMN shareCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE illustrations ADD COLUMN lastSharedAt INTEGER")
                db.execSQL(
                    """
                    UPDATE illustrations
                    SET subcategory = CASE WHEN category != '' AND category != 'User Gallery' THEN category ELSE subcategory END,
                        category = 'User Gallery'
                    WHERE isCopy = 1
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE illustrations ADD COLUMN cloudId TEXT")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE illustrations ADD COLUMN isCompleted INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "colornest_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
