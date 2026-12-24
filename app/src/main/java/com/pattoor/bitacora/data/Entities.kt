package com.pattoor.bitacora.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Esquema Room v2. Los enums se persisten por su nombre estable y los UUID
 * como texto canónico en minúsculas. `records.categoryId` es una referencia
 * lógica a `categories.id` (sin FK para permitir la migración no destructiva
 * desde v1); el repositorio valida la categoría al asignarla.
 */
@Entity(
    tableName = "records",
    indices = [Index("categoryId"), Index("state")]
)
data class RecordEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val title: String?,
    val description: String?,
    val mode: String,
    val state: String,
    val transcript: String?,
    val transcriptProvider: String?,
    val transcriptStatus: String,
    val favorite: Boolean,
    val categoryId: String?,
    val errorCode: String?
)

@Entity(
    tableName = "assets",
    foreignKeys = [
        ForeignKey(
            entity = RecordEntity::class,
            parentColumns = ["id"],
            childColumns = ["recordId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("recordId")]
)
data class AssetEntity(
    @PrimaryKey val id: String,
    val recordId: String,
    val type: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String?,
    val durationMs: Long?,
    val state: String
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long
)
