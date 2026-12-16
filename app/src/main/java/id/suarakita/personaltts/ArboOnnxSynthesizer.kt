package id.suarakita.personaltts

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

class AudioChunk(val samples: FloatArray, val sampleRate: Int)

/** Runs an already-tokenized ArboTTS v2 voice model and writes mono PCM16 WAV. */
object ArboOnnxSynthesizer {
    private data class LoadedModel(val session: OrtSession, val sampleRate: Int)
    private val loaded = ConcurrentHashMap<String, LoadedModel>()
    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    /**
     * phonemeIds must come from the matching Arbo/eSpeak frontend. This class deliberately
     * does not guess phonemes from spelling.
     */
    @Synchronized
    fun generate(
        context: Context,
        persona: ArboModelManager.Persona,
        phonemeIds: IntArray,
        noiseScale: Float = 0.667f,
        lengthScale: Float = 1.0f,
        noiseW: Float = 0.8f
    ): AudioChunk {
        require(phonemeIds.isNotEmpty()) { "Urutan fonem kosong." }
        val modelFile = File(context.filesDir, "arbotts/${persona.key}/model.onnx")
        val configFile = File(context.filesDir, "arbotts/${persona.key}/config.json")
        require(modelFile.exists() && modelFile.length() > 1024) { "Model ${persona.displayName} belum terpasang." }
        require(configFile.exists()) { "Konfigurasi ${persona.displayName} tidak ditemukan." }

        val loadedModel = loaded[modelFile.absolutePath] ?: run {
            val config = JSONObject(configFile.readText(Charsets.UTF_8))
            val sampleRate = config.getJSONObject("audio").getInt("sample_rate")
            val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
            val session = try {
                environment.createSession(modelFile.absolutePath, options)
            } finally {
                options.close()
            }
            val requiredInputs = setOf("input", "input_lengths", "scales")
            require(session.inputNames.containsAll(requiredInputs) && session.outputNames.contains("output")) {
                session.close()
                "Struktur model ${persona.displayName} tidak sesuai dengan ArboTTS v2."
            }
            LoadedModel(session, sampleRate).also { loaded[modelFile.absolutePath] = it }
        }

        val tokens = LongArray(phonemeIds.size) { phonemeIds[it].toLong() }
        val idsTensor = OnnxTensor.createTensor(environment, arrayOf(tokens))
        val lengthTensor = OnnxTensor.createTensor(environment, longArrayOf(tokens.size.toLong()))
        val scalesTensor = OnnxTensor.createTensor(environment, floatArrayOf(noiseScale, lengthScale, noiseW))
        val result = try {
            loadedModel.session.run(mapOf(
                "input" to idsTensor,
                "input_lengths" to lengthTensor,
                "scales" to scalesTensor
            ))
        } finally {
            idsTensor.close()
            lengthTensor.close()
            scalesTensor.close()
        }

        val samples = try {
            val value = result.get("output").orElseThrow { IllegalStateException("Output ONNX kosong.") }.value
            val collected = ArrayList<Float>()
            flattenFloats(value, collected)
            collected.toFloatArray()
        } finally {
            result.close()
        }
        require(samples.isNotEmpty()) { "Model tidak menghasilkan sampel audio." }
        return AudioChunk(samples, loadedModel.sampleRate)
    }

    /** Paradee Nano: tokens from ParadeeFrontend, padded with 0 at both ends. Output is 24 kHz. */
    @Synchronized
    fun generateParadee(context: Context, tokenIds: IntArray, speed: Float): AudioChunk {
        val modelFile = File(context.filesDir, "arbotts/paradee/model.onnx")
        require(modelFile.exists() && modelFile.length() > 1024) { "Model Paradee belum terpasang." }
        val loadedModel = loaded[modelFile.absolutePath] ?: run {
            val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
            val session = try { environment.createSession(modelFile.absolutePath, options) } finally { options.close() }
            require(session.inputNames.containsAll(setOf("input_ids", "speed")) && session.outputNames.contains("waveform")) {
                session.close()
                "Struktur model Paradee tidak sesuai."
            }
            LoadedModel(session, 24000).also { loaded[modelFile.absolutePath] = it }
        }
        val ids = LongArray(tokenIds.size + 2)
        for (i in tokenIds.indices) ids[i + 1] = tokenIds[i].toLong()
        val idsTensor = OnnxTensor.createTensor(environment, arrayOf(ids))
        val speedTensor = OnnxTensor.createTensor(environment, floatArrayOf(speed))
        val result = try {
            loadedModel.session.run(mapOf("input_ids" to idsTensor, "speed" to speedTensor))
        } finally {
            idsTensor.close()
            speedTensor.close()
        }
        val samples = try {
            val collected = ArrayList<Float>()
            flattenFloats(result.get("waveform").orElseThrow { IllegalStateException("Output ONNX kosong.") }.value, collected)
            collected.toFloatArray()
        } finally {
            result.close()
        }
        require(samples.isNotEmpty()) { "Model tidak menghasilkan sampel audio." }
        return AudioChunk(samples, loadedModel.sampleRate)
    }

    private fun flattenFloats(value: Any?, target: MutableList<Float>) {
        when (value) {
            null -> Unit
            is FloatArray -> value.forEach(target::add)
            is DoubleArray -> value.forEach { target.add(it.toFloat()) }
            is Number -> target.add(value.toFloat())
            is Array<*> -> value.forEach { flattenFloats(it, target) }
            else -> throw IllegalStateException("Tipe output ONNX tidak didukung: ${value.javaClass.name}")
        }
    }

    fun writePcm16Wav(file: File, samples: FloatArray, sampleRate: Int) {
        file.parentFile?.mkdirs()
        val dataBytes = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte()))
            putInt(36 + dataBytes)
            put(byteArrayOf('W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte()))
            put(byteArrayOf('f'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte(), ' '.code.toByte()))
            putInt(16); putShort(1); putShort(1)
            putInt(sampleRate); putInt(sampleRate * 2); putShort(2); putShort(16)
            put(byteArrayOf('d'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte()))
            putInt(dataBytes)
        }.array()
        BufferedOutputStream(FileOutputStream(file)).use { out ->
            out.write(header)
            val pcm = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
            for (sample in samples) {
                if (pcm.remaining() < 2) { out.write(pcm.array(), 0, pcm.position()); pcm.clear() }
                val clipped = sample.coerceIn(-1.0f, 1.0f)
                pcm.putShort((clipped * 32767f).toInt().toShort())
            }
            if (pcm.position() > 0) out.write(pcm.array(), 0, pcm.position())
        }
    }

    @Synchronized
    fun release() {
        loaded.values.forEach { runCatching { it.session.close() } }
        loaded.clear()
    }
}
