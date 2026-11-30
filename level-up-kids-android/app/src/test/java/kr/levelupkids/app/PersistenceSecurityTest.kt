package kr.levelupkids.app

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.levelupkids.app.data.MoneyType
import kr.levelupkids.app.data.Outcome
import kr.levelupkids.app.data.PinResult
import kr.levelupkids.app.data.SessionStatus
import kr.levelupkids.app.domain.TimerMath
import kr.levelupkids.app.timer.BootReceiver
import kr.levelupkids.app.timer.TimerController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/**
 * 테스트 11, 12, 16, 17, 18: 앱 종료/재부팅 후 복원, 백업/복원, PIN 보호.
 * 디스크의 DB 파일과 DataStore 파일을 닫았다가 새 인스턴스로 다시 열어 '프로세스 재시작'을 재현한다.
 */
@RunWith(AndroidJUnit4::class)
class PersistenceSecurityTest {
    @get:Rule val tmp = TemporaryFolder()

    private suspend fun TestProcess.approveNew(title: String) {
        val m = repo.dao.getAllMissions().first { it.title == title }
        val r = repo.requestCompletion(m.id) as Outcome.Ok
        repo.approve(r.value.id)
    }

    private suspend fun seed(p: TestProcess) {
        p.settings.setPin("2468")
        p.repo.initialize("서준")
        p.settings.setOnboarded(true)
        p.approveNew("부모가 말하기 전에 숙제 시작")
        p.approveNew("숙제 혼자 끝까지 완료")
        p.approveNew("독서 20분 후 내용 설명하기")
        p.repo.addMoney(MoneyType.BASE, 5000, "")
        p.repo.addMoney(MoneyType.SAVE, 3000, "레고")
        p.repo.setGoal("레고", 40000)
        p.repo.addParentNote(0, "스스로 시작해서 멋졌어")
    }

    @Test fun t11_timerRestoredAfterAppKilled(): Unit = runBlocking {
        val clock = FakeClock()
        val (db, prefs) = TestProcess.newFiles(tmp.root)
        val p1 = TestProcess(clock, db, prefs)
        seed(p1)
        val s = (p1.repo.startSession(20) as Outcome.Ok).value
        clock.advanceMinutes(4)
        p1.repo.pauseSession()
        clock.advanceMinutes(3)
        p1.close() // 앱 강제 종료 (일시정지 상태)

        clock.advanceMinutes(10) // 종료된 동안에도 일시정지 유지
        val p2 = TestProcess(clock, db, prefs)
        val restored = p2.repo.dao.getActiveSession()!!
        assertEquals(s.id, restored.id)
        assertEquals(SessionStatus.PAUSED, restored.status)
        assertEquals(16 * 60_000L, TimerMath.remainingMs(restored, clock.now()))
        p2.repo.resumeSession()
        clock.advanceMinutes(6)
        p2.close() // 다시 종료 (진행 중 상태)

        clock.advanceMinutes(5) // 앱이 꺼진 동안 시간 흐름
        val p3 = TestProcess(clock, db, prefs)
        val running = p3.repo.dao.getActiveSession()!!
        assertEquals(SessionStatus.RUNNING, running.status)
        assertEquals("4+6+5=15분 사용, 5분 남음", 5 * 60_000L, TimerMath.remainingMs(running, clock.now()))
        p3.close()

        clock.advanceMinutes(30) // 앱이 꺼진 동안 시간이 끝남
        val p4 = TestProcess(clock, db, prefs)
        val fin = p4.repo.finalizeExpiredSessions().single()
        assertEquals(SessionStatus.FINISHED, fin.status)
        assertEquals("승인한 20분만 차감 (초과 시간 차감 없음)", 20, fin.usedMinutes)
        assertEquals(TimerMath.expectedEndAt(running), fin.endedAt)
        assertEquals(30 - 20, p4.repo.balance().available)
        p4.close()
    }

    @Test fun t12_t16_allDataSurvivesProcessRestart_reboot(): Unit = runBlocking {
        val clock = FakeClock()
        val (db, prefs) = TestProcess.newFiles(tmp.root)
        val p1 = TestProcess(clock, db, prefs)
        seed(p1)
        p1.repo.startSession(10); clock.advanceMinutes(10); p1.repo.finalizeExpiredSessions()
        p1.repo.saveWeekComment("이번 주 최고!")
        p1.repo.startNewWeek()
        p1.approveNew("책상 정리")
        val snapshot = p1.backup.export()
        p1.close()

        // 재부팅: 메모리 상태 없이 디스크에서 새로 연다
        clock.advanceDays(1)
        val p2 = TestProcess(clock, db, prefs)
        assertEquals("서준", p2.repo.dao.getProfile()!!.name)
        assertEquals(2, p2.repo.dao.getActiveWeek()!!.number)
        assertEquals(5, p2.repo.balance().earned)
        val w1 = p2.repo.dao.getWeeks().first { it.number == 1 }
        assertEquals(30, w1.closedEarned); assertEquals(10, w1.closedUsed); assertEquals("이번 주 최고!", w1.parentComment)
        val money = p2.repo.moneySummary().first()
        assertEquals(2000, money.cash); assertEquals(3000, money.savings); assertEquals("레고", money.goal?.name)
        assertEquals(1, p2.repo.dao.getAllNotes().size)
        assertTrue(p2.settings.current().onboarded)
        assertTrue(p2.settings.verifyPin("2468") is PinResult.Ok)
        // 재시작 전후 전체 데이터가 동일 (내보내기 결과 비교)
        val after = p2.backup.export()
        assertEquals(stripExportedAt(snapshot), stripExportedAt(after))
        p2.close()
    }

    private fun stripExportedAt(s: String) = s.replace(Regex("\"exportedAt\":\\d+,"), "")

    @Test fun t12b_bootReceiver_reschedulesTimerAlarms() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val app = ctx as LevelUpApp
        runBlocking {
            app.container.settings.setPin("1111")
            app.container.repo.initialize("테스트")
            val big = app.container.repo.dao.getAllMissions().first()
            app.container.repo.saveMission(big.copy(rewardMinutes = 60))
            val r = app.container.repo.requestCompletion(big.id) as Outcome.Ok
            app.container.repo.approve(r.value.id)
            app.container.repo.startSession(30)
        }
        val am = ctx.getSystemService(AlarmManager::class.java)
        assertTrue("재부팅 직후에는 알람이 없음", shadowOf(am).scheduledAlarms.isEmpty())
        ctx.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED).setClass(ctx, BootReceiver::class.java))
        // goAsync 작업 완료 대기
        val deadline = System.currentTimeMillis() + 10_000
        while (shadowOf(am).scheduledAlarms.size < 3 && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper(); Thread.sleep(50)
        }
        val alarms = shadowOf(am).scheduledAlarms
        assertEquals("5분 전, 1분 전, 종료 알람 3개 복원", 3, alarms.size)
        val actions = alarms.map { shadowOf(it.operation).savedIntent.action }.toSet()
        assertEquals(setOf(TimerController.TYPE_WARN5, TimerController.TYPE_WARN1, TimerController.TYPE_END), actions)
    }

    @Test fun t17_backupAndRestore_withIntegrityCheck(): Unit = runBlocking {
        val clock = FakeClock()
        val (db, prefs) = TestProcess.newFiles(tmp.root)
        val p = TestProcess(clock, db, prefs)
        seed(p)
        p.repo.startNewWeek()
        p.approveNew("책상 정리")
        val json = p.backup.export()
        assertTrue(json.contains("LEVEL_UP_KIDS_BACKUP"))
        assertFalse("백업 파일에 PIN 평문 없음", json.contains("\"2468\""))

        // 손상/변조된 파일은 거부하고 기존 데이터를 유지
        val tampered = json.replace("\"rewardMinutes\":10", "\"rewardMinutes\":99")
        val bad = p.backup.parseAndValidate(tampered)
        assertTrue(bad is Outcome.Err && bad.message.contains("체크섬"))
        assertTrue(p.backup.parseAndValidate("{ not json") is Outcome.Err)
        assertTrue(p.backup.parseAndValidate("{\"format\":\"OTHER\"}") is Outcome.Err)

        // 모든 데이터 삭제 후 복원
        p.repo.deleteAllData()
        assertEquals(null, p.repo.dao.getProfile())
        assertFalse(p.settings.hasPin())
        val ok = p.backup.parseAndValidate(json)
        assertTrue(ok is Outcome.Ok)
        val original = (ok as Outcome.Ok).value
        p.backup.restore(original)
        val restored = (p.backup.parseAndValidate(p.backup.export()) as Outcome.Ok).value
        assertEquals("복원 후 데이터가 백업과 동일", original.copy(audit = emptyList()), restored.copy(audit = emptyList()))
        assertEquals(original.audit, restored.audit.dropLast(1))
        assertEquals("백업 파일에서 데이터 복원", restored.audit.last().message)
        assertEquals("서준", p.repo.dao.getProfile()!!.name)
        assertEquals(2, p.repo.dao.getActiveWeek()!!.number)
        assertEquals(5, p.repo.balance().earned)
        assertTrue("PIN도 복원", p.settings.verifyPin("2468") is PinResult.Ok)

        // 참조 무결성 위반 검출
        val d = original
        assertNotNull(p.backup.validateIntegrity(d.copy(completions = d.completions + d.completions.first().copy(id = 9999, missionId = 424242))))
        assertNotNull(p.backup.validateIntegrity(d.copy(weeks = d.weeks.map { it.copy(status = kr.levelupkids.app.data.WeekStatus.ACTIVE) })))
        p.close()
    }

    @Test fun t18_pin_hashedNotPlaintext_wrongRejected_lockout(): Unit = runBlocking {
        val clock = FakeClock()
        val (_, prefs) = TestProcess.newFiles(tmp.root)
        val p = TestProcess(clock, null, prefs)
        p.settings.setPin("5791")
        val s = p.settings.current()
        assertTrue(s.pinHash.isNotEmpty())
        assertFalse(s.pinHash.contains("5791"))
        p.close()
        val raw = prefs.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse("DataStore 파일에 PIN 평문이 없음", raw.contains("5791"))

        val p2 = TestProcess(clock, null, prefs)
        assertTrue(p2.settings.verifyPin("5791") is PinResult.Ok)
        val w = p2.settings.verifyPin("0000")
        assertTrue(w is PinResult.Wrong && w.remainingAttempts == 4)
        repeat(3) { p2.settings.verifyPin("0000") }
        val locked = p2.settings.verifyPin("0000")
        assertTrue("5회 실패 시 잠금", locked is PinResult.Locked)
        assertTrue("잠금 중에는 올바른 PIN도 거부", p2.settings.verifyPin("5791") is PinResult.Locked)
        clock.advanceSeconds(31)
        assertTrue("잠금 해제 후 정상 동작", p2.settings.verifyPin("5791") is PinResult.Ok)
        assertFalse(p2.settings.isValidPinFormat("12a4"))
        assertFalse(p2.settings.isValidPinFormat("123"))
        p2.close()
    }
}
