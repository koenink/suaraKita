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
    enum class Persona(val key: String, val displayName: String, val configAsset: String) {
        OMAR("omar", "Omar", "arbotts_v2_omar_fp32.onnx.json"),
        NINA("nina", "Nina", "arbotts_v2_nina_fp32.onnx.json")
    }

    private fun directory(context: Context, persona: Persona) = File(context.filesDir, "arbotts/${persona.key}").apply { mkdirs() }

    fun status(context: Context, persona: Persona): String {
        val dir = directory(context, persona)
        val model = File(dir, "model.onnx")
        val config = File(dir, "config.json")
        return if (model.exists() && model.length() > 1024 && config.exists()) {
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
        context.assets.open("arbotts/${persona.configAsset}").use { input ->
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
}
