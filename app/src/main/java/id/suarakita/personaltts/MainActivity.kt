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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** Split long input into sentence-aware chunks below conservative Android TTS limits. */
private fun splitTextForSpeech(input: String, maxChunkLength: Int = 1800): List<String> {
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

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var engineReady by mutableStateOf(false)
    private var languageAvailable by mutableStateOf(false)
    private var status by mutableStateOf("Menyiapkan mesin suara sistem…")
    private val voices = mutableStateListOf<Voice>()
    private var selectedVoice by mutableStateOf<Voice?>(null)
    private var modelStatus by mutableStateOf("Belum ada model ArboTTS yang diimpor.")
    private var modelDetails by mutableStateOf("")
    private var modelFileName by mutableStateOf("")

    private val personalVoices = mutableStateListOf<VoiceProfile>()
    private val samplePreparationStatus = mutableStateMapOf<String, String>()
    private var preparingSample by mutableStateOf<String?>(null)
    private var isRecording by mutableStateOf(false)
    private var recordingMessage by mutableStateOf("Rekaman disimpan hanya di perangkat ini.")
    private var recorder: MediaRecorder? = null
    private var currentRecordingFile: File? = null
    private var player: MediaPlayer? = null
    private var playingFile by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshPersonalVoices()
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
                        onSpeak = { text, rate, pitch ->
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
                        modelStatus = modelStatus,
                        modelDetails = modelDetails,
                        modelFileName = modelFileName,
                        onImportModel = { uri -> importAndInspectModel(uri) },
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

    private fun importAndInspectModel(uri: Uri) {
        modelStatus = "Menyalin dan memeriksa model ONNX…"
        modelDetails = ""
        Thread {
            try {
                val modelDir = File(filesDir, "models").apply { mkdirs() }
                val displayName = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: "model.onnx"
                require(displayName.endsWith(".onnx", ignoreCase = true)) {
                    "File yang dipilih bernama '$displayName', bukan file .onnx. Pilih file model utama berekstensi .onnx."
                }
                val safeFileName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100)
                val destination = File(modelDir, safeFileName)
                contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "File tidak dapat dibaca dari penyimpanan." }
                    FileOutputStream(destination).use { output -> input.copyTo(output) }
                }
                require(destination.length() > 1024) { "File ONNX terlalu kecil (${destination.length()} byte). File mungkin tidak lengkap." }
                val environment = OrtEnvironment.getEnvironment()
                val options = OrtSession.SessionOptions()
                val session = try { environment.createSession(destination.absolutePath, options) } finally { options.close() }
                val inputNames = session.inputNames.joinToString(", ")
                val outputNames = session.outputNames.joinToString(", ")
                session.close()
                runOnUiThread {
                    modelFileName = destination.name
                    modelStatus = "Model ONNX berhasil dibuka oleh ONNX Runtime Android."
                    modelDetails = "Input: $inputNames\nOutput: $outputNames\nUkuran: ${destination.length() / 1024 / 1024} MB"
                }
            } catch (error: Exception) {
                runOnUiThread {
                    modelStatus = "Pemeriksaan model gagal."
                    val causes = generateSequence(error as Throwable?) { it.cause }
                        .joinToString("\n") { "${it.javaClass.simpleName}: ${it.message ?: "tanpa detail"}" }
                    modelDetails = "Detail diagnostik:\n$causes\n\nCatatan: file .onnx saja belum tentu cukup. Model dapat memerlukan file konfigurasi/vocabulary pendamping, operator khusus, atau bentuk input yang sesuai. Pemeriksaan ini belum menjalankan sintesis."
                }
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
    onStop: () -> Unit,
    modelStatus: String,
    modelDetails: String,
    modelFileName: String,
    onImportModel: (Uri) -> Unit,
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
    var text by remember { mutableStateOf("Halo! Ini adalah suara dari aplikasi suaraKita.") }
    var rate by remember { mutableFloatStateOf(1.0f) }
    var pitch by remember { mutableFloatStateOf(1.0f) }
    var showVoiceOptions by remember { mutableStateOf(false) }
    var profileName by remember { mutableStateOf("Suara Saya") }
    val context = LocalContext.current
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onImportModel(uri) }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onStartRecording(profileName)
    }
    val wavPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportVoiceSample(uri, profileName)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("suaraKita", style = MaterialTheme.typography.headlineLarge)
        Text("Personal TTS · Ruang kerja suara", style = MaterialTheme.typography.titleMedium)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Status engine", style = MaterialTheme.typography.titleMedium)
                Text(status)
                Text(if (languageAvailable) "Bahasa Indonesia: terdeteksi" else "Bahasa Indonesia: belum terverifikasi")
                Text(if (engineReady) "Engine Android: siap" else "Engine Android: menyiapkan…")
            }
        }

        Text("Buat suara", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Teks yang akan dibacakan") }, minLines = 5)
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
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Pengaturan suara", style = MaterialTheme.typography.titleMedium)
                Text("Kecepatan: ${"%.2f".format(rate)}x")
                Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.6f..1.4f)
                Text("Pitch: ${"%.2f".format(pitch)}x")
                Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.7f..1.3f)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { onSpeak(text.trim(), rate, pitch) }, enabled = engineReady && text.isNotBlank()) { Text("Putar") }
            OutlinedButton(onClick = onStop, enabled = engineReady) { Text("Hentikan") }
        }

        Divider()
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
                    ) { Text(if (preparedFile.exists()) "Buat ulang WAV" else "Siapkan sampel untuk cloning") }
                    samplePreparationStatus[profile.file.absolutePath]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        Divider()
        Text("Lab ArboTTS · ONNX", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pemeriksaan model lokal", style = MaterialTheme.typography.titleMedium)
                Text("Pilih file utama berekstensi .onnx. Pemeriksaan hanya menguji apakah ONNX Runtime Android dapat membuka graph; ini belum membuktikan model siap menghasilkan suara. Beberapa model memerlukan file konfigurasi dan vocabulary pendamping.")
                Button(onClick = { modelPicker.launch(arrayOf("*/*")) }) { Text("Pilih file model ONNX") }
                Text(modelStatus, style = MaterialTheme.typography.bodyMedium)
                if (modelFileName.isNotBlank()) Text("File: $modelFileName", style = MaterialTheme.typography.bodySmall)
                if (modelDetails.isNotBlank()) Text(modelDetails, style = MaterialTheme.typography.bodySmall)
                Text("Catatan: tahap ini baru memvalidasi pembukaan model. Sintesis ArboTTS dan voice cloning belum aktif. WAV yang disiapkan di atas belum otomatis menjadi suara sintetis.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("Pemeriksaan kesiapan sampel", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Format referensi cloning", style = MaterialTheme.typography.titleMedium)
                Text("Persiapan lokal: decode M4A/AAC → mono → resampling 22.05 kHz → WAV PCM 16-bit. Aplikasi menampilkan durasi, peak, RMS, dan saran kualitas dasar.")
                Text("Ini adalah tahap persiapan audio, bukan voice cloning. Model ArboTTS Studio Clone pada arsip riset memakai stack Python/PyTorch/KittenTTS; belum tersedia sebagai engine Android offline yang teruji.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("Tahap pengembangan berikutnya", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("1. Frontend fonem Indonesia offline")
                Text("2. Integrasi input dan output model Omar/Nina")
                Text("3. Riwayat proyek dan pustaka audio")
                Text("4. Potong, gabung, jeda, dan ekspor WAV/MP3")
                Text("5. Integrasi model voice cloning offline untuk Suara Pribadi")
            }
        }
        Text("Versi 0.4.2 mendukung impor WAV sebagai alternatif rekaman mikrofon. Persiapan sampel dan pemeriksaan kualitas berjalan lokal; voice cloning belum diaktifkan.", style = MaterialTheme.typography.bodySmall)
    }
}
