package id.suarakita.personaltts

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var engineReady by mutableStateOf(false)
    private var status by mutableStateOf("Menyiapkan mesin suara…")
    private var languageAvailable by mutableStateOf(false)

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
                        onSpeak = { text ->
                            val result = tts?.speak(
                                text,
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "suaraKita-${System.currentTimeMillis()}"
                            )
                            if (result == TextToSpeech.ERROR) {
                                status = "Gagal memulai suara. Periksa mesin TTS perangkat."
                            } else {
                                status = "Sedang membacakan teks."
                            }
                        },
                        onStop = {
                            tts?.stop()
                            status = "Pemutaran dihentikan."
                        }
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
            status = if (languageAvailable) {
                "Mesin siap. Dukungan bahasa Indonesia terdeteksi."
            } else {
                "Mesin siap, tetapi data suara Indonesia belum tersedia atau belum didukung."
            }
            tts?.setSpeechRate(1.0f)
        } else {
            status = "Mesin Text-to-Speech gagal diinisialisasi."
        }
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
    onSpeak: (String) -> Unit,
    onStop: () -> Unit
) {
    var text by remember {
        mutableStateOf("Halo! Ini adalah suara dari aplikasi suaraKita.")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("suaraKita", style = MaterialTheme.typography.headlineLarge)
        Text(
            "Personal TTS · Ruang kerja suara",
            style = MaterialTheme.typography.titleMedium
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Status mesin", style = MaterialTheme.typography.titleMedium)
                Text(status)
                Text(
                    if (languageAvailable) "Bahasa Indonesia: terdeteksi"
                    else "Bahasa Indonesia: belum terverifikasi"
                )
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

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { onSpeak(text.trim()) },
                enabled = engineReady && text.isNotBlank()
            ) {
                Text("Putar")
            }
            OutlinedButton(
                onClick = onStop,
                enabled = engineReady
            ) {
                Text("Hentikan")
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text("Ruang berikutnya", style = MaterialTheme.typography.titleLarge)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Manajemen suara")
                Text("Tempat untuk suara bawaan dan rekaman suara pribadi.")
                Text("Proyek & riwayat")
                Text("Tempat menyimpan teks, pengaturan suara, dan hasil audio.")
                Text("Audio workspace")
                Text("Tahap berikutnya: kecepatan, pitch, volume, potong, gabung, dan ekspor.")
            }
        }

        Text(
            "Catatan: versi awal menggunakan mesin TTS Android. Ketersediaan suara offline " +
                "bergantung pada engine dan paket suara yang terpasang di perangkat.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
