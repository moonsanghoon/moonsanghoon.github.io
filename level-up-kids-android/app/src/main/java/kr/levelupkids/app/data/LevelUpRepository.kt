package kr.levelupkids.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kr.levelupkids.app.domain.AppClock
import kr.levelupkids.app.domain.DefaultMissions
import kr.levelupkids.app.domain.GrowthStages
import kr.levelupkids.app.domain.TimerMath
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * 앱의 모든 비즈니스 규칙을 담당한다.
 * - 모든 쓰기는 Room 트랜잭션 안에서 수행되어 중간에 앱이 종료되어도 데이터가 깨지지 않는다.
 * - 주간 리셋은 오직 [startNewWeek] 로만 일어난다(날짜 변경에 의한 자동 리셋 없음).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LevelUpRepository(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val clock: AppClock = AppClock.System,
) {
    val dao = db.dao()

    // =====================================================================
    // 초기화
    // =====================================================================

    suspend fun isInitialized(): Boolean = dao.getProfile() != null && dao.getActiveWeek() != null

    /** 최초 실행: 아이 프로필, 기본 미션 18개, 12주 프로젝트, 1주차를 생성한다. */
    suspend fun initialize(childName: String) = db.withTransaction {
        val now = clock.now()
        if (dao.getProfile() == null) dao.upsertProfile(ChildProfile(name = childName.trim().ifBlank { "우리 아이" }, createdAt = now))
        if (dao.getAllMissions().isEmpty()) dao.insertMissions(DefaultMissions.build(now))
        val projectId = dao.getActiveProject()?.id ?: dao.insertProject(GrowthProject(title = "12주 자립 성장 프로젝트", startedAt = now))
        if (dao.getActiveWeek() == null) {
            val nextNumber = (dao.getWeeks().maxOfOrNull { it.number } ?: 0) + 1
            dao.insertWeek(
                Week(
                    number = nextNumber, projectId = projectId, startedAt = now,
                    startEpochDay = clock.todayEpoch(), capMinutes = settings.current().weeklyCapMinutes,
                )
            )
        }
        audit("시작", "앱 초기 설정 완료 (아이 이름: ${childName.trim()})")
    }

    private suspend fun audit(category: String, message: String) {
        dao.insertAudit(AuditLog(createdAt = clock.now(), category = category, message = message))
    }

    // =====================================================================
    // 대시보드
    // =====================================================================

    val profile: Flow<ChildProfile?> = dao.observeProfile()
    val activeWeek: Flow<Week?> = dao.observeActiveWeek()
    val activeSession: Flow<GameSession?> = dao.observeActiveSession()
    val pending: Flow<List<MissionCompletion>> = dao.observePending()
    val auditLog: Flow<List<AuditLog>> = dao.observeAudit()
    val ledger: Flow<List<LedgerEntry>> = dao.observeLedger()
    val allMissions: Flow<List<Mission>> = dao.observeAllMissions()

    fun dashboard(): Flow<Dashboard> = dao.observeActiveWeek().filterNotNull().flatMapLatest { week ->
        combine(
            dao.observeProfile(),
            dao.observeMissions(),
            dao.observeCompletions(week.id),
            dao.observeSessions(week.id),
            dao.observeTotalApproved(),
        ) { profile, missions, comps, sessions, total ->
            buildDashboard(week, profile, missions, comps, sessions, total)
        }
    }

    internal fun buildDashboard(
        week: Week,
        profile: ChildProfile?,
        missions: List<Mission>,
        comps: List<MissionCompletion>,
        sessions: List<GameSession>,
        totalApproved: Int,
    ): Dashboard {
        val today = clock.todayEpoch()
        val active = sessions.firstOrNull { it.status == SessionStatus.RUNNING || it.status == SessionStatus.PAUSED }
        val balance = WeekBalance.compute(
            week,
            approvedRewards = comps.filter { it.status == CompletionStatus.APPROVED }.sumOf { it.rewardMinutes },
            usedMinutes = sessions.filter { it.status == SessionStatus.FINISHED }.sumOf { it.usedMinutes ?: 0 },
            reserved = active?.requestedMinutes ?: 0,
        )
        val items = missions.map { m ->
            val inPeriod = comps.filter { it.missionId == m.id && (m.period == RepeatPeriod.WEEKLY || it.dayEpoch == today) }
            MissionToday(
                mission = m,
                usedInPeriod = inPeriod.count { it.status == CompletionStatus.PENDING || it.status == CompletionStatus.APPROVED },
                approvedInPeriod = inPeriod.count { it.status == CompletionStatus.APPROVED },
                pendingInPeriod = inPeriod.count { it.status == CompletionStatus.PENDING },
                lastRejected = inPeriod.filter { it.status == CompletionStatus.REJECTED }.maxByOrNull { it.requestedAt },
            )
        }
        return Dashboard(profile, week, balance, items, comps, sessions, active, totalApproved)
    }

    suspend fun balance(weekId: Long? = null): WeekBalance {
        val week = (weekId?.let { dao.getWeek(it) } ?: dao.getActiveWeek()) ?: error("활성 주차 없음")
        val active = dao.getActiveSession()?.takeIf { it.weekId == week.id }
        return WeekBalance.compute(week, dao.sumApprovedReward(week.id), dao.sumUsedMinutes(week.id), active?.requestedMinutes ?: 0)
    }

    // =====================================================================
    // 미션 완료 요청 / 승인
    // =====================================================================

    private val countedStatuses = listOf(CompletionStatus.PENDING, CompletionStatus.APPROVED)

    private suspend fun countInPeriod(week: Week, m: Mission, day: Long, statuses: List<CompletionStatus>) =
        if (m.period == RepeatPeriod.DAILY) dao.countForDay(week.id, m.id, day, statuses)
        else dao.countForWeek(week.id, m.id, statuses)

    /** 아이: 미션 완료 요청. 반복 횟수를 넘으면 거절. 승인 불필요 미션은 즉시 승인 처리. */
    suspend fun requestCompletion(missionId: Long): Outcome<MissionCompletion> = db.withTransaction {
        val week = dao.getActiveWeek() ?: return@withTransaction Outcome.Err(Reason.NOT_ACTIVE_WEEK, "진행 중인 주차가 없습니다.")
        val m = dao.getMission(missionId)
        if (m == null || m.archived) return@withTransaction Outcome.Err(Reason.NOT_FOUND, "미션을 찾을 수 없습니다.")
        if (!m.enabled) return@withTransaction Outcome.Err(Reason.INVALID, "비활성화된 미션입니다.")
        val day = clock.todayEpoch()
        val used = countInPeriod(week, m, day, countedStatuses)
        if (used >= m.maxCount) {
            val p = if (m.period == RepeatPeriod.DAILY) "오늘" else "이번 주"
            return@withTransaction Outcome.Err(Reason.LIMIT_REACHED, "$p 가능한 횟수(${m.maxCount}회)를 모두 채웠어요.")
        }
        val c = MissionCompletion(
            missionId = m.id, weekId = week.id, dayEpoch = day, missionTitle = m.title,
            rewardMinutes = m.rewardMinutes, status = CompletionStatus.PENDING, requestedAt = clock.now(),
        )
        val id = dao.insertCompletion(c)
        if (!m.requiresApproval) {
            return@withTransaction when (val r = approveInternal(id, auto = true)) {
                is Outcome.Ok -> Outcome.Ok(r.value, "완료! ${r.message}")
                is Outcome.Err -> r
            }
        }
        Outcome.Ok(c.copy(id = id), "부모님께 완료 요청을 보냈어요!")
    }

    /** 부모: 승인. 승인 대기 상태만 승인할 수 있으므로 중복 승인이 불가능하다. */
    suspend fun approve(completionId: Long): Outcome<MissionCompletion> = db.withTransaction { approveInternal(completionId, auto = false) }

    private suspend fun approveInternal(completionId: Long, auto: Boolean): Outcome<MissionCompletion> {
        val c = dao.getCompletion(completionId) ?: return Outcome.Err(Reason.NOT_FOUND, "요청을 찾을 수 없습니다.")
        if (c.status != CompletionStatus.PENDING) return Outcome.Err(Reason.ALREADY_DECIDED, "이미 처리된 요청입니다 (${c.status.label}).")
        val week = dao.getWeek(c.weekId)
        if (week == null || week.status != WeekStatus.ACTIVE) return Outcome.Err(Reason.NOT_ACTIVE_WEEK, "지난 주차의 요청은 승인할 수 없습니다.")
        val m = dao.getMission(c.missionId)
        val reward = m?.rewardMinutes ?: c.rewardMinutes
        // 승인된 횟수 기준으로 한 번 더 확인 (반복 횟수 초과 방지)
        if (m != null) {
            val approved = countInPeriod(week, m, c.dayEpoch, listOf(CompletionStatus.APPROVED))
            if (approved >= m.maxCount) return Outcome.Err(Reason.LIMIT_REACHED, "이미 허용 횟수만큼 승인되었습니다.")
        }
        val before = dao.sumApprovedReward(week.id)
        val credited = (week.capMinutes - before).coerceAtLeast(0).coerceAtMost(reward)
        val now = clock.now()
        val updated = c.copy(
            status = CompletionStatus.APPROVED, decidedAt = now, rewardMinutes = reward,
            creditedMinutes = credited, missionTitle = m?.title ?: c.missionTitle,
        )
        dao.updateCompletion(updated)
        val capped = credited < reward
        dao.insertLedger(
            LedgerEntry(
                weekId = week.id, createdAt = now,
                type = if (credited == 0) LedgerType.EARN_CAPPED else LedgerType.EARN,
                minutes = credited, completionId = c.id,
                note = buildString {
                    append(updated.missionTitle)
                    if (auto) append(" (자동 승인)")
                    if (capped) append(" - 주간 한도 ${week.capMinutes}분 도달, ${reward - credited}분은 성취 기록만 남김")
                },
            )
        )
        val msg = when {
            credited == 0 -> "주간 최대 ${week.capMinutes}분에 도달해서 시간은 적립되지 않았지만, 성취 기록은 남았어요!"
            capped -> "${credited}분 적립 (주간 한도 도달)"
            else -> "${credited}분 적립!"
        }
        return Outcome.Ok(updated, msg)
    }

    suspend fun reject(completionId: Long, reason: String): Outcome<Unit> = db.withTransaction {
        val c = dao.getCompletion(completionId) ?: return@withTransaction Outcome.Err(Reason.NOT_FOUND, "요청을 찾을 수 없습니다.")
        if (c.status != CompletionStatus.PENDING) return@withTransaction Outcome.Err(Reason.ALREADY_DECIDED, "이미 처리된 요청입니다.")
        dao.updateCompletion(c.copy(status = CompletionStatus.REJECTED, decidedAt = clock.now(), rejectReason = reason.trim()))
        audit("미션", "반려: ${c.missionTitle} (사유: ${reason.ifBlank { "없음" }})")
        Outcome.Ok(Unit, "반려했습니다.")
    }

    /** 부모: 승인 취소 (PIN 재확인과 사유는 UI 에서 강제). 거래 내역에 음수 기록을 남긴다. */
    suspend fun cancelApproval(completionId: Long, reason: String): Outcome<Unit> = db.withTransaction {
        if (reason.isBlank()) return@withTransaction Outcome.Err(Reason.INVALID, "취소 사유를 입력해 주세요.")
        val c = dao.getCompletion(completionId) ?: return@withTransaction Outcome.Err(Reason.NOT_FOUND, "기록을 찾을 수 없습니다.")
        if (c.status != CompletionStatus.APPROVED) return@withTransaction Outcome.Err(Reason.ALREADY_DECIDED, "승인 완료 상태가 아닙니다.")
        val week = dao.getWeek(c.weekId)
        if (week?.status != WeekStatus.ACTIVE) return@withTransaction Outcome.Err(Reason.NOT_ACTIVE_WEEK, "마감된 주차의 기록은 취소할 수 없습니다.")
        val now = clock.now()
        val before = WeekBalance.compute(week, dao.sumApprovedReward(week.id), 0, 0).earned
        dao.updateCompletion(c.copy(status = CompletionStatus.CANCELLED, cancelReason = reason.trim(), cancelledAt = now))
        val after = WeekBalance.compute(week, dao.sumApprovedReward(week.id), 0, 0).earned
        dao.insertLedger(
            LedgerEntry(weekId = week.id, createdAt = now, type = LedgerType.CANCEL, minutes = after - before,
                completionId = c.id, note = "${c.missionTitle} 승인 취소 - 사유: ${reason.trim()}")
        )
        audit("적립 취소", "${c.missionTitle} 승인 취소 (${before - after}분 차감, 사유: ${reason.trim()})")
        Outcome.Ok(Unit, "승인을 취소했습니다.")
    }

    // =====================================================================
    // 게임 시간 사용 / 타이머
    // =====================================================================

    /** 부모 승인 후 타이머 시작. 잔액 부족 시 시작 불가. */
    suspend fun startSession(minutes: Int): Outcome<GameSession> = db.withTransaction {
        if (minutes !in 1..600) return@withTransaction Outcome.Err(Reason.INVALID, "사용 시간은 1~600분 사이여야 합니다.")
        finalizeExpiredInternal()
        if (dao.getActiveSession() != null) return@withTransaction Outcome.Err(Reason.SESSION_ACTIVE, "이미 진행 중인 게임 시간이 있어요.")
        val week = dao.getActiveWeek() ?: return@withTransaction Outcome.Err(Reason.NOT_ACTIVE_WEEK, "진행 중인 주차가 없습니다.")
        val bal = balance(week.id)
        if (bal.available < minutes) {
            return@withTransaction Outcome.Err(Reason.INSUFFICIENT_BALANCE, "사용 가능 시간이 부족해요. (남은 시간 ${bal.available}분, 요청 ${minutes}분)")
        }
        val now = clock.now()
        val s = GameSession(weekId = week.id, requestedMinutes = minutes, status = SessionStatus.RUNNING, approvedAt = now, startedAt = now)
        val id = dao.insertSession(s)
        audit("게임 시간", "${minutes}분 사용 승인, 타이머 시작")
        Outcome.Ok(s.copy(id = id), "${minutes}분 타이머를 시작했어요.")
    }

    suspend fun pauseSession(): Outcome<GameSession> = db.withTransaction {
        finalizeExpiredInternal()
        val s = dao.getActiveSession() ?: return@withTransaction Outcome.Err(Reason.NO_ACTIVE_SESSION, "진행 중인 타이머가 없습니다.")
        if (s.status != SessionStatus.RUNNING) return@withTransaction Outcome.Err(Reason.INVALID, "이미 일시정지 상태입니다.")
        val u = s.copy(status = SessionStatus.PAUSED, pausedAt = clock.now())
        dao.updateSession(u)
        Outcome.Ok(u, "일시정지했어요. 일시정지한 시간은 차감되지 않아요.")
    }

    suspend fun resumeSession(): Outcome<GameSession> = db.withTransaction {
        val s = dao.getActiveSession() ?: return@withTransaction Outcome.Err(Reason.NO_ACTIVE_SESSION, "진행 중인 타이머가 없습니다.")
        if (s.status != SessionStatus.PAUSED || s.pausedAt == null) return@withTransaction Outcome.Err(Reason.INVALID, "일시정지 상태가 아닙니다.")
        val now = clock.now()
        val u = s.copy(
            status = SessionStatus.RUNNING, pausedAt = null,
            totalPausedMs = s.totalPausedMs + (now - s.pausedAt).coerceAtLeast(0), pauseCount = s.pauseCount + 1,
        )
        dao.updateSession(u)
        Outcome.Ok(u, "다시 시작했어요.")
    }

    /** 종료: 실제 사용한 시간만 차감하고 사용 내역에 기록 */
    suspend fun finishSession(reason: String = "직접 종료"): Outcome<GameSession> = db.withTransaction {
        finalizeExpiredInternal().firstOrNull()?.let { return@withTransaction Outcome.Ok(it, "시간이 모두 끝났어요.") }
        val s = dao.getActiveSession() ?: return@withTransaction Outcome.Err(Reason.NO_ACTIVE_SESSION, "진행 중인 타이머가 없습니다.")
        Outcome.Ok(finalize(s, clock.now(), reason), "게임 시간을 종료했어요.")
    }

    /** 앱 시작, 알람 수신, 재부팅 시 호출: 시간이 이미 다 된 세션을 정확한 종료 시각으로 마감 */
    suspend fun finalizeExpiredSessions(): List<GameSession> = db.withTransaction { finalizeExpiredInternal() }

    private suspend fun finalizeExpiredInternal(): List<GameSession> {
        val s = dao.getActiveSession() ?: return emptyList()
        val now = clock.now()
        if (!TimerMath.isExpired(s, now)) return emptyList()
        return listOf(finalize(s, TimerMath.expectedEndAt(s), "시간 종료"))
    }

    private suspend fun finalize(s: GameSession, endAt: Long, reason: String): GameSession {
        // 일시정지 중 종료하면 열린 일시정지 구간을 닫는다
        val closed = if (s.pausedAt != null) s.copy(totalPausedMs = s.totalPausedMs + (endAt - s.pausedAt).coerceAtLeast(0), pausedAt = null) else s
        // 승인 시간을 넘겨 종료된 경우(예: 알림을 늦게 확인) 정확히 시간이 끝난 시각으로 마감
        val overrun = TimerMath.activeMs(closed.copy(endedAt = endAt), endAt) > TimerMath.totalMs(closed)
        val end = if (overrun) TimerMath.expectedEndAt(closed) else endAt
        val active = TimerMath.activeMs(closed.copy(endedAt = end), end)
        val used = TimerMath.usedMinutes(active, s.requestedMinutes)
        val u = closed.copy(status = SessionStatus.FINISHED, endedAt = end, usedSeconds = active / 1000, usedMinutes = used, endReason = reason)
        dao.updateSession(u)
        dao.insertLedger(
            LedgerEntry(weekId = s.weekId, createdAt = clock.now(), type = LedgerType.USE, minutes = -used, sessionId = s.id,
                note = "게임 ${used}분 사용 (승인 ${s.requestedMinutes}분, $reason)")
        )
        audit("게임 시간", "사용 종료: ${used}분 차감 (승인 ${s.requestedMinutes}분, $reason)")
        return u
    }

    // =====================================================================
    // 주간 정산 / 수동 리셋
    // =====================================================================

    suspend fun settlement(): SettlementReport {
        val week = dao.getActiveWeek() ?: error("활성 주차 없음")
        val comps = dao.getCompletions(week.id)
        val missions = dao.getAllMissions().filter { !it.archived && it.enabled }
        val bal = balance(week.id)
        val approved = comps.filter { it.status == CompletionStatus.APPROVED }
        val days = (clock.todayEpoch() - week.startEpochDay + 1).toInt().coerceAtLeast(1)
        val top = approved.groupBy { it.missionTitle }.map { it.key to it.value.size }.sortedByDescending { it.second }.take(3)
        val rates = missions.map { m ->
            val possible = if (m.period == RepeatPeriod.DAILY) m.maxCount * days.coerceAtMost(7) else m.maxCount
            MissionRate(m.title, approved.count { it.missionId == m.id }, possible)
        }
        val low = rates.filter { it.rate < 0.5f }.sortedBy { it.rate }.take(3)
        val prev = dao.getWeeks().filter { it.status == WeekStatus.CLOSED && it.number < week.number }.maxByOrNull { it.number }
        return SettlementReport(
            week = week, balance = bal, completed = approved.size,
            pending = comps.count { it.status == CompletionStatus.PENDING },
            cappedCount = approved.count { it.creditedMinutes < it.rewardMinutes },
            topMissions = top, lowMissions = low, previous = prev, days = days,
        )
    }

    suspend fun saveWeekComment(comment: String) = db.withTransaction {
        val w = dao.getActiveWeek() ?: return@withTransaction
        dao.updateWeek(w.copy(parentComment = comment.trim()))
    }

    /**
     * 부모가 직접 실행하는 주간 리셋. 지난주를 '보관(CLOSED)'하고 새 주차를 만든다.
     * 어떤 기록도 삭제하지 않는다. 용돈, 미션 설정, PIN, 프로필은 그대로 유지된다.
     */
    suspend fun startNewWeek(): Outcome<Week> = db.withTransaction {
        finalizeExpiredInternal()
        if (dao.getActiveSession() != null) return@withTransaction Outcome.Err(Reason.SESSION_ACTIVE, "진행 중인 게임 타이머를 먼저 종료해 주세요.")
        val week = dao.getActiveWeek() ?: return@withTransaction Outcome.Err(Reason.NOT_ACTIVE_WEEK, "진행 중인 주차가 없습니다.")
        val now = clock.now()
        val s = settings.current()
        val bal = balance(week.id)
        val comps = dao.getCompletions(week.id)
        // 처리되지 않은 요청은 삭제하지 않고 '만료'로 보관
        comps.filter { it.status == CompletionStatus.PENDING }.forEach {
            dao.updateCompletion(it.copy(status = CompletionStatus.EXPIRED, decidedAt = now))
        }
        val completed = comps.count { it.status == CompletionStatus.APPROVED }
        dao.updateWeek(
            week.copy(
                status = WeekStatus.CLOSED, endedAt = now, closedEarned = bal.earned, closedUsed = bal.used,
                closedCompleted = completed, closedUnused = bal.available,
            )
        )
        val carry = if (s.carryOverEnabled) bal.available.coerceAtMost(s.weeklyCapMinutes) else 0
        val projectId = dao.getActiveProject()?.id ?: week.projectId
        val newWeek = Week(
            number = week.number + 1, projectId = projectId, startedAt = now, startEpochDay = clock.todayEpoch(),
            capMinutes = s.weeklyCapMinutes, carryInMinutes = carry,
        )
        val id = dao.insertWeek(newWeek)
        if (carry > 0) {
            dao.insertLedger(LedgerEntry(weekId = id, createdAt = now, type = LedgerType.CARRY_IN, minutes = carry, note = "${week.number}주차 미사용 ${carry}분 이월"))
        }
        audit(
            "주간 리셋",
            "${week.number}주차 보관 (적립 ${bal.earned}분 / 사용 ${bal.used}분 / 미사용 ${bal.available}분 / 완료 ${completed}개)" +
                " → ${week.number + 1}주차 시작" + if (carry > 0) " (이월 ${carry}분)" else "",
        )
        Outcome.Ok(newWeek.copy(id = id), "${week.number + 1}주차를 시작했어요!")
    }

    // =====================================================================
    // 미션 관리
    // =====================================================================

    fun validateMission(m: Mission): String? = when {
        m.title.isBlank() -> "미션 이름을 입력해 주세요."
        m.rewardMinutes !in 0..180 -> "적립 시간은 0~180분 사이여야 합니다."
        m.maxCount !in 1..20 -> "반복 횟수는 1~20회 사이여야 합니다."
        else -> null
    }

    suspend fun saveMission(m: Mission): Outcome<Long> = db.withTransaction {
        validateMission(m)?.let { return@withTransaction Outcome.Err(Reason.INVALID, it) }
        if (m.id == 0L) {
            val id = dao.insertMission(m.copy(createdAt = clock.now(), sortOrder = (dao.getAllMissions().maxOfOrNull { it.sortOrder } ?: 0) + 1))
            audit("미션", "미션 추가: ${m.title} (${m.rewardMinutes}분, ${m.period.label} ${m.maxCount}회)")
            Outcome.Ok(id, "미션을 추가했어요.")
        } else {
            val old = dao.getMission(m.id) ?: return@withTransaction Outcome.Err(Reason.NOT_FOUND, "미션을 찾을 수 없습니다.")
            dao.updateMission(m)
            val changes = buildList {
                if (old.title != m.title) add("이름 '${old.title}'→'${m.title}'")
                if (old.rewardMinutes != m.rewardMinutes) add("적립 ${old.rewardMinutes}→${m.rewardMinutes}분")
                if (old.period != m.period || old.maxCount != m.maxCount) add("반복 ${old.period.label} ${old.maxCount}회→${m.period.label} ${m.maxCount}회")
                if (old.enabled != m.enabled) add(if (m.enabled) "활성화" else "비활성화")
                if (old.requiresApproval != m.requiresApproval) add(if (m.requiresApproval) "승인 필요" else "승인 불필요")
                if (old.archived != m.archived) add(if (m.archived) "보관" else "보관 해제")
                if (old.category != m.category) add("카테고리 ${m.category.label}")
                if (old.description != m.description) add("설명 수정")
            }
            if (changes.isNotEmpty()) audit("미션", "미션 수정: ${m.title} - ${changes.joinToString(", ")}")
            Outcome.Ok(m.id, "저장했어요.")
        }
    }

    /** 완료 기록이 있는 미션은 기록 보존을 위해 삭제 대신 보관 처리한다. */
    suspend fun deleteMission(id: Long): Outcome<Unit> = db.withTransaction {
        val m = dao.getMission(id) ?: return@withTransaction Outcome.Err(Reason.NOT_FOUND, "미션을 찾을 수 없습니다.")
        if (dao.countCompletionsForMission(id) > 0) {
            dao.updateMission(m.copy(archived = true, enabled = false))
            audit("미션", "미션 보관: ${m.title} (완료 기록 보존)")
            Outcome.Ok(Unit, "완료 기록이 있어 삭제 대신 보관했어요.")
        } else {
            dao.deleteMission(id)
            audit("미션", "미션 삭제: ${m.title}")
            Outcome.Ok(Unit, "삭제했어요.")
        }
    }

    suspend fun updateWeeklyCap(minutes: Int) = db.withTransaction {
        val v = minutes.coerceIn(10, 1000)
        settings.setWeeklyCap(v)
        dao.getActiveWeek()?.let { dao.updateWeek(it.copy(capMinutes = v)) }
        audit("설정", "주간 최대 적립 시간 ${v}분으로 변경")
    }

    suspend fun setCarryOver(enabled: Boolean) {
        settings.setCarryOver(enabled)
        audit("설정", "미사용 시간 이월 ${if (enabled) "사용" else "사용 안 함"}")
    }

    suspend fun updateProfile(name: String, avatar: String) = db.withTransaction {
        val p = dao.getProfile() ?: return@withTransaction
        dao.upsertProfile(p.copy(name = name.trim().ifBlank { p.name }, avatar = avatar))
        audit("설정", "아이 프로필 수정: ${name.trim()}")
    }

    suspend fun logAudit(category: String, message: String) = audit(category, message)

    // =====================================================================
    // 현금 용돈
    // =====================================================================

    fun moneySummary(): Flow<MoneySummary> =
        combine(dao.observeMoney(), dao.observeActiveGoal(), settings.settings) { txs, goal, _ -> summarize(txs, goal) }

    fun summarize(txs: List<MoneyTx>, goal: SavingsGoal?): MoneySummary {
        val valid = txs.filter { !it.voided }
        val today = clock.today()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay()
        val monthStart = today.withDayOfMonth(1).toEpochDay()
        fun sum(list: List<MoneyTx>, vararg t: MoneyType) = list.filter { it.type in t }.sumOf { it.amount }
        val wk = valid.filter { it.dayEpoch >= weekStart }
        val mo = valid.filter { it.dayEpoch >= monthStart }
        return MoneySummary(
            cash = cashOf(valid), savings = savingsOf(valid), goal = goal,
            weekIncome = sum(wk, MoneyType.BASE, MoneyType.BONUS), weekBase = sum(wk, MoneyType.BASE), weekBonus = sum(wk, MoneyType.BONUS),
            weekSpend = sum(wk, MoneyType.SPEND), weekSave = sum(wk, MoneyType.SAVE) - sum(wk, MoneyType.WITHDRAW),
            monthIncome = sum(mo, MoneyType.BASE, MoneyType.BONUS), monthSpend = sum(mo, MoneyType.SPEND),
            monthSave = sum(mo, MoneyType.SAVE) - sum(mo, MoneyType.WITHDRAW), transactions = txs,
        )
    }

    private fun cashOf(v: List<MoneyTx>) = v.sumOf {
        when (it.type) {
            MoneyType.BASE, MoneyType.BONUS, MoneyType.WITHDRAW, MoneyType.ADJUST -> it.amount
            MoneyType.SPEND, MoneyType.SAVE -> -it.amount
        }
    }

    private fun savingsOf(v: List<MoneyTx>) = v.sumOf {
        when (it.type) { MoneyType.SAVE -> it.amount; MoneyType.WITHDRAW -> -it.amount; else -> 0L }
    }

    suspend fun addMoney(type: MoneyType, amount: Long, memo: String): Outcome<MoneyTx> = db.withTransaction {
        if (type == MoneyType.ADJUST) return@withTransaction Outcome.Err(Reason.INVALID, "조정은 지갑 대조 기능을 이용해 주세요.")
        if (amount <= 0) return@withTransaction Outcome.Err(Reason.INVALID, "금액을 1원 이상 입력해 주세요.")
        val s = settings.current()
        val all = dao.getAllMoney()
        val summary = summarize(all, null)
        when (type) {
            MoneyType.SPEND, MoneyType.SAVE -> if (amount > summary.cash)
                return@withTransaction Outcome.Err(Reason.INSUFFICIENT_BALANCE, "보유 현금(${won(summary.cash)})보다 많아요.")
            MoneyType.WITHDRAW -> if (amount > summary.savings)
                return@withTransaction Outcome.Err(Reason.INSUFFICIENT_BALANCE, "저축액(${won(summary.savings)})보다 많아요.")
            MoneyType.BONUS -> {
                if (summary.weekBonus + amount > s.bonusMax)
                    return@withTransaction Outcome.Err(Reason.OVER_ALLOWANCE_CAP, "이번 주 추가 보상 한도(${won(s.bonusMax)})를 넘어요. 현재 ${won(summary.weekBonus)}")
                if (summary.weekIncome + amount > s.allowanceCap)
                    return@withTransaction Outcome.Err(Reason.OVER_ALLOWANCE_CAP, "이번 주 용돈 총액 상한(${won(s.allowanceCap)})을 넘어요.")
            }
            MoneyType.BASE -> if (summary.weekIncome + amount > s.allowanceCap)
                return@withTransaction Outcome.Err(Reason.OVER_ALLOWANCE_CAP, "이번 주 용돈 총액 상한(${won(s.allowanceCap)})을 넘어요. 설정에서 변경할 수 있어요.")
            MoneyType.ADJUST -> Unit
        }
        val tx = MoneyTx(type = type, amount = amount, createdAt = clock.now(), dayEpoch = clock.todayEpoch(), memo = memo.trim())
        val id = dao.insertMoney(tx)
        audit("용돈", "${type.label} ${won(amount)}${if (memo.isNotBlank()) " ($memo)" else ""}")
        checkGoalAchieved()
        Outcome.Ok(tx.copy(id = id), "${type.label} ${won(amount)} 기록했어요.")
    }

    /** 실제 지갑의 현금과 앱 기록을 대조하고, 차액을 조정 기록으로 남긴다. */
    suspend fun reconcileWallet(actualCash: Long, memo: String): Outcome<Long> = db.withTransaction {
        if (actualCash < 0) return@withTransaction Outcome.Err(Reason.INVALID, "금액이 올바르지 않습니다.")
        val cash = summarize(dao.getAllMoney(), null).cash
        val diff = actualCash - cash
        if (diff == 0L) return@withTransaction Outcome.Ok(0L, "앱 기록과 실제 지갑이 일치해요!")
        dao.insertMoney(MoneyTx(type = MoneyType.ADJUST, amount = diff, createdAt = clock.now(), dayEpoch = clock.todayEpoch(),
            memo = memo.ifBlank { "지갑 대조 (기록 ${won(cash)} → 실제 ${won(actualCash)})" }))
        audit("용돈", "지갑 대조 조정 ${if (diff > 0) "+" else ""}${won(diff)}")
        Outcome.Ok(diff, "차액 ${won(diff)}을 조정 기록으로 남겼어요.")
    }

    /** 기록 취소(삭제하지 않고 무효 처리). 잔액이 음수가 되는 취소는 막는다. */
    suspend fun voidMoney(id: Long, reason: String): Outcome<Unit> = db.withTransaction {
        val t = dao.getMoney(id) ?: return@withTransaction Outcome.Err(Reason.NOT_FOUND, "기록을 찾을 수 없습니다.")
        if (t.voided) return@withTransaction Outcome.Err(Reason.ALREADY_DECIDED, "이미 취소된 기록입니다.")
        val after = summarize(dao.getAllMoney().map { if (it.id == id) it.copy(voided = true) else it }, null)
        if (after.cash < 0 || after.savings < 0) return@withTransaction Outcome.Err(Reason.INVALID, "취소하면 잔액이 음수가 되어 취소할 수 없어요.")
        dao.updateMoney(t.copy(voided = true, voidReason = reason.trim()))
        audit("용돈", "기록 취소: ${t.type.label} ${won(t.amount)} (사유: ${reason.ifBlank { "없음" }})")
        Outcome.Ok(Unit, "기록을 취소했어요.")
    }

    suspend fun setGoal(name: String, target: Long): Outcome<Unit> = db.withTransaction {
        if (name.isBlank() || target <= 0) return@withTransaction Outcome.Err(Reason.INVALID, "목표 이름과 금액을 확인해 주세요.")
        dao.deactivateGoals()
        dao.insertGoal(SavingsGoal(name = name.trim(), targetAmount = target, createdAt = clock.now()))
        audit("용돈", "저축 목표 설정: ${name.trim()} ${won(target)}")
        checkGoalAchieved()
        Outcome.Ok(Unit, "저축 목표를 설정했어요.")
    }

    private suspend fun checkGoalAchieved() {
        val goal = dao.getAllGoals().lastOrNull { it.active } ?: return
        if (goal.achievedAt == null && savingsOf(dao.getAllMoney().filter { !it.voided }) >= goal.targetAmount) {
            dao.updateGoal(goal.copy(achievedAt = clock.now()))
        }
    }

    // =====================================================================
    // 12주 성장 프로젝트
    // =====================================================================

    fun growth(): Flow<GrowthState?> = dao.observeActiveProject().flatMapLatest { project ->
        if (project == null) flowOf(null)
        else combine(dao.observeWeeks(), dao.observeAllCompletions(), dao.observeNotes(), dao.observeLedger()) { weeks, comps, notes, _ ->
            buildGrowth(project, weeks, comps, notes)
        }
    }

    private suspend fun buildGrowth(project: GrowthProject, allWeeks: List<Week>, comps: List<MissionCompletion>, notes: List<ParentNote>): GrowthState {
        val weeks = allWeeks.filter { it.projectId == project.id }.sortedBy { it.number }
        val approvedByWeek = comps.filter { it.status == CompletionStatus.APPROVED }.groupBy { it.weekId }
        val weekIndex = weeks.indexOfFirst { it.status == WeekStatus.ACTIVE }.let { if (it < 0) weeks.size else it + 1 }
        val current = GrowthStages.stageForWeek(weekIndex.coerceAtLeast(1))
        val summaries = weeks.map { w ->
            val ap = approvedByWeek[w.id].orEmpty()
            val (earned, used) = if (w.status == WeekStatus.CLOSED) (w.closedEarned ?: 0) to (w.closedUsed ?: 0)
            else balance(w.id).let { it.earned to it.used }
            WeekSummary(w, earned, used, ap.size, ap.map { it.dayEpoch }.distinct().size)
        }
        var prevDays: Int? = null
        val rows = GrowthStages.stages.map { st ->
            val ws = summaries.withIndex().filter { (i, _) -> (i + 1) in st.weeks }.map { it.value }
            val days = ws.flatMap { s -> approvedByWeek[s.week.id].orEmpty().map { it.dayEpoch } }.distinct().size
            val state = when {
                weekIndex > st.weeks.last -> StageState.DONE
                weekIndex in st.weeks -> StageState.CURRENT
                else -> StageState.UPCOMING
            }
            val row = StageRow(st, state, days, ws.sumOf { it.completed }, ws.count { it.week.status == WeekStatus.CLOSED },
                if (state == StageState.UPCOMING) null else prevDays?.let { days - it })
            prevDays = days
            row
        }
        return GrowthState(project, weekIndex, current, rows, notes.filter { it.projectId == project.id }, summaries.reversed())
    }

    suspend fun addParentNote(stageIndex: Int, message: String): Outcome<Unit> = db.withTransaction {
        if (message.isBlank()) return@withTransaction Outcome.Err(Reason.INVALID, "메시지를 입력해 주세요.")
        val p = dao.getActiveProject() ?: return@withTransaction Outcome.Err(Reason.NOT_FOUND, "진행 중인 프로젝트가 없습니다.")
        dao.insertNote(ParentNote(projectId = p.id, stageIndex = stageIndex, message = message.trim(), createdAt = clock.now()))
        Outcome.Ok(Unit, "칭찬 메시지를 남겼어요.")
    }

    suspend fun deleteParentNote(id: Long) = dao.deleteNote(id)

    /** 새로운 12주 프로젝트 시작. 현재 진행 중인 주차부터 새 프로젝트의 1주차가 된다. 과거 기록은 그대로 보존. */
    suspend fun startNewProject(title: String): Outcome<Unit> = db.withTransaction {
        val now = clock.now()
        dao.getActiveProject()?.let { dao.updateProject(it.copy(active = false, endedAt = now)) }
        val id = dao.insertProject(GrowthProject(title = title.ifBlank { "새 12주 성장 프로젝트" }, startedAt = now))
        dao.getActiveWeek()?.let { dao.updateWeek(it.copy(projectId = id)) }
        audit("성장 프로젝트", "새 12주 프로젝트 시작: ${title.ifBlank { "새 12주 성장 프로젝트" }}")
        Outcome.Ok(Unit, "새로운 12주 프로젝트를 시작했어요!")
    }

    // =====================================================================
    // 전체 삭제
    // =====================================================================

    suspend fun clearAllTables() {
        db.withTransaction {
            dao.clearCompletions(); dao.clearLedger(); dao.clearSessions(); dao.clearMoney(); dao.clearGoals()
            dao.clearNotes(); dao.clearWeeks(); dao.clearProjects(); dao.clearMissions(); dao.clearProfile(); dao.clearAudit()
        }
    }

    suspend fun deleteAllData() {
        clearAllTables()
        settings.clear()
    }

    companion object {
        fun won(v: Long): String = "%,d원".format(v)
        fun weekRangeText(startEpochDay: Long): String {
            val d = LocalDate.ofEpochDay(startEpochDay)
            return "${d.monthValue}/${d.dayOfMonth}~"
        }
    }
}
