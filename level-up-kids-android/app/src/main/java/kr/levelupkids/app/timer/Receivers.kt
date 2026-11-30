package kr.levelupkids.app.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kr.levelupkids.app.LevelUpApp

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending: BroadcastReceiver.PendingResult? = goAsync()
    receiverScope.launch {
        try { block() } finally { pending?.finish() }
    }
}

/** 종료 5분 전 / 1분 전 / 종료 알람 */
class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as LevelUpApp
        val type = intent.action ?: return
        val id = intent.getLongExtra(TimerController.EXTRA_SESSION, -1)
        runAsync { app.container.timer.onAlarm(type, id) }
    }
}

/** 재부팅/앱 업데이트 후 진행 중이던 타이머의 알람과 알림을 복원 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED -> {
                val app = context.applicationContext as LevelUpApp
                runAsync { app.container.timer.restore() }
            }
        }
    }
}
