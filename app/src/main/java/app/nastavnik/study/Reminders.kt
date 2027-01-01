package app.nastavnik.study

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.nastavnik.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Получатель оставлен для перезагрузки устройства и отмены напоминаний из прежних версий. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val pending = goAsync()
            val appCtx = context.applicationContext
            appCtx.app.appScope.launch(Dispatchers.IO) {
                try {
                    withTimeoutOrNull(8_000L) {
                        Alarms.rescheduleAllSuspend(appCtx, fromBoot = true)
                    }
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
