package com.pattoor.bitacora.settings

import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.Switch
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.pattoor.bitacora.R
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.TranscriptionMode
import com.pattoor.bitacora.transcription.VoskModelManager
import com.pattoor.bitacora.updater.UpdateManager
import com.pattoor.bitacora.updater.UpdateDecision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : AppCompatActivity() {
    private val openModel = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) installModelFromUri(uri)
    }

    private lateinit var settingsStore: SettingsStore
    private lateinit var modeSpinner: Spinner
    private lateinit var gestureSpinner: Spinner
    private lateinit var transcriptionSwitch: Switch
    private val modeValues = listOf(
        CaptureMode.SCREENSHOT_AUDIO,
        CaptureMode.SCREENSHOT,
        CaptureMode.AUDIO,
        CaptureMode.VIDEO,
        CaptureMode.VOICE_NOTE,
    )
    private val gestureValues = listOf(CaptureGesture.HOLD, CaptureGesture.TOGGLE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        settingsStore = SettingsStore(this)
        modeSpinner = findViewById(R.id.capture_mode_spinner)
        gestureSpinner = findViewById(R.id.gesture_spinner)
        transcriptionSwitch = findViewById(R.id.transcription_switch)
        modeSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            modeValues.map { it.name },
        )
        gestureSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            gestureValues.map { it.name },
        )

        lifecycleScope.launch {
            val settings = settingsStore.settings.first()
            modeSpinner.setSelection(modeValues.indexOf(settings.captureMode).coerceAtLeast(0))
            gestureSpinner.setSelection(gestureValues.indexOf(settings.gesture).coerceAtLeast(0))
            transcriptionSwitch.isChecked = settings.transcriptionMode != TranscriptionMode.DISABLED
        }
        modeSpinner.setOnItemSelectedListener(SimpleSelectionListener {
            modeValues.getOrNull(modeSpinner.selectedItemPosition)?.let { selected ->
                lifecycleScope.launch { settingsStore.setCaptureMode(selected) }
            }
        })
        gestureSpinner.setOnItemSelectedListener(SimpleSelectionListener {
            gestureValues.getOrNull(gestureSpinner.selectedItemPosition)?.let { selected ->
                lifecycleScope.launch { settingsStore.setGesture(selected) }
            }
        })
        transcriptionSwitch.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch {
                settingsStore.setTranscriptionMode(
                    if (checked) TranscriptionMode.AUTOMATIC_OFFLINE_FALLBACK
                    else TranscriptionMode.DISABLED,
                )
            }
        }
        findViewById<Button>(R.id.button_transcription_test).setOnClickListener {
            startActivity(IntentFactory.transcriptionTest(this))
        }
        findViewById<Button>(R.id.button_download_model).setOnClickListener { downloadModel() }
        findViewById<Button>(R.id.button_import_model).setOnClickListener {
            openModel.launch(arrayOf("application/zip", "application/octet-stream"))
        }
        findViewById<Button>(R.id.button_remove_model).setOnClickListener {
            val removed = VoskModelManager(this).remove()
            toast(if (removed) "Modelo Vosk eliminado" else "No había modelo instalado")
        }
        findViewById<Button>(R.id.button_check_updates).setOnClickListener { checkUpdates() }
    }

    private fun downloadModel() {
        toast("Descargando modelo Vosk…")
        lifecycleScope.launch {
            val result = VoskModelManager(this@SettingsActivity).installFromUrl { progress ->
                runOnUiThread {
                    val total = progress.totalBytes?.takeIf { it > 0 } ?: return@runOnUiThread
                    val percent = (progress.downloadedBytes * 100 / total).toInt()
                    title = "Vosk $percent%"
                }
            }
            title = getString(R.string.settings)
            toast(result.fold({ "Modelo Vosk instalado" }, { "Falló el modelo: ${it.message}" }))
        }
    }

    private fun installModelFromUri(uri: Uri) {
        toast("Validando paquete Vosk…")
        lifecycleScope.launch {
            val result = VoskModelManager(this@SettingsActivity).installFromUri(uri)
            toast(result.fold({ "Modelo Vosk instalado" }, { "Falló el modelo: ${it.message}" }))
        }
    }

    private fun checkUpdates() {
        toast("Buscando release opcional…")
        lifecycleScope.launch(Dispatchers.IO) {
            val packageInfo = packageInfo()
            val currentCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            val manager = UpdateManager(this@SettingsActivity)
            val decision = manager.check(currentCode)
            withContext(Dispatchers.Main) {
                when (decision) {
                    UpdateDecision.UpToDate -> toast("Ya tienes la versión más reciente")
                    is UpdateDecision.Available -> showUpdateDialog(manager, decision.release)
                    is UpdateDecision.Invalid -> toast("No se pudo validar: ${decision.reason}")
                }
            }
        }
    }

    private fun showUpdateDialog(
        manager: UpdateManager,
        release: com.pattoor.bitacora.updater.ReleaseInfo,
    ) {
        AlertDialog.Builder(this)
            .setTitle("Actualización disponible")
            .setMessage("${release.versionName}\n${release.apk.name}")
            .setPositiveButton("Descargar y verificar") { _, _ ->
                lifecycleScope.launch {
                    val result = manager.downloadAndVerify(release) { progress ->
                        runOnUiThread {
                            val total = progress.totalBytes?.takeIf { it > 0 } ?: return@runOnUiThread
                            title = "APK ${(progress.downloadedBytes * 100 / total).toInt()}%"
                        }
                    }
                    title = getString(R.string.settings)
                    result.fold(
                        onSuccess = { apk -> startActivity(manager.installerIntent(apk)) },
                        onFailure = { error ->
                            toast("APK rechazado: ${error.message}")
                        },
                    )
                }
            }
            .setNeutralButton("Omitir esta versión") { _, _ ->
                lifecycleScope.launch { manager.skip(release.versionCode) }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun packageInfo(): PackageInfo =
        packageManager.getPackageInfo(packageName, 0)

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private class SimpleSelectionListener(
        private val onSelected: () -> Unit,
    ) : android.widget.AdapterView.OnItemSelectedListener {
        override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        override fun onItemSelected(
            parent: android.widget.AdapterView<*>?,
            view: View?,
            position: Int,
            id: Long,
        ) = onSelected()
    }
}

private object IntentFactory {
    fun transcriptionTest(context: android.content.Context) =
        android.content.Intent(context, com.pattoor.bitacora.transcription.TranscriptionTestActivity::class.java)
}

