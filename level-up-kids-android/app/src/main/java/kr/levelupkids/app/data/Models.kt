package kr.levelupkids.app.data

import kr.levelupkids.app.domain.GrowthStage

/** 작업 결과. 실패 시 사용자에게 보여줄 한국어 메시지를 담는다. */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T, val message: String = "") : Outcome<T>
    data class Err(val reason: Reason, val message: String) : Outcome<Nothing>
}

enum class Reason {
    NOT_FOUND, LIMIT_REACHED, ALREADY_DECIDED, INSUFFICIENT_BALANCE, SESSION_ACTIVE,
    NO_ACTIVE_SESSION, INVALID, NOT_ACTIVE_WEEK, OVER_ALLOWANCE_CAP,
}

/**
 * 주간 게임 시간 잔액
 * earned = min(cap, rawEarned), available = max(0, earned + carryIn - used - reserved)
 */
data class WeekBalance(
    val cap: Int,
    val carryIn: Int,
    val rawEarned: Int,
    val earned: Int,
    val used: Int,
    val reserved: Int,
) {
    val available: Int get() = (earned + carryIn - used - reserved).coerceAtLeast(0)
    val capReached: Boolean get() = rawEarned >= cap
    val progress: Float get() = if (cap <= 0) 0f else (earned.toFloat() / cap).coerceIn(0f, 1f)

    companion object {
        fun compute(week: Week, approvedRewards: Int, usedMinutes: Int, reserved: Int) = WeekBalance(
            cap = week.capMinutes,
            carryIn = week.carryInMinutes,
            rawEarned = approvedRewards,
            earned = minOf(week.capMinutes, approvedRewards),
            used = usedMinutes,
            reserved = reserved,
        )
    }
}

/** 오늘 기준 미션 진행 상태 */
data class MissionToday(
    val mission: Mission,
    /** 현재 주기(오늘 또는 이번 주)에 승인 대기 + 승인 완료된 횟수 */
    val usedInPeriod: Int,
    val approvedInPeriod: Int,
    val pendingInPeriod: Int,
    val lastRejected: MissionCompletion?,
) {
    val canRequest: Boolean get() = mission.enabled && usedInPeriod < mission.maxCount
    val statusLabel: String
        get() = when {
            pendingInPeriod > 0 -> CompletionStatus.PENDING.label
            approvedInPeriod >= mission.maxCount -> CompletionStatus.APPROVED.label
            approvedInPeriod > 0 -> "${approvedInPeriod}/${mission.maxCount} 승인"
            lastRejected != null -> CompletionStatus.REJECTED.label
            else -> "미완료"
        }
}

data class Dashboard(
    val profile: ChildProfile?,
    val week: Week,
    val balance: WeekBalance,
    val missions: List<MissionToday>,
    val weekCompletions: List<MissionCompletion>,
    val sessions: List<GameSession>,
    val activeSession: GameSession?,
    val totalApprovedAllTime: Int,
) {
    val approvedCount get() = weekCompletions.count { it.status == CompletionStatus.APPROVED }
    val pendingCount get() = weekCompletions.count { it.status == CompletionStatus.PENDING }
}

data class MissionRate(val title: String, val approved: Int, val possible: Int) {
    val rate: Float get() = if (possible == 0) 0f else approved.toFloat() / possible
}

data class SettlementReport(
    val week: Week,
    val balance: WeekBalance,
    val completed: Int,
    val pending: Int,
    val cappedCount: Int,
    val topMissions: List<Pair<String, Int>>,
    val lowMissions: List<MissionRate>,
    val previous: Week?,
    val days: Int,
) {
    val unused: Int get() = balance.available
    val diffEarned: Int? get() = previous?.closedEarned?.let { balance.earned - it }
    val diffCompleted: Int? get() = previous?.closedCompleted?.let { completed - it }
}

data class MoneySummary(
    val cash: Long,
    val savings: Long,
    val goal: SavingsGoal?,
    val weekIncome: Long,
    val weekBase: Long,
    val weekBonus: Long,
    val weekSpend: Long,
    val weekSave: Long,
    val monthIncome: Long,
    val monthSpend: Long,
    val monthSave: Long,
    val transactions: List<MoneyTx>,
) {
    val goalRate: Float get() = goal?.let { if (it.targetAmount <= 0) 0f else (savings.toFloat() / it.targetAmount).coerceIn(0f, 1f) } ?: 0f
    val goalPercentText: String get() = goal?.let {
        if (it.targetAmount <= 0) "0%" else "%.1f%%".format(savings * 100.0 / it.targetAmount)
    } ?: "-"
}

enum class StageState { DONE, CURRENT, UPCOMING }

data class StageRow(
    val stage: GrowthStage,
    val state: StageState,
    val successDays: Int,
    val approvedCount: Int,
    val weeksDone: Int,
    /** 이전 단계 대비 성공 일수 변화 (첫 단계는 null) */
    val changeFromPrev: Int?,
)

data class WeekSummary(val week: Week, val earned: Int, val used: Int, val completed: Int, val successDays: Int)

data class GrowthState(
    val project: GrowthProject,
    val weekIndex: Int,
    val currentStage: GrowthStage,
    val stages: List<StageRow>,
    val notes: List<ParentNote>,
    val weeks: List<WeekSummary>,
) {
    val finished: Boolean get() = weekIndex > 12
}
