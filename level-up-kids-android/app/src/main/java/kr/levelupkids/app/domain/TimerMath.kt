package kr.levelupkids.app.domain

import kr.levelupkids.app.data.GameSession
import kr.levelupkids.app.data.SessionStatus

/**
 * 게임 타이머 계산. 타이머는 메모리의 카운트다운이 아니라
 * DB 에 저장된 시작 시각 / 일시정지 구간으로부터 매번 다시 계산한다.
 * 따라서 앱 종료, 백그라운드, 재부팅 후에도 경과 시간이 정확하게 복원된다.
 */
object TimerMath {
    const val MINUTE = 60_000L

    /** 실제 플레이한 시간(일시정지 제외) */
    fun activeMs(s: GameSession, now: Long): Long {
        val end = s.endedAt ?: now
        val openPause = if (s.endedAt == null && s.pausedAt != null) (end - s.pausedAt).coerceAtLeast(0) else 0
        return (end - s.startedAt - s.totalPausedMs - openPause).coerceAtLeast(0)
    }

    fun totalMs(s: GameSession) = s.requestedMinutes * MINUTE

    fun remainingMs(s: GameSession, now: Long): Long = (totalMs(s) - activeMs(s, now)).coerceAtLeast(0)

    fun isExpired(s: GameSession, now: Long) =
        s.status == SessionStatus.RUNNING && remainingMs(s, now) <= 0

    /** 진행 중일 때 시간이 다 되는 시각 */
    fun expectedEndAt(s: GameSession): Long = s.startedAt + s.totalPausedMs + totalMs(s)

    /** 사용 분 계산: 30초 이상은 1분으로 반올림, 승인한 시간을 넘지 않음 */
    fun usedMinutes(activeMs: Long, requestedMinutes: Int): Int =
        ((activeMs + 30_000L) / MINUTE).toInt().coerceIn(0, requestedMinutes)

    fun format(ms: Long): String {
        val totalSec = (ms + 999) / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
}
