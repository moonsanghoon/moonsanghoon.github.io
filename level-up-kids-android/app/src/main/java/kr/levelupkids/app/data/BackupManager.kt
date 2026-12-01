package kr.levelupkids.app.data

import androidx.room.withTransaction
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kr.levelupkids.app.domain.AppClock
import java.security.MessageDigest

@Serializable
data class BackupData(
    val profiles: List<ChildProfile>,
    val missions: List<Mission>,
    val weeks: List<Week>,
    val completions: List<MissionCompletion>,
    val ledger: List<LedgerEntry>,
    val sessions: List<GameSession>,
    val money: List<MoneyTx>,
    val goals: List<SavingsGoal>,
    val projects: List<GrowthProject>,
    val notes: List<ParentNote>,
    val audit: List<AuditLog>,
    val settings: AppSettings,
)

/**
 * JSON 백업/복원.
 * 파일 구조: { format, version, exportedAt, checksum(SHA-256 of data), data }
 * 복원 전 형식, 체크섬, 참조 무결성을 모두 검증하고, 하나라도 실패하면 기존 데이터를 건드리지 않는다.
 */
class BackupManager(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val clock: AppClock = AppClock.System,
) {
    private val dao = db.dao()
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = false; prettyPrint = false }

    suspend fun export(): String {
        val data = db.withTransaction {
            BackupData(
                profiles = listOfNotNull(dao.getProfile()), missions = dao.getAllMissions(), weeks = dao.getWeeks(),
                completions = dao.getAllCompletions(), ledger = dao.getAllLedger(), sessions = dao.getAllSessions(),
                money = dao.getAllMoney(), goals = dao.getAllGoals(), projects = dao.getAllProjects(),
                notes = dao.getAllNotes(), audit = dao.getAllAudit(), settings = settings.current(),
            )
        }
        val dataElement = json.encodeToJsonElement(BackupData.serializer(), data)
        val root = JsonObject(
            linkedMapOf(
                "format" to JsonPrimitive(FORMAT),
                "version" to JsonPrimitive(VERSION),
                "exportedAt" to JsonPrimitive(clock.now()),
                "checksum" to JsonPrimitive(sha256(json.encodeToString(JsonElement.serializer(), dataElement))),
                "data" to dataElement,
            )
        )
        return json.encodeToString(JsonElement.serializer(), root)
    }

    /** 백업 파일을 해석하고 검증한다. 실패 시 사용자에게 보여줄 이유를 반환. */
    fun parseAndValidate(text: String): Outcome<BackupData> {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse {
            return Outcome.Err(Reason.INVALID, "JSON 형식이 아닙니다.")
        }
        if (root["format"]?.jsonPrimitive?.content != FORMAT) return Outcome.Err(Reason.INVALID, "LEVEL UP KIDS 백업 파일이 아닙니다.")
        val version = runCatching { root["version"]!!.jsonPrimitive.int }.getOrElse { return Outcome.Err(Reason.INVALID, "버전 정보가 없습니다.") }
        if (version > VERSION) return Outcome.Err(Reason.INVALID, "더 새로운 버전의 앱에서 만든 백업입니다. 앱을 업데이트해 주세요.")
        val dataEl = root["data"] ?: return Outcome.Err(Reason.INVALID, "데이터가 없습니다.")
        val checksum = root["checksum"]?.jsonPrimitive?.content
        if (checksum != sha256(json.encodeToString(JsonElement.serializer(), dataEl))) {
            return Outcome.Err(Reason.INVALID, "체크섬이 일치하지 않습니다. 파일이 손상되었거나 수정되었습니다.")
        }
        val data = runCatching { json.decodeFromJsonElement(BackupData.serializer(), dataEl) }.getOrElse {
            return Outcome.Err(Reason.INVALID, "데이터 구조가 올바르지 않습니다: ${it.message?.take(120)}")
        }
        validateIntegrity(data)?.let { return Outcome.Err(Reason.INVALID, "무결성 검사 실패: $it") }
        return Outcome.Ok(data)
    }

    fun validateIntegrity(d: BackupData): String? {
        if (d.profiles.size != 1) return "아이 프로필이 1개가 아닙니다."
        if (d.settings.pinHash.isBlank() || d.settings.pinSalt.isBlank()) return "부모 PIN 정보가 없습니다."
        fun <T> dup(list: List<T>, id: (T) -> Long) = list.size != list.map(id).toSet().size
        if (dup(d.missions) { it.id } || dup(d.weeks) { it.id } || dup(d.completions) { it.id } || dup(d.sessions) { it.id } ||
            dup(d.money) { it.id } || dup(d.ledger) { it.id } || dup(d.projects) { it.id }
        ) return "중복된 ID가 있습니다."
        if (d.weeks.count { it.status == WeekStatus.ACTIVE } != 1) return "진행 중인 주차가 정확히 1개여야 합니다."
        val projectIds = d.projects.map { it.id }.toSet()
        if (d.weeks.any { it.projectId !in projectIds }) return "주차가 존재하지 않는 프로젝트를 참조합니다."
        val weekIds = d.weeks.map { it.id }.toSet()
        val missionIds = d.missions.map { it.id }.toSet()
        if (d.completions.any { it.weekId !in weekIds || it.missionId !in missionIds }) return "미션 완료 기록의 참조가 올바르지 않습니다."
        if (d.ledger.any { it.weekId !in weekIds }) return "적립 거래 내역의 참조가 올바르지 않습니다."
        if (d.sessions.any { it.weekId !in weekIds }) return "게임 사용 기록의 참조가 올바르지 않습니다."
        if (d.sessions.count { it.status != SessionStatus.FINISHED } > 1) return "진행 중인 타이머가 2개 이상입니다."
        if (d.notes.any { it.projectId !in projectIds }) return "칭찬 메시지의 참조가 올바르지 않습니다."
        if (d.missions.any { it.rewardMinutes < 0 || it.maxCount < 1 }) return "미션 설정 값이 올바르지 않습니다."
        if (d.money.any { it.type != MoneyType.ADJUST && it.amount <= 0 }) return "용돈 금액이 올바르지 않습니다."
        if (d.sessions.any { it.requestedMinutes <= 0 || (it.usedMinutes ?: 0) < 0 }) return "게임 사용 기록 값이 올바르지 않습니다."
        return null
    }

    /** 검증된 백업으로 전체 교체. DB 교체는 하나의 트랜잭션으로 수행되어 실패 시 기존 데이터가 유지된다. */
    suspend fun restore(d: BackupData) {
        require(validateIntegrity(d) == null)
        db.withTransaction {
            dao.clearCompletions(); dao.clearLedger(); dao.clearSessions(); dao.clearMoney(); dao.clearGoals()
            dao.clearNotes(); dao.clearWeeks(); dao.clearProjects(); dao.clearMissions(); dao.clearProfile(); dao.clearAudit()
            dao.insertProfiles(d.profiles); dao.insertMissions(d.missions); dao.insertProjects(d.projects); dao.insertWeeks(d.weeks)
            dao.insertCompletions(d.completions); dao.insertLedgers(d.ledger); dao.insertSessions(d.sessions)
            dao.insertMoneys(d.money); dao.insertGoals(d.goals); dao.insertNotes(d.notes); dao.insertAudits(d.audit)
            dao.insertAudit(AuditLog(createdAt = clock.now(), category = "백업", message = "백업 파일에서 데이터 복원"))
        }
        settings.replaceAll(d.settings.copy(onboarded = true))
    }

    companion object {
        const val FORMAT = "LEVEL_UP_KIDS_BACKUP"
        const val VERSION = 1

        fun sha256(s: String): String =
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
