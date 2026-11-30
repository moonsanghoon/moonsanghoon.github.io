package kr.levelupkids.app.timer

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kr.levelupkids.app.MainActivity
import kr.levelupkids.app.R
import kr.levelupkids.app.data.GameSession
import kr.levelupkids.app.data.LevelUpRepository
import kr.levelupkids.app.data.Outcome
import kr.levelupkids.app.data.SessionStatus
import kr.levelupkids.app.domain.AppClock
import kr.levelupkids.app.domain.TimerMath

/**
 * 게임 타이머의 안드로이드 측 동작(알람 예약, 알림 표시)을 담당한다.
 * 시간 계산의 기준은 항상 DB(시작 시각, 일시정지 구간)이며, 알람은 보조 수단이다.
 * 이 타이머는 시간 관리/기록 용도이며 Roblox 앱 자체를 제어하지 않는다.
 */
class TimerController(
    private val context: Context,
    private val repo: LevelUpRepository,
    private val clock: AppClock = AppClock.System,
) {
    private val alarm = context.getSystemService(AlarmManager::class.java)

    fun ensureChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "게임 시간 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "게임 시간 종료 5분 전, 1분 전, 종료 알림"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, "게임 타이머 진행 상태", NotificationManager.IMPORTANCE_LOW).apply {
                description = "남은 게임 시간을 알림창에 표시"
                setShowBadge(false)
            }
        )
    }

    suspend fun start(minutes: Int): Outcome<GameSession> = repo.startSession(minutes).also { if (it is Outcome.Ok) sync(it.value) }
    suspend fun pause(): Outcome<GameSession> = repo.pauseSession().also { if (it is Outcome.Ok) sync(it.value) }
    suspend fun resume(): Outcome<GameSession> = repo.resumeSession().also { if (it is Outcome.Ok) sync(it.value) }
    suspend fun finish(): Outcome<GameSession> = repo.finishSession().also { if (it is Outcome.Ok) sync(it.value) }

    /** 앱 시작/재부팅/복원 후: 만료된 세션 마감 + 진행 중 세션의 알람과 알림 복원 */
    suspend fun restore() {
        val finished = repo.finalizeExpiredSessions()
        finished.forEach { sync(it) }
        val active = repo.dao.getActiveSession()
        if (active != null) sync(active) else if (finished.isEmpty()) { cancelAlarms(); cancelOngoing() }
    }

    /** 세션 상태에 맞게 알람/알림을 맞춘다 */
    fun sync(s: GameSession) {
        cancelAlarms()
        when (s.status) {
            SessionStatus.RUNNING -> {
                val end = TimerMath.expectedEndAt(s)
                val now = clock.now()
                schedule(TYPE_WARN5, s.id, end - 5 * TimerMath.MINUTE, now)
                schedule(TYPE_WARN1, s.id, end - TimerMath.MINUTE, now)
                schedule(TYPE_END, s.id, end, now)
                showOngoing(s, end)
            }
            SessionStatus.PAUSED -> showPaused(s)
            SessionStatus.FINISHED -> cancelOngoing()
        }
    }

    private fun schedule(type: String, sessionId: Long, at: Long, now: Long) {
        if (at <= now) return
        val pi = alarmIntent(type, sessionId)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm.canScheduleExactAlarms()
        if (exact) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun cancelAlarms() {
        listOf(TYPE_WARN5, TYPE_WARN1, TYPE_END).forEach { alarm.cancel(alarmIntent(it, 0)) }
    }

    private fun alarmIntent(type: String, sessionId: Long): PendingIntent {
        val i = Intent(context, TimerAlarmReceiver::class.java).setAction(type).putExtra(EXTRA_SESSION, sessionId)
        return PendingIntent.getBroadcast(context, type.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun notify(id: Int, b: NotificationCompat.Builder) {
        if (!canNotify()) return
        try { NotificationManagerCompat.from(context).notify(id, b.build()) } catch (_: SecurityException) { }
    }

    private fun showOngoing(s: GameSession, endAt: Long) = notify(
        ID_ONGOING,
        NotificationCompat.Builder(context, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("🎮 게임 시간 진행 중")
            .setContentText("승인 ${s.requestedMinutes}분 · 남은 시간이 표시돼요")
            .setWhen(endAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openApp()),
    )

    private fun showPaused(s: GameSession) = notify(
        ID_ONGOING,
        NotificationCompat.Builder(context, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("⏸ 게임 시간 일시정지")
            .setContentText("남은 시간 ${TimerMath.format(TimerMath.remainingMs(s, clock.now()))} · 일시정지 시간은 차감되지 않아요")
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openApp()),
    )

    fun cancelOngoing() = NotificationManagerCompat.from(context).cancel(ID_ONGOING)

    fun showAlert(title: String, text: String) = notify(
        ID_ALERT,
        NotificationCompat.Builder(context, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(openApp()),
    )

    /** 알람 수신 처리 */
    suspend fun onAlarm(type: String, sessionId: Long) {
        val s = repo.dao.getSession(sessionId)
        when (type) {
            TYPE_END -> {
                val done = repo.finalizeExpiredSessions()
                restore()
                if (done.isNotEmpty() || s?.status == SessionStatus.FINISHED) {
                    showAlert("⏰ 게임 시간이 끝났어요", "약속한 시간이 끝났어요. 스스로 마무리해 볼까요?")
                }
            }
            else -> {
                if (s == null || s.status != SessionStatus.RUNNING) return
                val remain = TimerMath.remainingMs(s, clock.now())
                val mins = if (type == TYPE_WARN5) 5 else 1
                // 지연/오래된 알람 무시 (남은 시간이 예상과 크게 다르면 표시하지 않음)
                if (remain in 1..(mins * TimerMath.MINUTE + 30_000)) {
                    showAlert("⏳ 게임 시간 ${mins}분 남았어요", "마무리할 준비를 해요. 저장하고 끝낼 시간이에요.")
                }
            }
        }
    }

    companion object {
        const val CH_ALERT = "game_alert"
        const val CH_ONGOING = "game_ongoing"
        const val ID_ONGOING = 1001
        const val ID_ALERT = 1002
        const val TYPE_WARN5 = "kr.levelupkids.app.WARN5"
        const val TYPE_WARN1 = "kr.levelupkids.app.WARN1"
        const val TYPE_END = "kr.levelupkids.app.END"
        const val EXTRA_SESSION = "session_id"
    }
}
