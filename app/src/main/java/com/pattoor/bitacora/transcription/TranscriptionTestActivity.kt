package com.pattoor.bitacora.transcription

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.pattoor.bitacora.R
import com.pattoor.bitacora.data.BitacoraDatabase
import com.pattoor.bitacora.data.RecordRepository
import com.pattoor.bitacora.domain.AssetState
import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.Record
import com.pattoor.bitacora.storage.PrivateAssetStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TranscriptionTestActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_RECORD_ID = "transcription_record_id"
    }

    private lateinit var providerSpinner: Spinner
    private lateinit var resultText: TextView
    private lateinit var sourceText: TextView
    private lateinit var availabilityText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var runButton: Button
    private lateinit var chooseButton: Button
    private lateinit var repository: RecordRepository
    private lateinit var assetStore: PrivateAssetStore
    private var selectedAudio: File? = null
    private var languageTag: String = "es-ES"
    private var sourceRequestId = 0L

    private val providerValues = listOf(
        TranscriptionProvider.NATIVE_ANDROID,
        TranscriptionProvider.VOSK,
        TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK,
    )

    private val openAudio = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val requestId = ++sourceRequestId
            lifecycleScope.launch {
                try {
                    val file = copyToPrivateCache(uri)
                    if (requestId != sourceRequestId) return@launch
                    selectedAudio = file
                    runButton.isEnabled = true
                    sourceText.text = getString(
                        R.string.transcription_source_external,
                        file.name,
                    )
                    availabilityText.text = ""
                    resultText.text = getString(R.string.transcription_ready)
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    if (requestId != sourceRequestId) return@launch
                    selectedAudio = null
                    runButton.isEnabled = false
                    resultText.text = formatFailure(error)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_transcription_test)
        providerSpinner = findViewById(R.id.provider_spinner)
        sourceText = findViewById(R.id.transcription_source)
        availabilityText = findViewById(R.id.transcription_availability)
        resultText = findViewById(R.id.transcription_result)
        progress = findViewById(R.id.transcription_progress)
        runButton = findViewById(R.id.button_run_transcription)
        chooseButton = findViewById(R.id.button_choose_audio)
        val database = BitacoraDatabase.create(this)
        assetStore = PrivateAssetStore(filesDir)
        repository = RecordRepository(database, assetStore)
        providerSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            providerValues.map(::providerLabel),
        )
        chooseButton.setOnClickListener {
            openAudio.launch(arrayOf("audio/*", "application/octet-stream"))
        }
        runButton.isEnabled = false
        runButton.setOnClickListener {
            val provider = providerValues.getOrElse(providerSpinner.selectedItemPosition) {
                TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK
            }
            runTranscription(provider)
        }

        val rawRecordId = intent.getStringExtra(EXTRA_RECORD_ID)
        val recordId = rawRecordId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (rawRecordId != null && recordId == null) {
            resultText.text = getString(R.string.transcription_record_not_found)
        } else if (recordId != null) {
            val requestId = ++sourceRequestId
            lifecycleScope.launch { loadRecording(recordId, requestId) }
        } else {
            sourceText.text = getString(R.string.transcription_no_audio)
        }
    }

    private suspend fun loadRecording(recordId: UUID, requestId: Long) {
        val loaded = withContext(Dispatchers.IO) {
            try {
                val record = repository.getRecord(recordId)
                    ?: return@withContext RecordingSource(
                        file = null,
                        description = getString(R.string.transcription_record_not_found),
                    )
                val asset = repository.getAssets(recordId).firstOrNull {
                    it.type == AssetType.AUDIO || it.type == AssetType.VOICE_NOTE
                } ?: return@withContext RecordingSource(
                    file = null,
                    description = recordingDescription(record, null, null),
                )
                val state = repository.refreshAssetIntegrity(asset.id)
                val file = assetStore.resolve(asset.relativePath)
                if (state != AssetState.PRESENT || file == null || !file.isFile) {
                    RecordingSource(
                        file = null,
                        description = recordingDescription(record, asset.mimeType, state),
                    )
                } else {
                    RecordingSource(
                        file = file,
                        description = recordingDescription(record, asset.mimeType, state),
                    )
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Throwable) {
                RecordingSource(file = null, description = formatFailure(error))
            }
        }
        if (requestId != sourceRequestId) return
        selectedAudio = loaded.file
        runButton.isEnabled = loaded.file != null
        sourceText.text = loaded.description
        resultText.text = if (loaded.file != null) {
            getString(R.string.transcription_ready)
        } else {
            getString(R.string.transcription_file_missing)
        }
    }

    private fun runTranscription(provider: TranscriptionProvider) {
        val audio = selectedAudio
        if (audio == null || !audio.isFile) {
            resultText.text = getString(R.string.transcription_no_audio)
            return
        }
        progress.visibility = View.VISIBLE
        runButton.isEnabled = false
        chooseButton.isEnabled = false
        availabilityText.text = getString(R.string.transcription_checking)
        lifecycleScope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    executeTranscription(provider, audio)
                }
                availabilityText.text = outcome.availability
                resultText.text = outcome.result.fold(
                    onSuccess = {
                        buildString {
                            append(it.text)
                            append("\n\n")
                            append("Proveedor: ")
                            append(providerLabel(it.provider))
                            append("\nTiempo: ")
                            append(it.processingTimeMs)
                            append(" ms")
                        }
                    },
                    onFailure = { formatFailure(it) },
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Throwable) {
                availabilityText.text = getString(R.string.transcription_provider_error)
                resultText.text = formatFailure(error)
            } finally {
                progress.visibility = View.GONE
                runButton.isEnabled = selectedAudio?.isFile == true
                chooseButton.isEnabled = true
            }
        }
    }

    private suspend fun executeTranscription(
        provider: TranscriptionProvider,
        audio: File,
    ): TranscriptionDiagnostic {
        val native = NativeAndroidTranscriber(this)
        val vosk = VoskTranscriber(this)
        val selector = TranscriptionSelector(native, vosk)
        return when (provider) {
            TranscriptionProvider.NATIVE_ANDROID -> {
                val availability = native.availability(languageTag)
                if (availability is TranscriberAvailability.Unavailable) {
                    TranscriptionDiagnostic(
                        availability = "Native Android: ${availability.reason}",
                        result = Result.failure(IllegalStateException(availability.reason)),
                    )
                } else {
                    TranscriptionDiagnostic(
                        availability = "Native Android: disponible",
                        result = selector.transcribe(provider, audio, languageTag),
                    )
                }
            }

            TranscriptionProvider.VOSK -> {
                val availability = vosk.availability(languageTag)
                if (availability is TranscriberAvailability.Unavailable) {
                    TranscriptionDiagnostic(
                        availability = "Vosk: ${availability.reason}",
                        result = Result.failure(IllegalStateException(availability.reason)),
                    )
                } else {
                    TranscriptionDiagnostic(
                        availability = "Vosk: disponible",
                        result = selector.transcribe(provider, audio, languageTag),
                    )
                }
            }

            TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK -> {
                val nativeAvailability = native.availability(languageTag)
                val voskAvailability = vosk.availability(languageTag)
                val summary = buildString {
                    append("Native Android: ")
                    append(availabilityReason(nativeAvailability))
                    append("\nVosk: ")
                    append(availabilityReason(voskAvailability))
                }
                if (nativeAvailability is TranscriberAvailability.Unavailable &&
                    voskAvailability is TranscriberAvailability.Unavailable
                ) {
                    TranscriptionDiagnostic(
                        availability = summary,
                        result = Result.failure(
                            IllegalStateException("Ningún proveedor local está disponible"),
                        ),
                    )
                } else {
                    TranscriptionDiagnostic(
                        availability = summary,
                        result = selector.transcribe(provider, audio, languageTag),
                    )
                }
            }

            TranscriptionProvider.DISABLED -> TranscriptionDiagnostic(
                availability = getString(R.string.transcription_disabled),
                result = Result.failure(IllegalStateException("Transcription is disabled")),
            )
        }
    }

    private fun availabilityReason(availability: TranscriberAvailability): String =
        when (availability) {
            TranscriberAvailability.Available -> "disponible"
            is TranscriberAvailability.Unavailable -> availability.reason
        }

    private fun recordingDescription(
        record: Record,
        mimeType: String?,
        state: AssetState?,
    ): String = buildString {
        append(record.title ?: record.mode.name)
        append("\nEstado del registro: ")
        append(record.state.name)
        append("\nAudio: ")
        append(mimeType ?: getString(R.string.recording_audio_missing))
        if (state != null) {
            append("\nIntegridad: ")
            append(state.name)
        }
        if (!record.transcript.isNullOrBlank()) {
            append("\nTranscripción guardada: ")
            append(record.transcript)
        }
    }

    private fun providerLabel(provider: TranscriptionProvider): String = when (provider) {
        TranscriptionProvider.NATIVE_ANDROID -> getString(R.string.provider_native)
        TranscriptionProvider.VOSK -> getString(R.string.provider_vosk)
        TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK -> getString(R.string.provider_automatic)
        TranscriptionProvider.DISABLED -> getString(R.string.transcription_disabled)
    }

    private fun formatFailure(error: Throwable): String = buildString {
        append(error::class.java.simpleName)
        error.message?.takeIf { it.isNotBlank() }?.let {
            append(": ")
            append(it)
        }
        append("\n\n")
        append(getString(R.string.transcription_original_preserved))
    }

    private suspend fun copyToPrivateCache(uri: Uri): File = withContext(Dispatchers.IO) {
        val destination = File(cacheDir, "transcription-input-${System.currentTimeMillis()}")
        try {
            contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "No se pudo abrir el audio" }
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            destination
        } catch (error: Throwable) {
            destination.delete()
            throw error
        }
    }

    private data class RecordingSource(
        val file: File?,
        val description: String,
    )

    private data class TranscriptionDiagnostic(
        val availability: String,
        val result: Result<TranscriptionResult>,
    )
}

