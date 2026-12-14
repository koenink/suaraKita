package id.suarakita.personaltts

import android.net.Uri
import android.os.Bundle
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                            tts?.setSpeechRate(rate)
                            tts?.setPitch(pitch)
                            val result = tts?.speak(
                                text,
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "suaraKita-${System.currentTimeMillis()}"
                            )
                            status = if (result == TextToSpeech.ERROR) {
                                "Gagal memulai suara. Periksa engine TTS perangkat."
                            } else "Sedang membacakan teks dengan engine Android."
                        },
                        onStop = {
                            tts?.stop()
                            status = "Pemutaran dihentikan."
                        },
                        modelStatus = modelStatus,
                        modelDetails = modelDetails,
                        modelFileName = modelFileName,
                        onImportModel = { uri -> importAndInspectModel(uri) }
                    )
                }
            }
        }
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            engineReady = true
            val languageResult = tts?.setLanguage(Locale("id", "ID"))
            languageAvailable = languageResult != null &&
                languageResult != TextToSpeech.LANG_MISSING_DATA &&
                languageResult != TextToSpeech.LANG_NOT_SUPPORTED

            val available = tts?.voices
                ?.filter { it.locale.language == "id" }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                ?: emptyList()
            voices.clear()
            voices.addAll(available)
            selectedVoice = available.firstOrNull { !it.isNetworkConnectionRequired }
                ?: available.firstOrNull()
            selectedVoice?.let { tts?.setVoice(it) }

            status = when {
                !languageAvailable -> "Engine siap, tetapi data suara Indonesia belum tersedia."
                selectedVoice != null -> "Engine siap. Suara Indonesia ditemukan: ${available.size}."
                else -> "Engine siap. Menggunakan suara default perangkat."
            }
        } else {
            status = "Mesin Text-to-Speech gagal diinisialisasi."
        }
    }

    private fun importAndInspectModel(uri: Uri) {
        modelStatus = "Menyalin dan memeriksa model ONNX…"
        modelDetails = ""
        Thread {
            try {
                val modelDir = File(filesDir, "models").apply { mkdirs() }
                val destination = File(modelDir, "arbotts-imported.onnx")
                contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "File tidak dapat dibaca." }
                    FileOutputStream(destination).use { output -> input.copyTo(output) }
                }
                require(destination.length() > 1024) { "File terlalu kecil atau bukan model ONNX yang valid." }

                val environment = OrtEnvironment.getEnvironment()
                val options = OrtSession.SessionOptions()
                val session = try {
                    environment.createSession(destination.absolutePath, options)
                } finally {
                    options.close()
                }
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
                    modelStatus = "Pemeriksaan model gagal: ${error.message ?: error.javaClass.simpleName}"
                    modelDetails = "Pastikan file yang dipilih adalah model ONNX ArboTTS yang lengkap."
                }
            }
        }.start()
    }

    override fun onDestroy() {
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
    onImportModel: (Uri) -> Unit
) {
    var text by remember { mutableStateOf("Halo! Ini adalah suara dari aplikasi suaraKita.") }
    var rate by remember { mutableFloatStateOf(1.0f) }
    var pitch by remember { mutableFloatStateOf(1.0f) }
    var showVoiceOptions by remember { mutableStateOf(false) }
    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportModel(uri) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("suaraKita", style = MaterialTheme.typography.headlineLarge)
        Text("Personal TTS · Ruang kerja suara", style = MaterialTheme.typography.titleMedium)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Status engine", style = MaterialTheme.typography.titleMedium)
                Text(status)
                Text(if (languageAvailable) "Bahasa Indonesia: terdeteksi" else "Bahasa Indonesia: belum terverifikasi")
                Text(if (engineReady) "Engine Android: siap" else "Engine Android: menyiapkan…")
            }
        }

        Text("Buat suara", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Teks yang akan dibacakan") },
            minLines = 5
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Suara sistem", style = MaterialTheme.typography.titleMedium)
                Text(selectedVoice?.name ?: "Suara default perangkat")
                if (voices.isNotEmpty()) {
                    TextButton(onClick = { showVoiceOptions = !showVoiceOptions }) {
                        Text(if (showVoiceOptions) "Tutup pilihan suara" else "Pilih suara Indonesia (${voices.size})")
                    }
                    if (showVoiceOptions) {
                        voices.forEach { voice ->
                            TextButton(onClick = {
                                onVoiceSelected(voice)
                                showVoiceOptions = false
                            }) { Text(voice.name + if (voice.isNetworkConnectionRequired) " · online" else " · offline") }
                        }
                    }
                } else {
                    Text("Daftar suara Indonesia mengikuti engine TTS yang terpasang di Android.", style = MaterialTheme.typography.bodySmall)
                }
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
        Text("Lab ArboTTS · ONNX", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pemeriksaan model lokal", style = MaterialTheme.typography.titleMedium)
                Text("Impor file .onnx dari penyimpanan perangkat. Aplikasi akan mencoba membuka model dengan ONNX Runtime Android dan menampilkan nama input/output.")
                Button(onClick = { modelPicker.launch(arrayOf("*/*")) }) { Text("Pilih file model ONNX") }
                Text(modelStatus, style = MaterialTheme.typography.bodyMedium)
                if (modelFileName.isNotBlank()) Text("File: $modelFileName", style = MaterialTheme.typography.bodySmall)
                if (modelDetails.isNotBlank()) Text(modelDetails, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Catatan: tahap ini baru memvalidasi pembukaan model. Sintesis ArboTTS belum aktif karena frontend fonem Indonesia dan pemetaan input VITS belum diintegrasikan.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Text("Tahap pengembangan berikutnya", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("1. Frontend fonem Indonesia offline")
                Text("2. Integrasi input dan output model Omar/Nina")
                Text("3. Riwayat proyek dan pustaka audio")
                Text("4. Potong, gabung, jeda, dan ekspor WAV/MP3")
            }
        }

        Text(
            "Versi 0.2.0 masih menggunakan Android TextToSpeech untuk pemutaran. Ketersediaan suara offline bergantung pada paket suara yang terpasang. Tidak ada permintaan jaringan dari aplikasi ini.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
