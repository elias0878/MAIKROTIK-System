package com.agon.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.agon.app.data.SettingsStore
import com.agon.app.service.CaptivePortalService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Ensures MikroTik HotSpot V4 resumes automatically after device reboot, app update,
 * or watchdog restart when auto-start is enabled and the portal was left running.
 */
class PortalBootReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_WATCHDOG_RESTART = "com.agon.app.action.WATCHDOG_RESTART"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = SettingsStore(context.applicationContext)
                val config = store.getConfigSnapshot()
                val desired = store.isPortalDesiredRunning()
                val shouldStart = when (action) {
                    ACTION_WATCHDOG_RESTART -> desired
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_LOCKED_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED -> config.autoStartOnBoot && desired
                    else -> false
                }
                if (shouldStart) {
                    val serviceIntent = Intent(context, CaptivePortalService::class.java).apply {
                        this.action = CaptivePortalService.ACTION_START
                    }
                    ContextCompat.startForegroundService(context, serviceIntent)
                }
            } catch (_: Exception) {
                // Ignore if OS background launch restrictions temporarily block start
            } finally {
                pendingResult.finish()
            }
        }
    }
}
