package id.suarakita.personaltts

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** Split long input into sentence-aware chunks below conservative Android TTS limits. */
internal fun splitTextForSpeech(input: String, maxChunkLength: Int = 1800): List<String> {
    val source = input.trim()
    if (source.isEmpty()) return emptyList()
    val sentenceParts = source.split(Regex("(?<=[.!?;:])\\s+|\\n+"))
        .map { it.trim() }.filter { it.isNotEmpty() }
    val result = mutableListOf<String>()
    var current = StringBuilder()

    fun flush() {
        if (current.isNotEmpty()) {
            result.add(current.toString().trim())
            current = StringBuilder()
        }
    }

    for (sentence in sentenceParts) {
        if (sentence.length <= maxChunkLength) {
            val extra = if (current.isEmpty()) sentence.length else sentence.length + 1
            if (current.length + extra > maxChunkLength) flush()
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
        } else {
            flush()
            val words = sentence.split(Regex("\\s+"))
            var part = StringBuilder()
            for (word in words) {
                if (word.length > maxChunkLength) {
                    if (part.isNotEmpty()) {
                        result.add(part.toString())
                        part = StringBuilder()
                    }
                    var start = 0
                    while (start < word.length) {
                        val end = (start + maxChunkLength).coerceAtMost(word.length)
                        result.add(word.substring(start, end))
                        start = end
                    }
                } else {
                    val extra = if (part.isEmpty()) word.length else word.length + 1
                    if (part.length + extra > maxChunkLength) {
                        result.add(part.toString())
                        part = StringBuilder()
                    }
                    if (part.isNotEmpty()) part.append(' ')
                    part.append(word)
                }
            }
            if (part.isNotEmpty()) result.add(part.toString())
        }
    }
    flush()
    return result
}

private data class VoiceProfile(val name: String, val file: File)

private class SpeechEngine(val id: String, val label: String, val persona: ArboModelManager.Persona?) {
    override fun equals(other: Any?) = other is SpeechEngine && other.id == id
    override fun hashCode() = id.hashCode()

    companion object {
        val SYSTEM = SpeechEngine("SYSTEM", "Sistem Android", null)
        val OMAR = SpeechEngine("OMAR", "Omar · neural pria", ArboModelManager.Persona.OMAR)
        val NINA = SpeechEngine("NINA", "Nina · neural wanita", ArboModelManager.Persona.NINA)
        val PARADEE = SpeechEngine("PARADEE", "Paradee Nano · neural 24 kHz", ArboModelManager.Persona.PARADEE)
        val CLONE = SpeechEngine("CLONE", "Suara rekaman (voice cloning)", null)
        fun all(custom: List<ArboModelManager.Persona>) =
            listOf(SYSTEM, OMAR, NINA, PARADEE) + custom.map { SpeechEngine(it.key, "${it.displayName} · model tambahan", it) } + CLONE
    }
}

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var engineReady by mutableStateOf(false)
    private var languageAvailable by mutableStateOf(false)
    private var status by mutableStateOf("Menyiapkan mesin suara sistem…")
    private val voices = mutableStateListOf<Voice>()
    private var selectedVoice by mutableStateOf<Voice?>(null)
    private var omarModelStatus by mutableStateOf("Belum dipasang. Impor file ONNX Omar.")
    private var ninaModelStatus by mutableStateOf("Belum dipasang. Impor file ONNX Nina.")
    private var paradeeModelStatus by mutableStateOf("Belum dipasang. Impor file ONNX Paradee.")

    private val personalVoices = mutableStateListOf<VoiceProfile>()
    private val samplePreparationStatus = mutableStateMapOf<String, String>()
    private var preparingSample by mutableStateOf<String?>(null)
    private var isRecording by mutableStateOf(false)
    private var recordingMessage by mutableStateOf("Rekaman disimpan hanya di perangkat ini.")
    private var recorder: MediaRecorder? = null
    private var currentRecordingFile: File? = null
    private var player: MediaPlayer? = null
    private var playingFile by mutableStateOf<String?>(null)
    private var neuralBusy by mutableStateOf(false)
    private var neuralStatus by mutableStateOf("Belum ada audio neural.")
    private var neuralFile by mutableStateOf<File?>(null)
    private var neuralProgress by mutableStateOf(0f)
    private val history = mutableStateListOf<HistoryEntry>()
    private val customVoices = mutableStateListOf<ArboModelManager.Persona>()
    private var customVoiceStatus by mutableStateOf("")
    private val cancelNeural = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        history.addAll(HistoryStore.list(this))
        customVoices.addAll(CustomVoices.load(this))
        refreshPersonalVoices()
        refreshArboModels()
        tts = TextToSpeech(this, this)

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PersonalTtsScreen(
                        engineReady = engineReady,
                        languageAvailable = languageAvailable,
                        status = status,
                        voices = voices.toList(),
                        selectedVoice = selectedVoice,
                        onVoiceSelected = { voice ->
                            selectedVoice = voice
                            tts?.setVoice(voice)
                            status = "Suara sistem dipilih: ${voice.name}"
                        },
                        neuralBusy = neuralBusy,
                        neuralStatus = neuralStatus,
                        neuralFile = neuralFile,
                        onGenerateNeural = { persona, text, rate, noise, noiseW, perLine ->
                            generateNeural(persona, text, rate, noise, noiseW, perLine)
                        },
                        onPlayNeural = { playNeural() },
                        customVoices = customVoices,
                        customVoiceStatus = customVoiceStatus,
                        onInstallCustomVoice = { onnx, config -> installCustomVoice(onnx, config) },
                        onDeleteCustomVoice = { persona -> deleteCustomVoice(persona) },
                        history = history,
                        onHistoryAction = { entry, action, uri -> historyAction(entry, action, uri) },
                        neuralProgress = neuralProgress,
                        onCancelNeural = {
                            cancelNeural.set(true)
                            neuralStatus = "Membatalkan setelah kalimat ini…"
                        },
                        onExportNeural = { uri -> exportNeural(uri) },
                        onSpeak = { text, rate, pitch ->
                            stopPersonalPlayback()
                            val engine = tts
                            if (engine == null || !engineReady) {
                                status = "Mesin TTS belum siap."
                            } else {
                                engine.setSpeechRate(rate)
                                engine.setPitch(pitch)
                                val chunks = splitTextForSpeech(text)
                                var failed = false
                                val requestId = System.currentTimeMillis()
                                for ((index, chunk) in chunks.withIndex()) {
                                    val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                                    val result = engine.speak(chunk, queueMode, null, "suaraKita-$requestId-$index")
                                    if (result == TextToSpeech.ERROR) {
                                        failed = true
                                        break
                                    }
                                }
                                status = when {
                                    failed -> "Engine menolak salah satu bagian teks. Coba kurangi panjang teks atau periksa engine TTS."
                                    chunks.size > 1 -> "Teks dibagi menjadi ${chunks.size} bagian dan diantrekan untuk dibacakan."
                                    else -> "Sedang membacakan teks dengan engine Android."
                                }
                            }
                        },
                        onStop = {
                            tts?.stop()
                            status = "Pemutaran dihentikan."
                        },
                        omarModelStatus = omarModelStatus,
                        ninaModelStatus = ninaModelStatus,
                        paradeeModelStatus = paradeeModelStatus,
                        onImportArboModel = { uri, persona -> importArboModel(uri, persona) },
                        personalVoices = personalVoices.toList(),
                        isRecording = isRecording,
                        recordingMessage = recordingMessage,
                        playingFile = playingFile,
                        onStartRecording = { name -> startRecording(name) },
                        onStopRecording = { name -> stopRecording(name) },
                        onPlayPersonalVoice = { file -> playPersonalVoice(file) },
                        onDeletePersonalVoice = { file -> deletePersonalVoice(file) },
                        onStopPersonalPlayback = { stopPersonalPlayback() },
                        samplePreparationStatus = samplePreparationStatus.toMap(),
                        preparingSample = preparingSample,
                        onPrepareVoiceSample = { file -> prepareVoiceSample(file) },
                        onImportVoiceSample = { uri, name -> importVoiceSample(uri, name) }
                    )
                }
            }
        }
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            engineReady = true
            val languageResult = tts?.setLanguage(Locale("id", "ID"))
            languageAvailable = languageResult != null && languageResult != TextToSpeech.LANG_MISSING_DATA && languageResult != TextToSpeech.LANG_NOT_SUPPORTED
            val available = tts?.voices?.filter { it.locale.language == "id" }?.sortedBy { it.name.lowercase(Locale.ROOT) } ?: emptyList()
            voices.clear()
            voices.addAll(available)
            selectedVoice = available.firstOrNull { !it.isNetworkConnectionRequired } ?: available.firstOrNull()
            selectedVoice?.let { tts?.setVoice(it) }
            status = when {
                !languageAvailable -> "Engine siap, tetapi data suara Indonesia belum tersedia."
                selectedVoice != null -> "Engine siap. Suara Indonesia ditemukan: ${available.size}."
                else -> "Engine siap. Menggunakan suara default perangkat."
            }
        } else status = "Mesin Text-to-Speech gagal diinisialisasi."
    }

    private fun personalVoiceDirectory(): File = File(filesDir, "personal_voices").apply { mkdirs() }

    private fun importVoiceSample(uri: Uri, profileName: String) {
        try {
            val displayName = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "sample.wav"
            require(displayName.endsWith(".wav", ignoreCase = true)) { "Pilih file WAV. Format lain belum didukung untuk impor sampel." }
            val safeName = profileName.trim().lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_").trim('_').take(32).ifBlank { "suara_pribadi" }
            val destination = File(personalVoiceDirectory(), "${System.currentTimeMillis()}__${safeName}.wav")
            contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "File WAV tidak dapat dibaca." }
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            }
            require(destination.length() > 1024) { "File WAV terlalu kecil atau kosong." }
            refreshPersonalVoices()
            recordingMessage = "File WAV berhasil diimpor: ${destination.name}. Tekan Siapkan sampel untuk memeriksa format dan kualitasnya."
        } catch (error: Exception) {
            recordingMessage = "Impor WAV gagal: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun refreshPersonalVoices() {
        val files = personalVoiceDirectory().listFiles()?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in setOf("m4a", "wav") }?.sortedByDescending { it.lastModified() } ?: emptyList()
        personalVoices.clear()
        personalVoices.addAll(files.map { file ->
            val base = file.nameWithoutExtension.substringAfter("__", file.nameWithoutExtension)
            VoiceProfile(base.replace('_', ' ').ifBlank { "Suara pribadi" }, file)
        })
    }

    @Suppress("DEPRECATION")
    private fun createRecorder(): MediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else MediaRecorder()

    private fun startRecording(profileName: String) {
        if (isRecording) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            recordingMessage = "Izin mikrofon belum diberikan. Tekan tombol rekam lagi lalu izinkan akses mikrofon."
            return
        }
        val safeName = profileName.trim().lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_").trim('_').take(32).ifBlank { "suara_pribadi" }
        val output = File(personalVoiceDirectory(), "${System.currentTimeMillis()}__${safeName}.m4a")
        try {
            val newRecorder = createRecorder()
            newRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            newRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            newRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            newRecorder.setAudioSamplingRate(44100)
            newRecorder.setAudioEncodingBitRate(128000)
            newRecorder.setOutputFile(output.absolutePath)
            newRecorder.prepare()
            newRecorder.start()
            recorder = newRecorder
            currentRecordingFile = output
            isRecording = true
            recordingMessage = "Sedang merekam profil: ${profileName.trim().ifBlank { "Suara pribadi" }}. Tekan Selesai untuk menyimpan."
        } catch (error: Exception) {
            runCatching { recorder?.release() }
            recorder = null
            output.delete()
            recordingMessage = "Gagal memulai rekaman: ${error.message ?: "periksa mikrofon"}"
        }
    }

    private fun stopRecording(profileName: String) {
        if (!isRecording) return
        val output = currentRecordingFile
        try {
            recorder?.stop()
            recordingMessage = "Rekaman berhasil disimpan di perangkat."
        } catch (error: Exception) {
            output?.delete()
            recordingMessage = "Rekaman terlalu singkat atau gagal disimpan. Coba rekam sedikit lebih lama."
        } finally {
            runCatching { recorder?.reset() }
            runCatching { recorder?.release() }
            recorder = null
            currentRecordingFile = null
            isRecording = false
            refreshPersonalVoices()
        }
    }

    private fun playPersonalVoice(file: File) {
        stopPersonalPlayback()
        try {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { stopPersonalPlayback() }
                prepare()
                start()
            }
            playingFile = file.absolutePath
            recordingMessage = "Memutar rekaman: ${file.nameWithoutExtension.substringAfter("__", "Suara pribadi").replace('_', ' ')}"
        } catch (error: Exception) {
            stopPersonalPlayback()
            recordingMessage = "Tidak dapat memutar rekaman: ${error.message ?: "file tidak terbaca"}"
        }
    }

    private fun stopPersonalPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingFile = null
    }

    private fun deletePersonalVoice(file: File) {
        if (playingFile == file.absolutePath) stopPersonalPlayback()
        val prepared = File(file.parentFile, file.nameWithoutExtension + "_prepared_22050.wav")
        val deleted = !file.exists() || file.delete()
        if (deleted) {
            prepared.delete()
            samplePreparationStatus.remove(file.absolutePath)
            recordingMessage = "Profil suara dan WAV turunannya dihapus dari perangkat."
        } else recordingMessage = "Profil suara tidak dapat dihapus."
        refreshPersonalVoices()
    }

    private fun prepareVoiceSample(source: File) {
        if (preparingSample != null) return
        preparingSample = source.absolutePath
        samplePreparationStatus[source.absolutePath] = "Menyiapkan audio WAV lokal…"
        Thread {
            try {
                val result = VoiceSamplePreparer.prepare(source)
                val summary = "WAV siap: ${result.wavFile.name} · ${"%.1f".format(Locale.US, result.durationSeconds)} detik · peak ${"%.2f".format(Locale.US, result.peak)} · RMS ${"%.3f".format(Locale.US, result.rms)}\n${result.guidance}"
                runOnUiThread {
                    samplePreparationStatus[source.absolutePath] = summary
                    preparingSample = null
                }
            } catch (error: Exception) {
                runOnUiThread {
                    samplePreparationStatus[source.absolutePath] = "Gagal menyiapkan WAV: ${error.message ?: error.javaClass.simpleName}"
                    preparingSample = null
                }
            }
        }.start()
    }

    private fun generateNeural(
        persona: ArboModelManager.Persona,
        text: String,
        rate: Float,
        noise: Float,
        noiseW: Float,
        perLine: Boolean
    ) {
        if (neuralBusy) return
        stopPersonalPlayback()
        tts?.stop()
        neuralBusy = true
        neuralProgress = 0f
        cancelNeural.set(false)
        neuralStatus = "Membuat suara ${persona.displayName}…"
        val appContext = applicationContext
        class Item(val title: String, val spoken: String, val shown: String)
        val script = parseScript(text)
        val knownStyles = parseStyles(StyleStore.load(appContext))
        val emotions = parseEmotionMap(StyleStore.loadEmotions(appContext))
        val items: List<Item> = when {
            script.isNotEmpty() -> script.map { block ->
                val style = styleForEmotion(block.emotion, emotions)?.takeIf { it != "normal" && it in knownStyles }
                Item(block.label, if (style != null) "[$style] ${block.text}" else block.text, "${block.label} · ${block.text}")
            }
            perLine -> text.lines().filter { line -> line.any { it.isLetterOrDigit() } }.map { Item("", it, it) }
            else -> listOf(Item("", text, text))
        }
        Thread {
            var saved = 0
            var last: File? = null
            // runCatching also catches native load errors and OutOfMemoryError.
            val result = runCatching {
                items.forEachIndexed { index, item ->
                    val id = System.currentTimeMillis() + index
                    val output = HistoryStore.wavFile(appContext, id)
                    ArboTtsEngine.synthesize(
                        appContext, persona, item.spoken, output,
                        noiseScale = noise, lengthScale = 1f / rate, noiseW = noiseW,
                        shouldCancel = { cancelNeural.get() },
                        onProgress = { done, total ->
                            runOnUiThread {
                                neuralProgress = (index + (done - 1f) / total) / items.size
                                if (!cancelNeural.get()) neuralStatus = "File ${index + 1}/${items.size} ${item.title} · kalimat $done dari $total…"
                            }
                        }
                    )
                    val entry = HistoryEntry(id, System.currentTimeMillis(), persona.displayName, item.shown.trim(), HistoryStore.durationSeconds(output))
                    runOnUiThread { history.clear(); history.addAll(HistoryStore.add(appContext, entry)) }
                    saved++
                    last = output
                }
            }
            runOnUiThread {
                neuralBusy = false
                neuralFile = last
                result.onSuccess {
                    neuralStatus = "$saved audio ${persona.displayName} siap dan tersimpan di tab Riwayat."
                }.onFailure {
                    val partial = if (saved > 0) " ($saved file sudah tersimpan)" else ""
                    neuralStatus = if (it is java.util.concurrent.CancellationException) "Dibatalkan.$partial"
                    else "Gagal membuat suara: ${it.message ?: it.javaClass.simpleName}$partial"
                }
            }
        }.start()
    }

    private fun historyAction(entry: HistoryEntry, action: String, uri: Uri?) {
        val wav = HistoryStore.wavFile(this, entry.id)
        when (action) {
            "play" -> playFile(wav)
            "delete" -> {
                stopPersonalPlayback()
                HistoryStore.delete(this, entry.id)
                history.remove(entry)
            }
            "wav", "m4a", "srt" -> Thread {
                val result = runCatching {
                    val source = historyFile(entry, action)
                    contentResolver.openOutputStream(uri!!, "w").use { output ->
                        requireNotNull(output) { "Lokasi tujuan tidak dapat ditulis." }
                        source.inputStream().use { it.copyTo(output) }
                    }
                }
                runOnUiThread {
                    neuralStatus = if (result.isSuccess) "${action.uppercase()} berhasil disimpan."
                    else "Gagal menyimpan ${action.uppercase()}: ${result.exceptionOrNull()?.message}"
                }
            }.start()
            "share-wav", "share-m4a" -> Thread {
                val kind = action.removePrefix("share-")
                val result = runCatching { historyFile(entry, kind) }
                runOnUiThread {
                    result.onSuccess { file ->
                        val shared = FileProvider.getUriForFile(this, "$packageName.files", file)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = if (kind == "m4a") "audio/mp4" else "audio/wav"
                            putExtra(Intent.EXTRA_STREAM, shared)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(send, "Bagikan audio"))
                    }.onFailure { neuralStatus = "Gagal menyiapkan file: ${it.message}" }
                }
            }.start()
        }
    }

    /** The WAV and SRT already exist; M4A is encoded on demand. */
    private fun historyFile(entry: HistoryEntry, kind: String): File = when (kind) {
        "wav" -> HistoryStore.wavFile(this, entry.id)
        "srt" -> HistoryStore.srtFile(this, entry.id)
        else -> File(cacheDir, "export").apply { mkdirs() }.resolve("${entry.id}.m4a").also {
            if (!it.exists()) AudioExport.wavToM4a(HistoryStore.wavFile(this, entry.id), it)
        }
    }

    private fun playNeural() {
        playFile(neuralFile ?: return)
    }

    private fun playFile(file: File) {
        stopPersonalPlayback()
        tts?.stop()
        try {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { stopPersonalPlayback() }
                prepare()
                start()
            }
            playingFile = file.absolutePath
        } catch (error: Exception) {
            stopPersonalPlayback()
            neuralStatus = "Tidak dapat memutar hasil: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun exportNeural(uri: Uri) {
        val source = neuralFile
        if (source == null) {
            neuralStatus = "Audio sudah tidak tersedia. Buat ulang suaranya."
            return
        }
        Thread {
            val result = runCatching {
                contentResolver.openOutputStream(uri, "w").use { output ->
                    requireNotNull(output) { "Lokasi tujuan tidak dapat ditulis." }
                    source.inputStream().use { it.copyTo(output) }
                }
            }
            runOnUiThread {
                neuralStatus = if (result.isSuccess) "WAV berhasil disimpan."
                else "Gagal menyimpan WAV: ${result.exceptionOrNull()?.message}"
            }
        }.start()
    }

    private fun installCustomVoice(onnx: Uri, config: Uri) {
        customVoiceStatus = "Menyalin dan memvalidasi model…"
        val appContext = applicationContext
        Thread {
            val result = runCatching { ArboModelManager.installCustom(appContext, onnx, config) }
            runOnUiThread {
                result.onSuccess { voice ->
                    customVoices.removeAll { it.key == voice.key }
                    customVoices.add(voice)
                    customVoiceStatus = "${voice.displayName} berhasil ditambahkan. Pilih di tab Buat Suara."
                }.onFailure { customVoiceStatus = "Gagal: ${it.message ?: it.javaClass.simpleName}" }
            }
        }.start()
    }

    private fun deleteCustomVoice(voice: ArboModelManager.Persona) {
        ArboOnnxSynthesizer.release()
        CustomVoices.remove(this, voice)
        customVoices.removeAll { it.key == voice.key }
        customVoiceStatus = "${voice.displayName} dihapus."
    }

    private fun refreshArboModels() {
        omarModelStatus = ArboModelManager.status(this, ArboModelManager.Persona.OMAR)
        ninaModelStatus = ArboModelManager.status(this, ArboModelManager.Persona.NINA)
        paradeeModelStatus = ArboModelManager.status(this, ArboModelManager.Persona.PARADEE)
    }

    private fun importArboModel(uri: Uri, personaName: String) {
        val persona = when (personaName.lowercase(Locale.ROOT)) {
            "omar" -> ArboModelManager.Persona.OMAR
            "nina" -> ArboModelManager.Persona.NINA
            "paradee" -> ArboModelManager.Persona.PARADEE
            else -> return
        }
        fun show(text: String) {
            when (persona) {
                ArboModelManager.Persona.OMAR -> omarModelStatus = text
                ArboModelManager.Persona.NINA -> ninaModelStatus = text
                else -> paradeeModelStatus = text
            }
        }
        show("Menyalin dan memvalidasi model ${persona.displayName}…")
        Thread {
            val result = runCatching {
                if (persona == ArboModelManager.Persona.PARADEE) ArboModelManager.installParadee(this, uri)
                else ArboModelManager.install(this, persona, uri)
            }
            runOnUiThread {
                show(result.getOrElse { error -> "Gagal memasang ${persona.displayName}: ${error.message ?: error.javaClass.simpleName}" })
            }
        }.start()
    }

    override fun onDestroy() {
        if (isRecording) runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        stopPersonalPlayback()
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}

@Composable
private fun PersonalTtsScreen(
    engineReady: Boolean,
    languageAvailable: Boolean,
    status: String,
    voices: List<Voice>,
    selectedVoice: Voice?,
    onVoiceSelected: (Voice) -> Unit,
    onSpeak: (String, Float, Float) -> Unit,
    neuralBusy: Boolean,
    neuralStatus: String,
    neuralFile: File?,
    onGenerateNeural: (ArboModelManager.Persona, String, Float, Float, Float, Boolean) -> Unit,
    onPlayNeural: () -> Unit,
    customVoices: List<ArboModelManager.Persona>,
    customVoiceStatus: String,
    onInstallCustomVoice: (Uri, Uri) -> Unit,
    onDeleteCustomVoice: (ArboModelManager.Persona) -> Unit,
    history: List<HistoryEntry>,
    onHistoryAction: (HistoryEntry, String, Uri?) -> Unit,
    neuralProgress: Float,
    onCancelNeural: () -> Unit,
    onExportNeural: (Uri) -> Unit,
    onStop: () -> Unit,
    omarModelStatus: String,
    ninaModelStatus: String,
    paradeeModelStatus: String,
    onImportArboModel: (Uri, String) -> Unit,
    personalVoices: List<VoiceProfile>,
    isRecording: Boolean,
    recordingMessage: String,
    playingFile: String?,
    onStartRecording: (String) -> Unit,
    onStopRecording: (String) -> Unit,
    onPlayPersonalVoice: (File) -> Unit,
    onDeletePersonalVoice: (File) -> Unit,
    onStopPersonalPlayback: () -> Unit,
    samplePreparationStatus: Map<String, String>,
    preparingSample: String?,
    onPrepareVoiceSample: (File) -> Unit,
    onImportVoiceSample: (Uri, String) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { appSettings(context) }
    var text by remember { mutableStateOf(prefs.getString("text", null) ?: "Halo! Ini adalah suara dari aplikasi suaraKita.") }
    var rate by remember { mutableFloatStateOf(prefs.getFloat("rate", 1.0f)) }
    var pitch by remember { mutableFloatStateOf(prefs.getFloat("pitch", 1.0f)) }
    var pitchSemi by remember { mutableFloatStateOf(prefs.getFloat("pitchSemi", 0f)) }
    var pause by remember { mutableFloatStateOf(prefs.getFloat("pause", 0.25f)) }
    var volume by remember { mutableFloatStateOf(prefs.getFloat("volume", 1.0f)) }
    var tab by remember { mutableStateOf(0) }
    var showVoiceOptions by remember { mutableStateOf(false) }
    var profileName by remember { mutableStateOf("Suara Saya") }
    var noise by remember { mutableFloatStateOf(prefs.getFloat("noise", 0.667f)) }
    var noiseW by remember { mutableFloatStateOf(prefs.getFloat("noiseW", 0.8f)) }
    var baseStyle by remember { mutableStateOf(prefs.getString("baseStyle", "normal") ?: "normal") }
    var emotionText by remember { mutableStateOf(StyleStore.loadEmotions(context)) }
    var pendingOnnx by remember { mutableStateOf<Uri?>(null) }
    val customConfigPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val onnx = pendingOnnx
        pendingOnnx = null
        if (uri != null && onnx != null) onInstallCustomVoice(onnx, uri)
    }
    val customOnnxPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingOnnx = uri
            customConfigPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
    }
    var styleText by remember { mutableStateOf(StyleStore.load(context)) }
    val styleMap = remember(styleText) { parseStyles(styleText) }
    var dictionary by remember { mutableStateOf(PronunciationStore.load(context)) }
    var speechEngine by remember {
        mutableStateOf(SpeechEngine.all(customVoices).firstOrNull { it.id == prefs.getString("engine", null) } ?: SpeechEngine.SYSTEM)
    }
    LaunchedEffect(text, rate, pitch, pitchSemi, pause, volume, noise, noiseW, speechEngine, baseStyle) {
        prefs.edit().putString("text", text).putFloat("rate", rate).putFloat("pitch", pitch)
            .putFloat("pause", pause).putFloat("volume", volume).putFloat("noise", noise)
            .putFloat("noiseW", noiseW).putFloat("pitchSemi", pitchSemi).putString("engine", speechEngine.id).putString("baseStyle", baseStyle).apply()
    }
    var pendingEntry by remember { mutableStateOf<HistoryEntry?>(null) }
    val wavHistory = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        pendingEntry?.let { if (uri != null) onHistoryAction(it, "wav", uri) }
    }
    val m4aHistory = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        pendingEntry?.let { if (uri != null) onHistoryAction(it, "m4a", uri) }
    }
    val srtHistory = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")) { uri ->
        pendingEntry?.let { if (uri != null) onHistoryAction(it, "srt", uri) }
    }
    var perLine by remember { mutableStateOf(false) }
    val wavSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if (uri != null) onExportNeural(uri)
    }
    val textPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()?.let { text = it.take(50_000) }
    }
    val omarModelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onImportArboModel(uri, "omar") }
    val paradeeModelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onImportArboModel(uri, "paradee") }
    val ninaModelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onImportArboModel(uri, "nina") }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onStartRecording(profileName)
    }
    val wavPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportVoiceSample(uri, profileName)
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Text("suaraKita", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.headlineMedium)
        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
            listOf("Buat Suara", "Riwayat", "Suara Pribadi", "Model", "Pengaturan").forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }
        key(tab) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (tab == 0) {
                    Text("SETELAN", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Naskah") }, minLines = 5)
                    OutlinedButton(onClick = { textPicker.launch(arrayOf("text/plain")) }) { Text("Impor naskah .txt") }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Pilih suara", style = MaterialTheme.typography.titleMedium)
                            SpeechEngine.all(customVoices).forEach { option ->
                                Row(
                                    Modifier.fillMaxWidth().selectable(selected = speechEngine == option, onClick = { speechEngine = option }),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = speechEngine == option, onClick = { speechEngine = option })
                                    Text(option.label)
                                }
                            }
                        }
                    }
                    if (speechEngine == SpeechEngine.SYSTEM) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Status engine", style = MaterialTheme.typography.titleMedium)
                        Text(status)
                        Text(if (languageAvailable) "Bahasa Indonesia: terdeteksi" else "Bahasa Indonesia: belum terverifikasi")
                        Text(if (engineReady) "Engine Android: siap" else "Engine Android: menyiapkan…")
                    }
                }

                    }
                if (speechEngine == SpeechEngine.SYSTEM) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Suara sistem", style = MaterialTheme.typography.titleMedium)
                            Text(selectedVoice?.name ?: "Suara default perangkat")
                            if (voices.isNotEmpty()) {
                                TextButton(onClick = { showVoiceOptions = !showVoiceOptions }) { Text(if (showVoiceOptions) "Tutup pilihan suara" else "Pilih suara Indonesia (${voices.size})") }
                                if (showVoiceOptions) voices.forEach { voice ->
                                    TextButton(onClick = { onVoiceSelected(voice); showVoiceOptions = false }) { Text(voice.name + if (voice.isNetworkConnectionRequired) " · online" else " · offline") }
                                }
                            } else Text("Daftar suara Indonesia mengikuti engine TTS yang terpasang di Android.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                    if (speechEngine != SpeechEngine.CLONE) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val neural = speechEngine.persona != null
                                if (speechEngine.persona == ArboModelManager.Persona.PARADEE) {
                                    Text("Paradee memakai kecepatan saja; variasi nada dan tempo tidak berpengaruh.", style = MaterialTheme.typography.bodySmall)
                                }
                                if (neural) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(checked = perLine, onCheckedChange = { perLine = it })
                                        Text("  Satu file per baris naskah")
                                    }
                                    Text("Karakter dasar (seluruh naskah)", style = MaterialTheme.typography.titleMedium)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        (listOf("normal") + styleNames(styleText)).forEach { name ->
                                            if (baseStyle == name) Button(onClick = { baseStyle = name }) { Text(name) }
                                            else OutlinedButton(onClick = { baseStyle = name }) { Text(name) }
                                        }
                                    }
                                    Text("Preset", style = MaterialTheme.typography.titleMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PRESETS.forEach { preset ->
                                            OutlinedButton(onClick = {
                                                rate = preset.rate; pause = preset.pause; volume = preset.volume
                                                noise = preset.noise; noiseW = preset.noiseW
                                            }) { Text(preset.label) }
                                        }
                                    }
                                }
                                Text("Kecepatan: ${"%.2f".format(rate)}x")
                                Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.6f..1.4f)
                                if (neural) {
                                    Text("Nada: ${"%+.1f".format(pitchSemi)} semiton")
                                    Slider(value = pitchSemi, onValueChange = { pitchSemi = it }, valueRange = -4f..4f)
                                    Text("Jeda antar kalimat: ${"%.2f".format(pause)} detik")
                                    Slider(value = pause, onValueChange = { pause = it }, valueRange = 0f..1.2f)
                                    Text("Volume: ${(volume * 100).toInt()}%")
                                    Slider(value = volume, onValueChange = { volume = it }, valueRange = 0.2f..1.0f)
                                    Text("Variasi nada: ${"%.2f".format(noise)}")
                                    Slider(value = noise, onValueChange = { noise = it }, valueRange = 0.1f..1.0f)
                                    Text("Variasi tempo: ${"%.2f".format(noiseW)}")
                                    Slider(value = noiseW, onValueChange = { noiseW = it }, valueRange = 0.1f..1.0f)
                                } else {
                                    Text("Pitch: ${"%.2f".format(pitch)}x")
                                    Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.7f..1.3f)
                                }
                            }
                        }
                    }
                    if (speechEngine.persona != null) {
                        Text("Gaya bicara: sisipkan tag di naskah", style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            styleNames(styleText).forEach { name -> OutlinedButton(onClick = { text = "$text [$name] " }) { Text("[$name]") } }
                        }
                        Text("Tag berlaku sampai [normal] atau tag berikutnya.", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (tab == 1) {
                    Text("Riwayat hasil", style = MaterialTheme.typography.titleLarge)
                    if (history.isEmpty()) Text("Belum ada hasil. Suara Omar/Nina yang dibuat tersimpan di sini.")
                    history.forEach { entry ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(entry.text.replace("\n", " ").take(70), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${entry.persona} · ${"%.1f".format(entry.seconds)} detik · " +
                                        java.text.SimpleDateFormat("dd MMM HH:mm", Locale("id")).format(java.util.Date(entry.createdAt)),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                val file = HistoryStore.wavFile(context, entry.id).absolutePath
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (playingFile == file) OutlinedButton(onClick = onStopPersonalPlayback) { Text("Hentikan") }
                                    else Button(onClick = { onHistoryAction(entry, "play", null) }) { Text("Putar") }
                                    OutlinedButton(onClick = { pendingEntry = entry; wavHistory.launch("suarakita-${entry.id}.wav") }) { Text("WAV") }
                                    OutlinedButton(onClick = { pendingEntry = entry; m4aHistory.launch("suarakita-${entry.id}.m4a") }) { Text("M4A") }
                                    OutlinedButton(onClick = { pendingEntry = entry; srtHistory.launch("suarakita-${entry.id}.srt") }) { Text("SRT") }
                                    OutlinedButton(onClick = { onHistoryAction(entry, "share-m4a", null) }) { Text("Bagikan M4A") }
                                    OutlinedButton(onClick = { onHistoryAction(entry, "share-wav", null) }) { Text("Bagikan WAV") }
                                    TextButton(onClick = { onHistoryAction(entry, "delete", null) }) { Text("Hapus") }
                                }
                            }
                        }
                    }
                    Text(neuralStatus, style = MaterialTheme.typography.bodySmall)
                } else if (tab == 2) {
                Text("Suara Pribadi", style = MaterialTheme.typography.titleLarge)
                Text("Kamu bisa merekam langsung atau mengimpor file WAV dari perangkat lain. Untuk hasil lebih bersih, rekam di ruangan tenang lalu impor WAV. Tombol persiapan menormalkan format menjadi WAV mono PCM 16-bit 22.05 kHz secara offline.", style = MaterialTheme.typography.bodyMedium)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = profileName, onValueChange = { profileName = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Nama profil suara") }, singleLine = true)
                        if (!isRecording) {
                            Button(onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    onStartRecording(profileName)
                                } else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                            }, modifier = Modifier.fillMaxWidth()) { Text("Mulai Rekam") }
                        } else {
                            Text("● MEREKAM", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
                            Button(onClick = { onStopRecording(profileName) }, modifier = Modifier.fillMaxWidth()) { Text("Selesai & Simpan") }
                        }
                        OutlinedButton(onClick = { wavPicker.launch(arrayOf("audio/wav", "audio/x-wav", "audio/vnd.wave")) }, modifier = Modifier.fillMaxWidth(), enabled = !isRecording) { Text("Impor file WAV") }
                        Text(recordingMessage, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("Koleksi suara (${personalVoices.size})", style = MaterialTheme.typography.titleMedium)
                if (personalVoices.isEmpty()) {
                    Text("Belum ada rekaman. Buat profil pertama melalui tombol Mulai Rekam.", style = MaterialTheme.typography.bodySmall)
                } else personalVoices.forEach { profile ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(profile.name, style = MaterialTheme.typography.titleMedium)
                            Text("Sumber · ${profile.file.extension.uppercase(Locale.ROOT)} · ${(profile.file.length() / 1024).coerceAtLeast(1)} KB", style = MaterialTheme.typography.bodySmall)
                            val preparedFile = File(profile.file.parentFile, profile.file.nameWithoutExtension + "_prepared_22050.wav")
                            if (preparedFile.exists()) Text("Sampel siap · WAV mono PCM 16-bit · 22.05 kHz · ${(preparedFile.length() / 1024).coerceAtLeast(1)} KB", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (playingFile == profile.file.absolutePath) OutlinedButton(onClick = onStopPersonalPlayback) { Text("Hentikan") }
                                else Button(onClick = { onPlayPersonalVoice(profile.file) }) { Text("Dengarkan") }
                                TextButton(onClick = { onDeletePersonalVoice(profile.file) }) { Text("Hapus") }
                            }
                            OutlinedButton(
                                onClick = { onPrepareVoiceSample(profile.file) },
                                enabled = preparingSample == null
                            ) { Text(if (preparedFile.exists()) "Buat ulang WAV" else "Siapkan sampel") }
                            samplePreparationStatus[profile.file.absolutePath]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }

                } else if (tab == 3) {
                Text("Suara bawaan ArboTTS", style = MaterialTheme.typography.titleLarge)
                Text("Pasang model Omar dan Nina secara terpisah. Konfigurasi fonem yang cocok sudah disertakan di aplikasi; kamu hanya perlu memilih file ONNX masing-masing.", style = MaterialTheme.typography.bodyMedium)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Omar · suara pria", style = MaterialTheme.typography.titleMedium)
                        Text(omarModelStatus, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { omarModelPicker.launch(arrayOf("application/octet-stream", "application/onnx", "*/*")) }) { Text("Pasang model Omar (.onnx)") }
                    }
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Nina · suara wanita", style = MaterialTheme.typography.titleMedium)
                        Text(ninaModelStatus, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { ninaModelPicker.launch(arrayOf("application/octet-stream", "application/onnx", "*/*")) }) { Text("Pasang model Nina (.onnx)") }
                    }
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Paradee Nano · 24 kHz", style = MaterialTheme.typography.titleMedium)
                        Text("Model kecil (sekitar 9 MB), satu suara. Kosakata dan frontend sudah ada di aplikasi; pilih file arbo_paradee_8m.onnx.", style = MaterialTheme.typography.bodySmall)
                        Text(paradeeModelStatus, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { paradeeModelPicker.launch(arrayOf("application/octet-stream", "application/onnx", "*/*")) }) { Text("Pasang model Paradee (.onnx)") }
                    }
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Tambah model suara", style = MaterialTheme.typography.titleMedium)
                        Text("Untuk model format ArboTTS/Piper (VITS) berfonem Indonesia. Pilih file .onnx, lalu file konfigurasinya (.json). Input model harus: input, input_lengths, scales.", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { customOnnxPicker.launch(arrayOf("application/octet-stream", "application/onnx", "*/*")) }) { Text("Tambah Model Suara") }
                        if (customVoiceStatus.isNotEmpty()) Text(customVoiceStatus, style = MaterialTheme.typography.bodySmall)
                        customVoices.forEach { voice ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(voice.displayName)
                                TextButton(onClick = {
                                    if (speechEngine.persona == voice) speechEngine = SpeechEngine.SYSTEM
                                    onDeleteCustomVoice(voice)
                                }) { Text("Hapus") }
                            }
                        }
                    }
                }
                } else {
                    Text("Kamus pelafalan", style = MaterialTheme.typography.titleLarge)
                    Text("Satu baris satu kata: kata=ucapan. Berlaku untuk Omar dan Nina.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = dictionary,
                        onValueChange = { dictionary = it; PronunciationStore.save(context, it) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 8
                    )
                    Text("Gaya bicara (hanya Omar dan Nina)", style = MaterialTheme.typography.titleLarge)
                    Text("Satu baris satu gaya, bisa diedit langsung tanpa build. Pakai di naskah dengan [nama], akhiri dengan [normal].", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = styleText,
                        onValueChange = { styleText = it; StyleStore.save(context, it) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 10
                    )
                    OutlinedButton(onClick = { styleText = DEFAULT_STYLES; StyleStore.save(context, DEFAULT_STYLES) }) { Text("Kembalikan gaya bawaan") }
                    Text("Naskah berlabel", style = MaterialTheme.typography.titleLarge)
                    Text("Naskah dengan baris seperti \"VO01 — Curious, mysterious\" dibuat satu file per bagian. Kata arahan di baris itu dipetakan ke gaya di bawah.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = emotionText,
                        onValueChange = { emotionText = it; StyleStore.saveEmotions(context, it) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 6
                    )
                    OutlinedButton(onClick = { emotionText = DEFAULT_EMOTIONS; StyleStore.saveEmotions(context, DEFAULT_EMOTIONS) }) { Text("Kembalikan peta emosi bawaan") }
                    Text("Ini efek buatan, bukan model yang dilatih untuk gaya itu. Tag yang tidak dikenal ikut dibacakan.", style = MaterialTheme.typography.bodySmall)
                    Text("suaraKita 0.13.0", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (tab == 0) {
            // PROSES: always visible, visually separate from the settings above.
            Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primaryContainer, tonalElevation = 6.dp) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("PROSES", style = MaterialTheme.typography.titleMedium)
                    val persona = speechEngine.persona
                    if (speechEngine == SpeechEngine.CLONE) {
                        Text("Voice cloning belum tersedia.")
                    } else if (persona == null) {
                        Text(status, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { onSpeak(stripStyleTags(text, styleMap).trim(), rate, pitch) }, enabled = engineReady && text.isNotBlank()) { Text("Putar") }
                            OutlinedButton(onClick = onStop, enabled = engineReady) { Text("Hentikan") }
                        }
                    } else {
                        Text(neuralStatus, style = MaterialTheme.typography.bodySmall)
                        if (neuralBusy) {
                            LinearProgressIndicator(progress = neuralProgress, modifier = Modifier.fillMaxWidth())
                            OutlinedButton(onClick = onCancelNeural) { Text("Batal") }
                        } else {
                            Button(
                                onClick = { onGenerateNeural(persona, text.trim(), rate, noise, noiseW, perLine) },
                                enabled = text.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Buat suara ${persona.displayName}") }
                        }
                        if (neuralFile != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (playingFile == neuralFile.absolutePath) OutlinedButton(onClick = onStopPersonalPlayback) { Text("Hentikan") }
                                else Button(onClick = onPlayNeural) { Text("Putar hasil") }
                                OutlinedButton(onClick = { wavSaver.launch(neuralFile.name) }) { Text("Simpan WAV") }
                            }
                        }
                    }
                }
            }
        }
    }
}
