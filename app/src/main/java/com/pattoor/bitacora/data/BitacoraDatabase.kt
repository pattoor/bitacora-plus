package com.pattoor.bitacora.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

const val BITACORA_DATABASE_VERSION: Int = 2

@Database(
    entities = [RecordEntity::class, AssetEntity::class, CategoryEntity::class],
    version = BITACORA_DATABASE_VERSION,
    exportSchema = true
)
abstract class BitacoraDatabase : RoomDatabase() {
    abstract fun recordDao(): RecordDao
    abstract fun assetDao(): AssetDao
    abstract fun categoryDao(): CategoryDao

    companion object {
        const val NAME: String = "bitacora.db"

        fun create(context: Context): BitacoraDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                BitacoraDatabase::class.java,
                NAME
            )
                .addMigrations(*BitacoraMigrations.ALL)
                .build()
    }
}
