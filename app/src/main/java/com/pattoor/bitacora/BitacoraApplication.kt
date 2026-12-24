package com.pattoor.bitacora

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.pattoor.bitacora.settings.AppTheme
import com.pattoor.bitacora.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class BitacoraApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            SettingsStore(this@BitacoraApplication).settings
                .collect { settings ->
                    AppCompatDelegate.setDefaultNightMode(settings.theme.toNightMode())
                }
        }
    }

    override fun onTerminate() {
        applicationScope.cancel()
        super.onTerminate()
    }
}

fun AppTheme.toNightMode(): Int = when (this) {
    AppTheme.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    AppTheme.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
    AppTheme.DARK -> AppCompatDelegate.MODE_NIGHT_YES
}
