package app.nastavnik.study

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Получатель оставлен для перезагрузки устройства и отмены напоминаний из прежних версий. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    Alarms.rescheduleAllSuspend(context, fromBoot = true)
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
