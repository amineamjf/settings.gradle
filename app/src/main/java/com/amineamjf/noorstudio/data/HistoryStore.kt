package com.amineamjf.noorstudio.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class HistoryItem(
    val id: String,
    val file: File,
    val prompt: String,
    val engine: String,
    val isEdit: Boolean,
    val createdAt: Long,
)

/** Generated pictures kept in the app's private storage, with a small JSON index. */
class HistoryStore(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "history"))

    private val index get() = File(dir, "index.json")

    @Synchronized
    fun list(): List<HistoryItem> {
        if (!index.exists()) return emptyList()
        val array = runCatching { JSONArray(index.readText()) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val file = File(dir, o.optString("file"))
            if (!file.isFile) return@mapNotNull null
            HistoryItem(
                o.optString("id"), file, o.optString("prompt"), o.optString("engine"),
                o.optBoolean("edit"), o.optLong("time"),
            )
        }
    }

    @Synchronized
    fun add(image: ByteArray, prompt: String, engine: String, isEdit: Boolean): HistoryItem {
        dir.mkdirs()
        val id = UUID.randomUUID().toString()
        val file = File(dir, "$id.${extensionOf(image)}")
        file.writeBytes(image)
        val item = HistoryItem(id, file, prompt, engine, isEdit, System.currentTimeMillis())
        write(listOf(item) + list())
        return item
    }

    @Synchronized
    fun delete(id: String) {
        val items = list()
        items.filter { it.id == id }.forEach { it.file.delete() }
        write(items.filterNot { it.id == id })
    }

    private fun write(items: List<HistoryItem>) {
        dir.mkdirs()
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject().put("id", it.id).put("file", it.file.name).put("prompt", it.prompt)
                    .put("engine", it.engine).put("edit", it.isEdit).put("time", it.createdAt),
            )
        }
        val temp = File(dir, "index.tmp")
        temp.writeText(array.toString())
        if (!temp.renameTo(index)) {
            index.writeText(array.toString())
            temp.delete()
        }
    }

    companion object {
        fun extensionOf(b: ByteArray): String = when {
            b.size > 2 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
            b.size > 12 && String(b, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
            else -> "png"
        }
    }
}
