package com.pattoor.bitacora.export

import java.io.Writer
import org.json.JSONArray
import org.json.JSONObject

object JsonExporter {
    fun write(records: Iterable<ExportRecord>, output: Writer) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(JSONObject().apply {
                put("id", record.id)
                put("createdAt", record.createdAt)
                put("updatedAt", record.updatedAt)
                put("title", record.title)
                put("description", record.description)
                put("mode", record.mode)
                put("state", record.state)
                put("transcript", record.transcript)
                put("transcriptProvider", record.transcriptProvider)
                put("favorite", record.favorite)
                put("categoryId", record.categoryId)
            })
        }
        output.write(array.toString(2))
        output.write("\n")
        output.flush()
    }
}

