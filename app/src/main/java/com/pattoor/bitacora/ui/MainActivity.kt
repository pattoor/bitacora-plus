package com.pattoor.bitacora.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.pattoor.bitacora.R
import com.pattoor.bitacora.capture.CaptureService
import com.pattoor.bitacora.capture.OverlayService
import com.pattoor.bitacora.data.BitacoraDatabase
import com.pattoor.bitacora.data.RecordRepository
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import com.pattoor.bitacora.domain.Record
import com.pattoor.bitacora.export.CsvExporter
import com.pattoor.bitacora.export.ExportRecord
import com.pattoor.bitacora.export.JsonExporter
import com.pattoor.bitacora.settings.CaptureGesture
import com.pattoor.bitacora.settings.SettingsStore
import com.pattoor.bitacora.storage.PrivateAssetStore
import com.pattoor.bitacora.updater.ReleaseInfo
import com.pattoor.bitacora.updater.UpdateDecision
import com.pattoor.bitacora.updater.UpdateManager
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

class MainActivity : AppCompatActivity() {
    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            configureProjectionAndStartOverlay(result.resultCode, data)
        } else {
            showStatus("La proyección de pantalla fue cancelada.")
        }
    }

    private val createExport = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) writeExport(uri)
    }

    private lateinit var status: TextView
    private lateinit var overlayButton: Button
    private lateinit var historyContainer: LinearLayout
    private lateinit var emptyHistory: TextView
    private lateinit var repository: RecordRepository
    private lateinit var settingsStore: SettingsStore
    private var overlayActive = false
    private var pendingExportJson = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status_text)
        overlayButton = findViewById(R.id.button_overlay)
        historyContainer = findViewById(R.id.history_container)
        emptyHistory = findViewById(R.id.empty_history)
        settingsStore = SettingsStore(this)
        val database = BitacoraDatabase.create(this)
        repository = RecordRepository(database, PrivateAssetStore(filesDir))

        overlayButton.setOnClickListener {
            if (overlayActive) deactivateOverlay() else activateOverlay()
        }
        findViewById<Button>(R.id.button_note).setOnClickListener { showNoteDialog() }
        findViewById<Button>(R.id.button_settings).setOnClickListener {
            startActivity(Intent(this, com.pattoor.bitacora.settings.SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.button_export).setOnClickListener { showExportChoice() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.observeHistory().collect(::renderHistory)
            }
        }
        lifecycleScope.launch {
            repository.recoverAbandonedRecordings()
        }
        checkUpdatesOnStartup()
    }

    override fun onResume() {
        super.onResume()
        if (overlayActive && !Settings.canDrawOverlays(this)) {
            deactivateOverlay()
            showStatus(getString(R.string.permissions_required))
        }
    }

    private fun activateOverlay() {
        lifecycleScope.launch {
            val settings = settingsStore.settings.first()
            val mode = settings.captureMode
            if (mode.expectedAssets.any { it == com.pattoor.bitacora.domain.AssetType.AUDIO ||
                    it == com.pattoor.bitacora.domain.AssetType.VOICE_NOTE
                } &&
                !hasPermission(Manifest.permission.RECORD_AUDIO)
            ) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
                showStatus("Concede el permiso del micrófono y vuelve a activar el botón.")
                return@launch
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !hasPermission(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
                showStatus("Concede las notificaciones para mantener activo el servicio.")
                return@launch
            }
            if (!Settings.canDrawOverlays(this@MainActivity)) {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName"),
                    ),
                )
                showStatus("Activa el permiso de superposición y vuelve a pulsar.")
                return@launch
            }
            if (mode.expectedAssets.any { it == com.pattoor.bitacora.domain.AssetType.SCREENSHOT ||
                    it == com.pattoor.bitacora.domain.AssetType.VIDEO
                }
            ) {
                val manager = getSystemService(android.media.projection.MediaProjectionManager::class.java)
                projectionLauncher.launch(manager.createScreenCaptureIntent())
            } else {
                startOverlay(settings.captureMode, settings.gesture)
            }
        }
    }

    private fun configureProjectionAndStartOverlay(resultCode: Int, data: Intent) {
        lifecycleScope.launch {
            val settings = settingsStore.settings.first()
            ContextCompat.startForegroundService(
                this@MainActivity,
                CaptureService.configureIntent(
                    this@MainActivity,
                    resultCode,
                    data,
                    settings.captureMode,
                ),
            )
            startOverlay(settings.captureMode, settings.gesture)
        }
    }

    private fun startOverlay(mode: CaptureMode, gesture: CaptureGesture) {
        val intent = Intent(this, OverlayService::class.java).apply {
            putExtra(OverlayService.EXTRA_CAPTURE_MODE, mode.name)
            putExtra(OverlayService.EXTRA_HOLD_TO_RECORD, gesture == CaptureGesture.HOLD)
        }
        ContextCompat.startForegroundService(this, intent)
        overlayActive = true
        overlayButton.text = getString(R.string.capture_overlay_stop)
        showStatus(getString(R.string.overlay_active))
    }

    private fun deactivateOverlay() {
        stopService(Intent(this, OverlayService::class.java))
        stopService(Intent(this, CaptureService::class.java))
        overlayActive = false
        overlayButton.text = getString(R.string.capture_overlay)
        showStatus(getString(R.string.overlay_inactive))
    }

    private fun showNoteDialog() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
        }
        val title = EditText(this).apply { hint = "Título (opcional)" }
        val body = EditText(this).apply {
            hint = "Escribe tu nota"
            minLines = 5
            gravity = android.view.Gravity.TOP
        }
        content.addView(title)
        content.addView(body)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.write_note))
            .setView(content)
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                lifecycleScope.launch {
                    val text = body.text.toString()
                    if (text.isBlank() && title.text.isBlank()) return@launch
                    val now = System.currentTimeMillis()
                    val record = repository.createRecordingRecord(CaptureMode.NOTE, atMillis = now)
                    repository.updateDetails(
                        record.id,
                        title.text.toString().trim().ifBlank { null },
                        text.ifBlank { null },
                        favorite = false,
                        categoryId = null,
                        atMillis = now,
                    )
                    repository.finalizeCapture(
                        record.id,
                        CaptureState.COMPLETED,
                        errorCode = null,
                        transcriptPending = false,
                        atMillis = now,
                    )
                }
            }
            .show()
    }

    private fun showExportChoice() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.export))
            .setItems(arrayOf("CSV", "JSON")) { _, which ->
                pendingExportJson = which == 1
                createExport.launch(
                    if (pendingExportJson) "bitacora.json" else "bitacora.csv",
                )
            }
            .show()
    }

    private fun checkUpdatesOnStartup() {
        lifecycleScope.launch(Dispatchers.IO) {
            val manager = UpdateManager(this@MainActivity)
            val decision = manager.check()
            if (!manager.shouldShowAtStartup(decision)) return@launch
            withContext(Dispatchers.Main) {
                if (decision is UpdateDecision.Available) {
                    showUpdateDialog(manager, decision.release)
                }
            }
        }
    }

    private fun showUpdateDialog(manager: UpdateManager, release: ReleaseInfo) {
        AlertDialog.Builder(this)
            .setTitle("Actualización disponible")
            .setMessage("${release.versionName}\nLa descarga y verificación son opcionales.")
            .setPositiveButton("Descargar y verificar") { _, _ ->
                lifecycleScope.launch {
                    val result = manager.downloadAndVerify(release)
                    result.fold(
                        onSuccess = { apk -> startActivity(manager.installerIntent(apk)) },
                        onFailure = { error ->
                            Toast.makeText(
                                this@MainActivity,
                                "APK rechazado: ${error.message}",
                                Toast.LENGTH_LONG,
                            ).show()
                        },
                    )
                }
            }
            .setNeutralButton("Omitir") { _, _ ->
                lifecycleScope.launch { manager.skip(release.versionCode) }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun writeExport(uri: Uri) {
        lifecycleScope.launch {
            val records = repository.observeHistory().first().map { it.toExport() }
            withContext(Dispatchers.IO) {
                contentResolver.openOutputStream(uri).use { output ->
                    requireNotNull(output) { "No se pudo abrir el destino de exportación" }
                    output.writer(Charsets.UTF_8).use { writer ->
                        if (pendingExportJson) JsonExporter.write(records, writer)
                        else CsvExporter.write(records, writer)
                    }
                }
            }
            Toast.makeText(this@MainActivity, "Exportación completada", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderHistory(records: List<Record>) {
        historyContainer.removeAllViews()
        emptyHistory.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
        val dateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        records.forEach { record ->
            val text = TextView(this).apply {
                text = buildString {
                    append(record.title ?: record.mode.name)
                    append(" · ")
                    append(dateFormat.format(Date(record.createdAt)))
                    append("\n")
                    append(record.description.orEmpty().ifBlank { record.state.name })
                    if (!record.transcript.isNullOrBlank()) {
                        append("\n")
                        append(record.transcript)
                    }
                }
                setPadding(0, 16, 0, 16)
                textSize = 16f
                setTextIsSelectable(true)
            }
            historyContainer.addView(text)
        }
    }

    private fun Record.toExport(): ExportRecord = ExportRecord(
        id = id.toString(),
        createdAt = createdAt,
        updatedAt = updatedAt,
        title = title,
        description = description,
        mode = mode.name,
        state = state.name,
        transcript = transcript,
        transcriptProvider = transcriptProvider,
        favorite = favorite,
        categoryId = categoryId?.toString(),
    )

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun showStatus(message: String) {
        status.text = message
    }

    private companion object {
        const val REQUEST_AUDIO = 10
        const val REQUEST_NOTIFICATIONS = 11
    }
}

