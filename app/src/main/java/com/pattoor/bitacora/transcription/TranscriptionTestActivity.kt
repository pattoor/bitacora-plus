package com.pattoor.bitacora.transcription

import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.pattoor.bitacora.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TranscriptionTestActivity : AppCompatActivity() {
    private lateinit var providerSpinner: Spinner
    private lateinit var resultText: TextView
    private lateinit var progress: ProgressBar
    private var selectedAudio: File? = null

    private val openAudio = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch {
                selectedAudio = copyToPrivateCache(uri)
                resultText.text = selectedAudio?.name ?: "No se pudo abrir el audio"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_transcription_test)
        providerSpinner = findViewById(R.id.provider_spinner)
        resultText = findViewById(R.id.transcription_result)
        progress = findViewById(R.id.transcription_progress)
        val values = listOf(
            TranscriptionProvider.NATIVE_ANDROID,
            TranscriptionProvider.VOSK,
            TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK,
        )
        providerSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            values.map { it.name },
        )
        findViewById<Button>(R.id.button_choose_audio).setOnClickListener {
            openAudio.launch(arrayOf("audio/*", "application/octet-stream"))
        }
        findViewById<Button>(R.id.button_run_transcription).setOnClickListener {
            runTranscription(values[providerSpinner.selectedItemPosition])
        }
    }

    private fun runTranscription(provider: TranscriptionProvider) {
        val audio = selectedAudio
        if (audio == null) {
            resultText.text = "Elige un archivo WAV guardado primero."
            return
        }
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val transcriber: Transcriber = when (provider) {
                TranscriptionProvider.NATIVE_ANDROID -> NativeAndroidTranscriber(this@TranscriptionTestActivity)
                TranscriptionProvider.VOSK -> VoskTranscriber(this@TranscriptionTestActivity)
                TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK -> TranscriptionSelector(
                    NativeAndroidTranscriber(this@TranscriptionTestActivity),
                    VoskTranscriber(this@TranscriptionTestActivity),
                ).let { selector ->
                    object : Transcriber {
                        override val provider = TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK

                        override suspend fun availability(languageTag: String) =
                            TranscriberAvailability.Available

                        override suspend fun transcribe(audioFile: File, languageTag: String) =
                            selector.transcribe(provider, audioFile, languageTag)
                    }
                }

                TranscriptionProvider.DISABLED -> error("Disabled provider")
            }
            val result = transcriber.transcribe(audio, "es-ES")
            progress.visibility = View.GONE
            resultText.text = result.fold(
                onSuccess = { "${it.text}\n\nProveedor: ${it.provider}\nTiempo: ${it.processingTimeMs} ms" },
                onFailure = { "Falló sin borrar el audio: ${it.message}" },
            )
        }
    }

    private suspend fun copyToPrivateCache(uri: Uri): File = withContext(Dispatchers.IO) {
        val destination = File(cacheDir, "transcription-input-${System.currentTimeMillis()}")
        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "No se pudo abrir el audio" }
            destination.outputStream().use { output -> input.copyTo(output) }
        }
        destination
    }
}

