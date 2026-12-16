package id.suarakita.personaltts

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal class HistoryEntry(val id: Long, val createdAt: Long, val persona: String, val text: String, val seconds: Float)

/** Generated audio kept in filesDir/history with an index.json. Call from the main thread only. */
internal object HistoryStore {
    private const val MAX_ENTRIES = 100
    private fun dir(context: Context) = File(context.filesDir, "history").apply { mkdirs() }
    fun wavFile(context: Context, id: Long) = File(dir(context), "$id.wav")
    fun srtFile(context: Context, id: Long) = File(dir(context), "$id.srt")
    private fun index(context: Context) = File(dir(context), "index.json")

    fun list(context: Context): List<HistoryEntry> = runCatching {
        val array = JSONArray(index(context).readText())
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            HistoryEntry(o.getLong("id"), o.getLong("createdAt"), o.getString("persona"), o.getString("text"), o.getDouble("seconds").toFloat())
        }.filter { wavFile(context, it.id).exists() }
    }.getOrDefault(emptyList())

    private fun write(context: Context, entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.forEach {
            array.put(JSONObject().put("id", it.id).put("createdAt", it.createdAt).put("persona", it.persona)
                .put("text", it.text).put("seconds", it.seconds.toDouble()))
        }
        index(context).writeText(array.toString())
    }

    fun add(context: Context, entry: HistoryEntry): List<HistoryEntry> {
        val all = (listOf(entry) + list(context)).toMutableList()
        while (all.size > MAX_ENTRIES) delete(context, all.removeAt(all.size - 1).id, all)
        write(context, all)
        return all
    }

    fun delete(context: Context, id: Long) = write(context, list(context).filter { it.id != id }.also { removeFiles(context, id) })
    private fun delete(context: Context, id: Long, @Suppress("UNUSED_PARAMETER") keep: List<HistoryEntry>) = removeFiles(context, id)
    private fun removeFiles(context: Context, id: Long) { wavFile(context, id).delete(); srtFile(context, id).delete() }

    /** Seconds of a mono PCM16 WAV written by this app. */
    fun durationSeconds(wav: File): Float {
        val header = ByteArray(44)
        wav.inputStream().use { it.read(header) }
        val rate = (header[24].toInt() and 0xFF) or ((header[25].toInt() and 0xFF) shl 8) or
            ((header[26].toInt() and 0xFF) shl 16) or ((header[27].toInt() and 0xFF) shl 24)
        return if (rate > 0) (wav.length() - 44) / 2f / rate else 0f
    }
}
