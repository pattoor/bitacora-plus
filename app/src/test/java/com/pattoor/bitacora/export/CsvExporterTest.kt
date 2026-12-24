package com.pattoor.bitacora.export

import java.io.StringWriter
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExporterTest {
    @Test
    fun escapesCommasQuotesAndLineBreaks() {
        val output = StringWriter()
        CsvExporter.write(
            listOf(
                ExportRecord(
                    id = "id",
                    createdAt = 1,
                    updatedAt = 2,
                    title = "precio, \"hoy\"",
                    description = "línea 1\nlínea 2",
                    mode = "WRITTEN_NOTE",
                    state = "COMPLETED",
                    transcript = null,
                    transcriptProvider = null,
                    favorite = false,
                    categoryId = null,
                ),
            ),
            output,
        )

        assertTrue(output.toString().contains("\"precio, \"\"hoy\"\"\""))
        assertTrue(output.toString().contains("\"línea 1\nlínea 2\""))
    }
}

