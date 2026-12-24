package com.pattoor.bitacora.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migraciones explícitas y no destructivas. La base de datos nunca usa
 * `fallbackToDestructiveMigration`.
 *
 * v1: `records` (sin categoría) + `assets`.
 * v2: añade `categories`, `records.categoryId` y sus índices.
 */
object BitacoraMigrations {

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `categories` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("ALTER TABLE `records` ADD COLUMN `categoryId` TEXT")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_records_categoryId` " +
                    "ON `records` (`categoryId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_records_state` " +
                    "ON `records` (`state`)"
            )
            // v1 ya tenía este índice; IF NOT EXISTS tolera esquemas antiguos.
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_assets_recordId` " +
                    "ON `assets` (`recordId`)"
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
