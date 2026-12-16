package id.suarakita.personaltts

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import org.json.JSONObject

/** Installs and validates an ArboTTS v2 persona model with its matching frontend config. */
object ArboModelManager {
    class Persona(val key: String, val displayName: String, val configAsset: String? = null) {
        override fun equals(other: Any?) = other is Persona && other.key == key
        override fun hashCode() = key.hashCode()

        companion object {
            val OMAR = Persona("omar", "Omar", "arbotts_v2_omar_fp32.onnx.json")
            val NINA = Persona("nina", "Nina", "arbotts_v2_nina_fp32.onnx.json")
            val PARADEE = Persona("paradee", "Paradee", "paradee_vocab.json")
        }
    }

    private fun directory(context: Context, persona: Persona) = File(context.filesDir, "arbotts/${persona.key}").apply { mkdirs() }

    fun status(context: Context, persona: Persona): String {
        val dir = directory(context, persona)
        val model = File(dir, "model.onnx")
        val config = File(dir, "config.json")
        return if (model.exists() && model.length() > 1024 && (config.exists() || persona == Persona.PARADEE)) {
            "Terpasang · ${(model.length() / 1024 / 1024).coerceAtLeast(1)} MB · konfigurasi tersedia. Pilih di halaman Buat Suara."
        } else "Belum dipasang. Impor file ONNX ${persona.displayName}."
    }

    fun install(context: Context, persona: Persona, uri: Uri): String {
        val displayName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "model.onnx"
        require(displayName.endsWith(".onnx", ignoreCase = true)) {
            "File yang dipilih '$displayName' bukan file .onnx. Pilih ${persona.displayName} FP32."
        }
        require(displayName.lowercase(Locale.ROOT).contains(persona.key)) {
            "Nama file tidak menunjukkan model ${persona.displayName}. Untuk mencegah tertukar, pilih file yang namanya mengandung '${persona.key}'."
        }
        val dir = directory(context, persona)
        val temporary = File(dir, "model.onnx.part")
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "File model tidak dapat dibaca." }
            FileOutputStream(temporary).use { output -> input.copyTo(output) }
        }
        require(temporary.length() > 10L * 1024 * 1024) {
            "Ukuran model hanya ${temporary.length() / 1024} KB. Untuk ${persona.displayName}, pilih model FP32 sekitar 60 MB, bukan model lain."
        }

        val configFile = File(dir, "config.json")
        context.assets.open("arbotts/${requireNotNull(persona.configAsset)}").use { input ->
            FileOutputStream(configFile).use { output -> input.copyTo(output) }
        }
        val config = JSONObject(configFile.readText(Charsets.UTF_8))
        require(config.getJSONObject("audio").getInt("sample_rate") == 22050) { "Sample rate konfigurasi tidak cocok." }
        require(config.getJSONObject("espeak").getString("voice") == "id") { "Konfigurasi bukan untuk fonem Indonesia." }
        require(config.getJSONObject("phoneme_id_map").length() >= 150) { "Peta fonem tidak lengkap." }

        val environment = OrtEnvironment.getEnvironment()
        val sessionOptions = OrtSession.SessionOptions()
        val graph = try {
            environment.createSession(temporary.absolutePath, sessionOptions)
        } finally {
            sessionOptions.close()
        }
        val inputs: Set<String>
        val outputs: Set<String>
        try {
            inputs = graph.inputNames.toSet()
            outputs = graph.outputNames.toSet()
        } finally {
            graph.close()
        }
        require(inputs.containsAll(setOf("input", "input_lengths", "scales")) && outputs.contains("output")) {
            "Graph ONNX tidak cocok. Input terdeteksi: ${inputs.joinToString()}; output: ${outputs.joinToString()}"
        }
        val finalModel = File(dir, "model.onnx")
        ArboOnnxSynthesizer.release() // drop a cached session of the old model
        if (finalModel.exists()) finalModel.delete()
        require(temporary.renameTo(finalModel)) { "Model tervalidasi tetapi gagal disimpan." }
        return "Berhasil dipasang dan divalidasi · ${persona.displayName} · ${finalModel.length() / 1024 / 1024} MB. Input: ${inputs.joinToString()}; output: ${outputs.joinToString()}."
    }

    /** Paradee Nano (24 kHz, one voice): inputs input_ids and speed; its vocabulary ships with the app. */
    fun installParadee(context: Context, uri: Uri): String {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "model.onnx"
        require(name.endsWith(".onnx", ignoreCase = true) && name.lowercase(Locale.ROOT).contains("paradee")) {
            "Pilih file .onnx Paradee (namanya mengandung 'paradee', mis. arbo_paradee_8m.onnx)."
        }
        val dir = directory(context, Persona.PARADEE)
        val part = File(dir, "model.onnx.part")
        try {
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "File model tidak dapat dibaca." }
                FileOutputStream(part).use { input.copyTo(it) }
            }
            require(part.length() > 1024 * 1024) { "Ukuran model hanya ${part.length() / 1024} KB." }
            val options = OrtSession.SessionOptions()
            val session = try { OrtEnvironment.getEnvironment().createSession(part.absolutePath, options) } finally { options.close() }
            val inputs: Set<String>
            val outputs: Set<String>
            try { inputs = session.inputNames.toSet(); outputs = session.outputNames.toSet() } finally { session.close() }
            require(inputs.containsAll(setOf("input_ids", "speed")) && outputs.contains("waveform")) {
                "Graph tidak cocok. Input: ${inputs.joinToString()}; output: ${outputs.joinToString()}"
            }
            ArboOnnxSynthesizer.release()
            File(dir, "model.onnx").delete()
            require(part.renameTo(File(dir, "model.onnx"))) { "Gagal menyimpan model." }
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
        return "Berhasil dipasang dan divalidasi · Paradee · ${File(dir, "model.onnx").length() / 1024 / 1024} MB."
    }

    /**
     * Adds any Indonesian-phoneme VITS/Piper model with ArboTTS-style inputs
     * (input, input_lengths, scales) from an .onnx file and its .json config.
     */
    fun installCustom(context: Context, onnxUri: Uri, configUri: Uri): Persona {
        fun name(uri: Uri) = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        val onnxName = name(onnxUri) ?: "model.onnx"
        require(onnxName.endsWith(".onnx", ignoreCase = true)) { "File pertama '$onnxName' bukan .onnx." }
        val label = onnxName.dropLast(5).replace(Regex("[_-]+"), " ").trim()
        val key = "custom-" + onnxName.dropLast(5).lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').take(32)
        require(key.length > 7) { "Nama file model tidak valid." }
        val dir = File(context.filesDir, "arbotts/$key").apply { mkdirs() }
        val modelPart = File(dir, "model.onnx.part")
        val configPart = File(dir, "config.json.part")
        try {
            context.contentResolver.openInputStream(onnxUri).use { input ->
                requireNotNull(input) { "File model tidak dapat dibaca." }
                FileOutputStream(modelPart).use { input.copyTo(it) }
            }
            context.contentResolver.openInputStream(configUri).use { input ->
                requireNotNull(input) { "File konfigurasi tidak dapat dibaca." }
                FileOutputStream(configPart).use { input.copyTo(it) }
            }
            require(modelPart.length() > 1024 * 1024) { "Ukuran model hanya ${modelPart.length() / 1024} KB; kemungkinan bukan model suara." }
            val config = try { JSONObject(configPart.readText(Charsets.UTF_8)) } catch (e: Exception) {
                throw IllegalArgumentException("File kedua bukan konfigurasi JSON yang valid.")
            }
            val rate = config.optJSONObject("audio")?.optInt("sample_rate", 0) ?: 0
            require(rate in 8000..48000) { "Konfigurasi tidak memuat audio.sample_rate." }
            require(config.optJSONObject("espeak")?.optString("voice") == "id") {
                "Hanya model berfonem Indonesia (espeak voice \"id\") yang didukung."
            }
            require((config.optJSONObject("phoneme_id_map")?.length() ?: 0) >= 20) { "Peta fonem (phoneme_id_map) tidak ada atau terlalu kecil." }
            val environment = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions()
            val session = try { environment.createSession(modelPart.absolutePath, options) } finally { options.close() }
            val inputs: Set<String>
            val outputs: Set<String>
            try { inputs = session.inputNames.toSet(); outputs = session.outputNames.toSet() } finally { session.close() }
            require(inputs.containsAll(setOf("input", "input_lengths", "scales")) && outputs.contains("output")) {
                "Graph ONNX tidak cocok. Input: ${inputs.joinToString()}; output: ${outputs.joinToString()}"
            }
            require("sid" !in inputs) { "Model multi-speaker (input sid) belum didukung." }
            ArboOnnxSynthesizer.release()
            File(dir, "model.onnx").delete()
            File(dir, "config.json").delete()
            require(modelPart.renameTo(File(dir, "model.onnx")) && configPart.renameTo(File(dir, "config.json"))) { "Gagal menyimpan model." }
        } catch (e: Throwable) {
            modelPart.delete(); configPart.delete()
            if (!File(dir, "model.onnx").exists()) dir.deleteRecursively()
            throw e
        }
        val persona = Persona(key, label)
        CustomVoices.add(context, persona)
        return persona
    }
}

/** Voices added by the user, remembered in SharedPreferences. */
internal object CustomVoices {
    private fun prefs(context: Context) = context.getSharedPreferences("custom_voices", Context.MODE_PRIVATE)

    fun load(context: Context): List<ArboModelManager.Persona> = runCatching {
        val array = org.json.JSONArray(prefs(context).getString("list", "[]"))
        (0 until array.length()).map { ArboModelManager.Persona(array.getJSONObject(it).getString("key"), array.getJSONObject(it).getString("name")) }
            .filter { File(context.filesDir, "arbotts/${it.key}/model.onnx").exists() }
    }.getOrDefault(emptyList())

    private fun save(context: Context, list: List<ArboModelManager.Persona>) {
        val array = org.json.JSONArray()
        list.forEach { array.put(JSONObject().put("key", it.key).put("name", it.displayName)) }
        prefs(context).edit().putString("list", array.toString()).apply()
    }

    fun add(context: Context, persona: ArboModelManager.Persona) = save(context, load(context).filter { it.key != persona.key } + persona)

    fun remove(context: Context, persona: ArboModelManager.Persona) {
        File(context.filesDir, "arbotts/${persona.key}").deleteRecursively()
        save(context, load(context).filter { it.key != persona.key })
    }
}
