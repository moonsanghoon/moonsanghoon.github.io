package kr.levelupkids.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kr.levelupkids.app.data.AppDatabase
import kr.levelupkids.app.data.BackupManager
import kr.levelupkids.app.data.LevelUpRepository
import kr.levelupkids.app.data.SettingsRepository
import kr.levelupkids.app.domain.AppClock
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** 테스트용 시계: 시간을 직접 앞으로 돌릴 수 있다. */
class FakeClock(start: LocalDateTime = LocalDateTime.of(2026, 11, 30, 9, 0)) : AppClock {
    private val zone = ZoneId.of("Asia/Seoul")
    var t: Long = start.atZone(zone).toInstant().toEpochMilli()
    override fun now() = t
    override fun zone(): ZoneId = zone
    fun advanceMinutes(m: Long) { t += m * 60_000 }
    fun advanceSeconds(s: Long) { t += s * 1000 }
    fun advanceDays(d: Long) { t += d * 86_400_000 }
}

/**
 * 하나의 '앱 프로세스'를 흉내낸다. [close] 후 같은 파일로 새 [TestProcess] 를 만들면
 * 앱 종료/재부팅 후 재실행과 같은 상황(메모리 상태 없음, 디스크에서만 복원)이 된다.
 */
class TestProcess(
    val clock: FakeClock,
    val dbName: String?,
    val prefsFile: File,
) {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { prefsFile })
    val db: AppDatabase = if (dbName == null) Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
    else Room.databaseBuilder(ctx, AppDatabase::class.java, dbName).build()
    val settings = SettingsRepository(store, clock::now)
    val repo = LevelUpRepository(db, settings, clock)
    val backup = BackupManager(db, settings, clock)

    fun close() {
        db.close()
        // DataStore 는 같은 파일에 하나만 활성화될 수 있으므로, 완전히 종료될 때까지 기다린다.
        runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    companion object {
        private var n = 0
        fun newFiles(tmp: File): Pair<String, File> {
            n++
            return "test_${System.nanoTime()}_$n.db" to File(tmp, "prefs_${System.nanoTime()}_$n.preferences_pb")
        }
    }
}
