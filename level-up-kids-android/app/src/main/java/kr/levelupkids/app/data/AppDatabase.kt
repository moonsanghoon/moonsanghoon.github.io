package kr.levelupkids.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LevelUpDao {
    // ---------- 프로필 ----------
    @Query("SELECT * FROM child_profile WHERE id = 1")
    fun observeProfile(): Flow<ChildProfile?>

    @Query("SELECT * FROM child_profile WHERE id = 1")
    suspend fun getProfile(): ChildProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(p: ChildProfile)

    // ---------- 미션 ----------
    @Query("SELECT * FROM missions WHERE archived = 0 ORDER BY sortOrder, id")
    fun observeMissions(): Flow<List<Mission>>

    @Query("SELECT * FROM missions ORDER BY sortOrder, id")
    fun observeAllMissions(): Flow<List<Mission>>

    @Query("SELECT * FROM missions ORDER BY id")
    suspend fun getAllMissions(): List<Mission>

    @Query("SELECT * FROM missions WHERE id = :id")
    suspend fun getMission(id: Long): Mission?

    @Insert
    suspend fun insertMission(m: Mission): Long

    @Insert
    suspend fun insertMissions(m: List<Mission>)

    @Update
    suspend fun updateMission(m: Mission)

    @Query("DELETE FROM missions WHERE id = :id")
    suspend fun deleteMission(id: Long)

    @Query("SELECT COUNT(*) FROM completions WHERE missionId = :missionId")
    suspend fun countCompletionsForMission(missionId: Long): Int

    // ---------- 주차 ----------
    @Query("SELECT * FROM weeks WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1")
    fun observeActiveWeek(): Flow<Week?>

    @Query("SELECT * FROM weeks WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1")
    suspend fun getActiveWeek(): Week?

    @Query("SELECT COUNT(*) FROM weeks WHERE status = 'ACTIVE'")
    suspend fun countActiveWeeks(): Int

    @Query("SELECT * FROM weeks ORDER BY number DESC")
    fun observeWeeks(): Flow<List<Week>>

    @Query("SELECT * FROM weeks ORDER BY number")
    suspend fun getWeeks(): List<Week>

    @Query("SELECT * FROM weeks WHERE id = :id")
    suspend fun getWeek(id: Long): Week?

    @Insert
    suspend fun insertWeek(w: Week): Long

    @Update
    suspend fun updateWeek(w: Week)

    // ---------- 미션 완료 ----------
    @Query("SELECT * FROM completions WHERE weekId = :weekId ORDER BY requestedAt DESC")
    fun observeCompletions(weekId: Long): Flow<List<MissionCompletion>>

    @Query("SELECT * FROM completions WHERE weekId = :weekId ORDER BY requestedAt DESC")
    suspend fun getCompletions(weekId: Long): List<MissionCompletion>

    @Query("SELECT * FROM completions ORDER BY requestedAt")
    suspend fun getAllCompletions(): List<MissionCompletion>

    @Query("SELECT * FROM completions ORDER BY requestedAt")
    fun observeAllCompletions(): Flow<List<MissionCompletion>>

    @Query("SELECT * FROM completions WHERE id = :id")
    suspend fun getCompletion(id: Long): MissionCompletion?

    @Query("SELECT * FROM completions WHERE status = 'PENDING' ORDER BY requestedAt")
    fun observePending(): Flow<List<MissionCompletion>>

    @Query(
        "SELECT COUNT(*) FROM completions WHERE weekId = :weekId AND missionId = :missionId " +
            "AND dayEpoch = :day AND status IN (:statuses)"
    )
    suspend fun countForDay(weekId: Long, missionId: Long, day: Long, statuses: List<CompletionStatus>): Int

    @Query(
        "SELECT COUNT(*) FROM completions WHERE weekId = :weekId AND missionId = :missionId " +
            "AND status IN (:statuses)"
    )
    suspend fun countForWeek(weekId: Long, missionId: Long, statuses: List<CompletionStatus>): Int

    @Query("SELECT COALESCE(SUM(rewardMinutes), 0) FROM completions WHERE weekId = :weekId AND status = 'APPROVED'")
    suspend fun sumApprovedReward(weekId: Long): Int

    @Query("SELECT COUNT(*) FROM completions WHERE status = 'APPROVED'")
    fun observeTotalApproved(): Flow<Int>

    @Insert
    suspend fun insertCompletion(c: MissionCompletion): Long

    @Update
    suspend fun updateCompletion(c: MissionCompletion)

    // ---------- 게임 시간 거래 ----------
    @Insert
    suspend fun insertLedger(e: LedgerEntry): Long

    @Query("SELECT * FROM ledger ORDER BY createdAt DESC, id DESC")
    fun observeLedger(): Flow<List<LedgerEntry>>

    @Query("SELECT * FROM ledger ORDER BY id")
    suspend fun getAllLedger(): List<LedgerEntry>

    // ---------- 게임 세션 ----------
    @Query("SELECT * FROM game_sessions WHERE status IN ('RUNNING','PAUSED') ORDER BY id DESC LIMIT 1")
    fun observeActiveSession(): Flow<GameSession?>

    @Query("SELECT * FROM game_sessions WHERE status IN ('RUNNING','PAUSED') ORDER BY id DESC LIMIT 1")
    suspend fun getActiveSession(): GameSession?

    @Query("SELECT * FROM game_sessions WHERE weekId = :weekId ORDER BY id DESC")
    fun observeSessions(weekId: Long): Flow<List<GameSession>>

    @Query("SELECT * FROM game_sessions WHERE id = :id")
    suspend fun getSession(id: Long): GameSession?

    @Query("SELECT * FROM game_sessions ORDER BY id")
    suspend fun getAllSessions(): List<GameSession>

    @Query("SELECT COALESCE(SUM(usedMinutes), 0) FROM game_sessions WHERE weekId = :weekId AND status = 'FINISHED'")
    suspend fun sumUsedMinutes(weekId: Long): Int

    @Insert
    suspend fun insertSession(s: GameSession): Long

    @Update
    suspend fun updateSession(s: GameSession)

    // ---------- 용돈 ----------
    @Query("SELECT * FROM money_tx ORDER BY createdAt DESC, id DESC")
    fun observeMoney(): Flow<List<MoneyTx>>

    @Query("SELECT * FROM money_tx ORDER BY id")
    suspend fun getAllMoney(): List<MoneyTx>

    @Query("SELECT * FROM money_tx WHERE id = :id")
    suspend fun getMoney(id: Long): MoneyTx?

    @Insert
    suspend fun insertMoney(t: MoneyTx): Long

    @Update
    suspend fun updateMoney(t: MoneyTx)

    @Query("SELECT * FROM savings_goals WHERE active = 1 ORDER BY id DESC LIMIT 1")
    fun observeActiveGoal(): Flow<SavingsGoal?>

    @Query("SELECT * FROM savings_goals ORDER BY id")
    suspend fun getAllGoals(): List<SavingsGoal>

    @Query("UPDATE savings_goals SET active = 0 WHERE active = 1")
    suspend fun deactivateGoals()

    @Insert
    suspend fun insertGoal(g: SavingsGoal): Long

    @Update
    suspend fun updateGoal(g: SavingsGoal)

    // ---------- 성장 프로젝트 ----------
    @Query("SELECT * FROM growth_projects WHERE active = 1 ORDER BY id DESC LIMIT 1")
    fun observeActiveProject(): Flow<GrowthProject?>

    @Query("SELECT * FROM growth_projects WHERE active = 1 ORDER BY id DESC LIMIT 1")
    suspend fun getActiveProject(): GrowthProject?

    @Query("SELECT * FROM growth_projects ORDER BY id")
    suspend fun getAllProjects(): List<GrowthProject>

    @Insert
    suspend fun insertProject(p: GrowthProject): Long

    @Update
    suspend fun updateProject(p: GrowthProject)

    @Query("SELECT * FROM parent_notes ORDER BY createdAt DESC")
    fun observeNotes(): Flow<List<ParentNote>>

    @Query("SELECT * FROM parent_notes ORDER BY id")
    suspend fun getAllNotes(): List<ParentNote>

    @Insert
    suspend fun insertNote(n: ParentNote): Long

    @Query("DELETE FROM parent_notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    // ---------- 변경 이력 ----------
    @Insert
    suspend fun insertAudit(a: AuditLog): Long

    @Query("SELECT * FROM audit_log ORDER BY createdAt DESC, id DESC LIMIT 500")
    fun observeAudit(): Flow<List<AuditLog>>

    @Query("SELECT * FROM audit_log ORDER BY id")
    suspend fun getAllAudit(): List<AuditLog>

    // ---------- 백업 복원 / 전체 삭제용 ----------
    @Insert suspend fun insertProfiles(v: List<ChildProfile>)
    @Insert suspend fun insertWeeks(v: List<Week>)
    @Insert suspend fun insertCompletions(v: List<MissionCompletion>)
    @Insert suspend fun insertLedgers(v: List<LedgerEntry>)
    @Insert suspend fun insertSessions(v: List<GameSession>)
    @Insert suspend fun insertMoneys(v: List<MoneyTx>)
    @Insert suspend fun insertGoals(v: List<SavingsGoal>)
    @Insert suspend fun insertProjects(v: List<GrowthProject>)
    @Insert suspend fun insertNotes(v: List<ParentNote>)
    @Insert suspend fun insertAudits(v: List<AuditLog>)

    @Query("DELETE FROM child_profile") suspend fun clearProfile()
    @Query("DELETE FROM missions") suspend fun clearMissions()
    @Query("DELETE FROM weeks") suspend fun clearWeeks()
    @Query("DELETE FROM completions") suspend fun clearCompletions()
    @Query("DELETE FROM ledger") suspend fun clearLedger()
    @Query("DELETE FROM game_sessions") suspend fun clearSessions()
    @Query("DELETE FROM money_tx") suspend fun clearMoney()
    @Query("DELETE FROM savings_goals") suspend fun clearGoals()
    @Query("DELETE FROM growth_projects") suspend fun clearProjects()
    @Query("DELETE FROM parent_notes") suspend fun clearNotes()
    @Query("DELETE FROM audit_log") suspend fun clearAudit()
}

@Database(
    entities = [
        ChildProfile::class, Mission::class, Week::class, MissionCompletion::class,
        LedgerEntry::class, GameSession::class, MoneyTx::class, SavingsGoal::class,
        GrowthProject::class, ParentNote::class, AuditLog::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): LevelUpDao

    companion object {
        const val NAME = "levelupkids.db"

        /**
         * 주의: fallbackToDestructiveMigration 을 사용하지 않는다.
         * 향후 스키마 변경 시 반드시 Migration 을 추가해야 기존 데이터가 보존된다.
         */
        fun build(context: Context, name: String = NAME): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name).build()
    }
}
