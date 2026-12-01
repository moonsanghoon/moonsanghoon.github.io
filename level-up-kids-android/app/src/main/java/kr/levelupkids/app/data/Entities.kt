package kr.levelupkids.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 미션 카테고리 */
enum class MissionCategory(val label: String, val emoji: String) {
    STUDY("공부", "📚"),
    HABIT("생활습관", "🌱"),
    TIDY("정리정돈", "🧹"),
    FAMILY("가족도움", "🤝"),
    SELF("자기관리", "🪥"),
    INDEPENDENCE("독립심", "🦁"),
    SPECIAL("특별미션", "⭐"),
}

/** 반복 주기: 하루 N회 또는 주 N회 */
enum class RepeatPeriod(val label: String) { DAILY("하루"), WEEKLY("주") }

/** 미션 완료 요청 상태 */
enum class CompletionStatus(val label: String) {
    PENDING("승인 대기"),
    APPROVED("승인 완료"),
    REJECTED("반려"),
    CANCELLED("승인 취소"),
    EXPIRED("주간 리셋으로 만료"),
}

enum class WeekStatus { ACTIVE, CLOSED }

enum class SessionStatus(val label: String) {
    RUNNING("진행 중"), PAUSED("일시정지"), FINISHED("종료"),
}

/** 게임 시간 거래(변경 이력) 종류 */
enum class LedgerType(val label: String) {
    EARN("미션 적립"),
    EARN_CAPPED("한도 도달(성취만 기록)"),
    CANCEL("적립 취소"),
    USE("게임 시간 사용"),
    CARRY_IN("지난주 이월"),
}

/** 현금 용돈 거래 종류 */
enum class MoneyType(val label: String) {
    BASE("기본 용돈 지급"),
    BONUS("추가 미션 보상"),
    SPEND("소비"),
    SAVE("저축(현금→저금)"),
    WITHDRAW("저축 인출(저금→현금)"),
    ADJUST("지갑 대조 조정"),
}

@Serializable
@Entity(tableName = "child_profile")
data class ChildProfile(
    @PrimaryKey val id: Long = 1,
    val name: String,
    val avatar: String = "🦊",
    val createdAt: Long,
)

@Serializable
@Entity(tableName = "missions")
data class Mission(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val category: MissionCategory,
    val rewardMinutes: Int,
    val period: RepeatPeriod,
    val maxCount: Int,
    val requiresApproval: Boolean = true,
    val enabled: Boolean = true,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    /** 기본 미션 식별용 키 (MEAL, SLEEP_ALONE 등). 사용자 추가 미션은 null */
    val templateKey: String? = null,
    val createdAt: Long = 0,
)

@Serializable
@Entity(tableName = "weeks", indices = [Index("status"), Index("projectId")])
data class Week(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 앱 사용 이후 누적 주차 번호 (1부터) */
    val number: Int,
    val projectId: Long,
    val startedAt: Long,
    val startEpochDay: Long,
    val endedAt: Long? = null,
    val status: WeekStatus = WeekStatus.ACTIVE,
    val capMinutes: Int = 180,
    val carryInMinutes: Int = 0,
    val parentComment: String = "",
    // 정산(마감) 시점에 고정 저장하는 요약
    val closedEarned: Int? = null,
    val closedUsed: Int? = null,
    val closedCompleted: Int? = null,
    val closedUnused: Int? = null,
)

@Serializable
@Entity(
    tableName = "completions",
    indices = [Index("weekId"), Index("missionId"), Index(value = ["weekId", "missionId", "dayEpoch"])],
)
data class MissionCompletion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val missionId: Long,
    val weekId: Long,
    val dayEpoch: Long,
    val missionTitle: String,
    /** 승인 시점의 미션 보상(분) */
    val rewardMinutes: Int,
    /** 승인 시 실제로 한도 내에서 적립된 분 (한도 초과분은 0) */
    val creditedMinutes: Int = 0,
    val status: CompletionStatus,
    val requestedAt: Long,
    val decidedAt: Long? = null,
    val rejectReason: String? = null,
    val cancelReason: String? = null,
    val cancelledAt: Long? = null,
)

@Serializable
@Entity(tableName = "ledger", indices = [Index("weekId")])
data class LedgerEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val weekId: Long,
    val createdAt: Long,
    val type: LedgerType,
    /** 증가는 +, 감소는 - */
    val minutes: Int,
    val completionId: Long? = null,
    val sessionId: Long? = null,
    val note: String = "",
)

@Serializable
@Entity(tableName = "game_sessions", indices = [Index("weekId"), Index("status")])
data class GameSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val weekId: Long,
    val requestedMinutes: Int,
    val status: SessionStatus,
    val approvedAt: Long,
    val startedAt: Long,
    /** 현재 일시정지가 시작된 시각 (일시정지 중이 아니면 null) */
    val pausedAt: Long? = null,
    /** 지금까지 끝난 일시정지 구간의 합 */
    val totalPausedMs: Long = 0,
    val pauseCount: Int = 0,
    val endedAt: Long? = null,
    val usedSeconds: Long? = null,
    val usedMinutes: Int? = null,
    val endReason: String? = null,
)

@Serializable
@Entity(tableName = "money_tx", indices = [Index("dayEpoch")])
data class MoneyTx(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: MoneyType,
    /** ADJUST 를 제외하면 항상 양수. ADJUST 는 +/- 가능 */
    val amount: Long,
    val createdAt: Long,
    val dayEpoch: Long,
    val memo: String = "",
    val voided: Boolean = false,
    val voidReason: String? = null,
)

@Serializable
@Entity(tableName = "savings_goals")
data class SavingsGoal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetAmount: Long,
    val createdAt: Long,
    val achievedAt: Long? = null,
    val active: Boolean = true,
)

@Serializable
@Entity(tableName = "growth_projects")
data class GrowthProject(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val active: Boolean = true,
)

/** 부모 칭찬 메시지 (12주 단계별) */
@Serializable
@Entity(tableName = "parent_notes", indices = [Index("projectId")])
data class ParentNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val stageIndex: Int,
    val message: String,
    val createdAt: Long,
)

/** 설정 변경, 리셋, 복원 등 전체 변경 이력 */
@Serializable
@Entity(tableName = "audit_log")
data class AuditLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val category: String,
    val message: String,
)
