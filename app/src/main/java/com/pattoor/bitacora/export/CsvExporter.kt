package com.pattoor.bitacora.export

import java.io.Writer

object CsvExporter {
    private val columns = listOf(
        "id",
        "created_at",
        "updated_at",
        "title",
        "description",
        "mode",
        "state",
        "transcript",
        "transcript_provider",
        "favorite",
        "category_id",
    )

    fun write(records: Iterable<ExportRecord>, output: Writer) {
        output.appendLine(columns.joinToString(","))
        records.forEach { record ->
            output.appendLine(
                listOf(
                    record.id,
                    record.createdAt.toString(),
                    record.updatedAt.toString(),
                    record.title.orEmpty(),
                    record.description.orEmpty(),
                    record.mode,
                    record.state,
                    record.transcript.orEmpty(),
                    record.transcriptProvider.orEmpty(),
                    record.favorite.toString(),
                    record.categoryId.orEmpty(),
                ).joinToString(",") { value -> escape(value) },
            )
        }
        output.flush()
    }

    private fun escape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return if (escaped.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"$escaped\""
        } else {
            escaped
        }
    }
}

