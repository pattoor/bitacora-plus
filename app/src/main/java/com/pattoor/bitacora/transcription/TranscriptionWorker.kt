package com.pattoor.bitacora.transcription

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pattoor.bitacora.data.BitacoraDatabase
import com.pattoor.bitacora.data.RecordRepository
import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.TranscriptionMode
import com.pattoor.bitacora.settings.SettingsStore
import com.pattoor.bitacora.storage.PrivateAssetStore
import java.util.UUID
import kotlinx.coroutines.flow.first

class TranscriptionWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = BitacoraDatabase.create(applicationContext)
        val store = PrivateAssetStore(applicationContext.filesDir)
        val repository = RecordRepository(database, store)
        val settings = SettingsStore(applicationContext).settings.first()
        if (settings.transcriptionMode == TranscriptionMode.DISABLED) {
            return Result.success()
        }
        val selector = TranscriptionSelector(
            NativeAndroidTranscriber(applicationContext),
            VoskTranscriber(applicationContext),
        )
        while (true) {
            val record = repository.claimNextTranscription() ?: break
            val asset = repository.getAssets(record.id)
                .firstOrNull { it.type == AssetType.AUDIO || it.type == AssetType.VOICE_NOTE }
            val file = asset?.let { store.resolve(it.relativePath) }
            if (file == null || !file.isFile) {
                repository.failTranscription(record.id, "missing-audio")
                continue
            }
            val provider = when (settings.transcriptionMode) {
                TranscriptionMode.NATIVE_ANDROID -> TranscriptionProvider.NATIVE_ANDROID
                TranscriptionMode.VOSK -> TranscriptionProvider.VOSK
                TranscriptionMode.AUTOMATIC_OFFLINE_FALLBACK ->
                    TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK
                TranscriptionMode.DISABLED -> TranscriptionProvider.DISABLED
            }
            val result = selector.transcribe(provider, file, settings.languageTag)
            result.fold(
                onSuccess = { transcription ->
                    repository.completeTranscription(
                        record.id,
                        transcription.provider.name,
                        transcription.text,
                    )
                },
                onFailure = {
                    repository.failTranscription(record.id, provider.name)
                },
            )
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "bitacora-transcription-serial"

        fun enqueue(context: Context) {
            val work = OneTimeWorkRequestBuilder<TranscriptionWorker>().build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                work,
            )
        }
    }
}

