package com.pattoor.bitacora.export

import java.io.File

data class ExportRecord(
    val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val title: String?,
    val description: String?,
    val mode: String,
    val state: String,
    val transcript: String?,
    val transcriptProvider: String?,
    val favorite: Boolean,
    val categoryId: String?,
)

data class ExportAsset(
    val id: String,
    val recordId: String,
    val type: String,
    val mimeType: String,
    val sourceFile: File,
    val sha256: String,
)

data class BackupInput(
    val records: List<ExportRecord>,
    val categoriesJson: String = "[]",
    val assets: List<ExportAsset>,
)

