package com.pattoor.bitacora.settings

import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.pattoor.bitacora.R
import com.pattoor.bitacora.toNightMode
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.TranscriptionMode
import com.pattoor.bitacora.transcription.VoskModelManager
import com.pattoor.bitacora.updater.UpdateManager
import com.pattoor.bitacora.updater.UpdateDecision
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    private lateinit var themeSpinner: Spinner
    private lateinit var transcriptionSwitch: Switch
    private lateinit var overlaySizeSeekBar: SeekBar
    private lateinit var overlayOpacitySeekBar: SeekBar
    private lateinit var overlaySizeValue: TextView
    private lateinit var overlayOpacityValue: TextView
    private var applyingSettings = true
    private var overlaySizeSaveJob: Job? = null
    private var overlayOpacitySaveJob: Job? = null
    private val modeValues = listOf(
        CaptureMode.SCREENSHOT_AUDIO,
        CaptureMode.SCREENSHOT,
        CaptureMode.AUDIO,
        CaptureMode.VIDEO,
        CaptureMode.VOICE_NOTE,
    )
    private val gestureValues = listOf(CaptureGesture.HOLD, CaptureGesture.TOGGLE)
    private val themeValues = listOf(AppTheme.SYSTEM, AppTheme.LIGHT, AppTheme.DARK)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        settingsStore = SettingsStore(this)
        modeSpinner = findViewById(R.id.capture_mode_spinner)
        gestureSpinner = findViewById(R.id.gesture_spinner)
        themeSpinner = findViewById(R.id.theme_spinner)
        transcriptionSwitch = findViewById(R.id.transcription_switch)
        overlaySizeSeekBar = findViewById(R.id.overlay_size_seekbar)
        overlayOpacitySeekBar = findViewById(R.id.overlay_opacity_seekbar)
        overlaySizeValue = findViewById(R.id.overlay_size_value)
        overlayOpacityValue = findViewById(R.id.overlay_opacity_value)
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
        themeSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            themeValues.map(::themeLabel),
        )

        lifecycleScope.launch {
            val settings = settingsStore.settings.first()
            applyingSettings = true
            modeSpinner.setSelection(modeValues.indexOf(settings.captureMode).coerceAtLeast(0))
            gestureSpinner.setSelection(gestureValues.indexOf(settings.gesture).coerceAtLeast(0))
            themeSpinner.setSelection(themeValues.indexOf(settings.theme).coerceAtLeast(0))
            transcriptionSwitch.isChecked = settings.transcriptionMode != TranscriptionMode.DISABLED
            overlaySizeSeekBar.progress = settings.overlaySizeDp - MIN_OVERLAY_SIZE_DP
            overlayOpacitySeekBar.progress =
                settings.overlayOpacityPercent - MIN_OVERLAY_OPACITY_PERCENT
            updateOverlaySizeLabel(settings.overlaySizeDp)
            updateOverlayOpacityLabel(settings.overlayOpacityPercent)
            applyingSettings = false
        }
        modeSpinner.setOnItemSelectedListener(SimpleSelectionListener {
            if (!applyingSettings) {
                modeValues.getOrNull(modeSpinner.selectedItemPosition)?.let { selected ->
                    lifecycleScope.launch { settingsStore.setCaptureMode(selected) }
                }
            }
        })
        gestureSpinner.setOnItemSelectedListener(SimpleSelectionListener {
            if (!applyingSettings) {
                gestureValues.getOrNull(gestureSpinner.selectedItemPosition)?.let { selected ->
                    lifecycleScope.launch { settingsStore.setGesture(selected) }
                }
            }
        })
        themeSpinner.setOnItemSelectedListener(SimpleSelectionListener {
            if (!applyingSettings) {
                themeValues.getOrNull(themeSpinner.selectedItemPosition)?.let { selected ->
                    lifecycleScope.launch {
                        settingsStore.setTheme(selected)
                        AppCompatDelegate.setDefaultNightMode(selected.toNightMode())
                    }
                }
            }
        })
        overlaySizeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = (MIN_OVERLAY_SIZE_DP + progress)
                    .coerceIn(MIN_OVERLAY_SIZE_DP, MAX_OVERLAY_SIZE_DP)
                updateOverlaySizeLabel(value)
                if (fromUser && !applyingSettings) {
                    overlaySizeSaveJob?.cancel()
                    overlaySizeSaveJob = lifecycleScope.launch {
                        delay(150)
                        settingsStore.setOverlaySizeDp(value)
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        overlayOpacitySeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = (MIN_OVERLAY_OPACITY_PERCENT + progress)
                    .coerceIn(MIN_OVERLAY_OPACITY_PERCENT, MAX_OVERLAY_OPACITY_PERCENT)
                updateOverlayOpacityLabel(value)
                if (fromUser && !applyingSettings) {
                    overlayOpacitySaveJob?.cancel()
                    overlayOpacitySaveJob = lifecycleScope.launch {
                        delay(150)
                        settingsStore.setOverlayOpacityPercent(value)
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        transcriptionSwitch.setOnCheckedChangeListener { _, checked ->
            if (!applyingSettings) {
                lifecycleScope.launch {
                    settingsStore.setTranscriptionMode(
                        if (checked) TranscriptionMode.AUTOMATIC_OFFLINE_FALLBACK
                        else TranscriptionMode.DISABLED,
                    )
                }
            }
        }
        findViewById<Button>(R.id.button_reset_overlay_position).setOnClickListener {
            lifecycleScope.launch {
                settingsStore.resetOverlayPosition()
                toast(getString(R.string.overlay_position_reset))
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

    private fun updateOverlaySizeLabel(value: Int) {
        overlaySizeValue.text = getString(R.string.overlay_size_value, value)
    }

    private fun updateOverlayOpacityLabel(value: Int) {
        overlayOpacityValue.text = getString(R.string.overlay_opacity_value, value)
    }

    private fun themeLabel(theme: AppTheme): String = when (theme) {
        AppTheme.SYSTEM -> getString(R.string.theme_system)
        AppTheme.LIGHT -> getString(R.string.theme_light)
        AppTheme.DARK -> getString(R.string.theme_dark)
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

