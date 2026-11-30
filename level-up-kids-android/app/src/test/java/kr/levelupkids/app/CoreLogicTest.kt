package kr.levelupkids.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.levelupkids.app.data.CompletionStatus
import kr.levelupkids.app.data.LedgerType
import kr.levelupkids.app.data.Mission
import kr.levelupkids.app.data.MissionCategory
import kr.levelupkids.app.data.MoneyType
import kr.levelupkids.app.data.Outcome
import kr.levelupkids.app.data.Reason
import kr.levelupkids.app.data.RepeatPeriod
import kr.levelupkids.app.data.SessionStatus
import kr.levelupkids.app.data.WeekStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * 요구사항 13장 테스트 1~9, 13~15 및 핵심 비즈니스 규칙 검증.
 * 실제 Room(SQLite)과 DataStore 를 사용한다.
 */
@RunWith(AndroidJUnit4::class)
class CoreLogicTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var clock: FakeClock
    private lateinit var p: TestProcess
    private val repo get() = p.repo

    @Before fun setUp(): Unit = runBlocking {
        clock = FakeClock()
        p = TestProcess(clock, null, TestProcess.newFiles(tmp.root).second)
        p.settings.setPin("1234")
        repo.initialize("민준")
        p.settings.setOnboarded(true)
    }

    @After fun tearDown() = p.close()

    private suspend fun mission(title: String) = repo.dao.getAllMissions().first { it.title == title }
    private suspend fun addMission(reward: Int, period: RepeatPeriod = RepeatPeriod.DAILY, max: Int = 20): Long =
        (repo.saveMission(Mission(title = "테스트 $reward/$max/${period.name}/${System.nanoTime()}", category = MissionCategory.SPECIAL, rewardMinutes = reward, period = period, maxCount = max)) as Outcome.Ok).value

    private suspend fun requestAndApprove(missionId: Long): Outcome<*> {
        val r = repo.requestCompletion(missionId)
        if (r is Outcome.Err) return r
        return repo.approve((r as Outcome.Ok).value.id)
    }

    @Test fun t00_initialSetup_creates18DefaultMissionsAndWeek1(): Unit = runBlocking {
        val all = repo.dao.getAllMissions()
        assertEquals(18, all.size)
        assertFalse("혼자 잠들기는 기본 비활성화", mission("혼자 잠들기 도전").enabled)
        assertEquals(2, mission("분리수거 돕기").maxCount)
        assertEquals(RepeatPeriod.WEEKLY, mission("분리수거 돕기").period)
        val w = repo.dao.getActiveWeek()!!
        assertEquals(1, w.number)
        assertEquals(180, w.capMinutes)
        assertTrue(all.all { it.requiresApproval })
    }

    @Test fun t01_requestThenApprove_statusFlow(): Unit = runBlocking {
        val m = mission("부모가 말하기 전에 숙제 시작")
        val r = repo.requestCompletion(m.id) as Outcome.Ok
        assertEquals(CompletionStatus.PENDING, repo.dao.getCompletion(r.value.id)!!.status)
        assertEquals("요청만으로는 적립되지 않음", 0, repo.balance().earned)
        val a = repo.approve(r.value.id)
        assertTrue(a is Outcome.Ok)
        val c = repo.dao.getCompletion(r.value.id)!!
        assertEquals(CompletionStatus.APPROVED, c.status)
        assertNotNull("승인 일시 기록", c.decidedAt)
        assertEquals(10, c.creditedMinutes)
    }

    @Test fun t01b_reject_keepsRecord_noCredit(): Unit = runBlocking {
        val m = mission("책상 정리")
        val r = repo.requestCompletion(m.id) as Outcome.Ok
        repo.reject(r.value.id, "책상 위에 아직 물건이 있어요")
        val c = repo.dao.getCompletion(r.value.id)!!
        assertEquals(CompletionStatus.REJECTED, c.status)
        assertEquals(0, repo.balance().earned)
        // 반려 후 다시 요청 가능
        assertTrue(repo.requestCompletion(m.id) is Outcome.Ok)
    }

    @Test fun t02_approvalCreditsMinutes_andLedger(): Unit = runBlocking {
        requestAndApprove(mission("부모가 말하기 전에 숙제 시작").id)
        requestAndApprove(mission("책상 정리").id)
        val b = repo.balance()
        assertEquals(15, b.earned)
        assertEquals(15, b.available)
        val ledger = repo.dao.getAllLedger()
        assertEquals(2, ledger.count { it.type == LedgerType.EARN })
        assertEquals(15, ledger.sumOf { it.minutes })
    }

    @Test fun t03_duplicateApproval_isBlocked(): Unit = runBlocking {
        val r = repo.requestCompletion(mission("책상 정리").id) as Outcome.Ok
        assertTrue(repo.approve(r.value.id) is Outcome.Ok)
        val second = repo.approve(r.value.id)
        assertTrue(second is Outcome.Err && second.reason == Reason.ALREADY_DECIDED)
        assertEquals(5, repo.balance().earned)
        assertEquals(1, repo.dao.getAllLedger().size)
    }

    @Test fun t04_dailyLimit_onePerDay_resetsNextDay(): Unit = runBlocking {
        val m = mission("자기 방 정리")
        assertTrue(requestAndApprove(m.id) is Outcome.Ok)
        val again = repo.requestCompletion(m.id)
        assertTrue(again is Outcome.Err && again.reason == Reason.LIMIT_REACHED)
        // 승인 대기 중에도 중복 요청 불가
        val m2 = mission("책상 정리")
        assertTrue(repo.requestCompletion(m2.id) is Outcome.Ok)
        assertTrue((repo.requestCompletion(m2.id) as Outcome.Err).reason == Reason.LIMIT_REACHED)
        clock.advanceDays(1)
        assertTrue("다음 날은 다시 가능", requestAndApprove(m.id) is Outcome.Ok)
        assertEquals(10 + 0, repo.balance().earned) // 책상 정리는 아직 대기
    }

    @Test fun t05_weeklyLimit_twicePerWeek(): Unit = runBlocking {
        val m = mission("분리수거 돕기")
        assertTrue(requestAndApprove(m.id) is Outcome.Ok)
        clock.advanceDays(1)
        assertTrue(requestAndApprove(m.id) is Outcome.Ok)
        clock.advanceDays(1)
        val third = repo.requestCompletion(m.id)
        assertTrue(third is Outcome.Err && third.reason == Reason.LIMIT_REACHED)
        assertEquals(20, repo.balance().earned)
    }

    @Test fun t06_weeklyCap_180(): Unit = runBlocking {
        val big = addMission(50, max = 20)
        repeat(4) { requestAndApprove(big) } // 200분 시도
        val b = repo.balance()
        assertEquals(200, b.rawEarned)
        assertEquals(180, b.earned)
        assertEquals(180, b.available)
        assertTrue(b.capReached)
    }

    @Test fun t07_overCap_completionStillRecorded(): Unit = runBlocking {
        val big = addMission(90, max = 20)
        requestAndApprove(big); requestAndApprove(big) // 180 도달
        val r = requestAndApprove(mission("책상 정리").id) as Outcome.Ok<*>
        val all = repo.dao.getCompletions(repo.dao.getActiveWeek()!!.id)
        val desk = all.first { it.missionTitle == "책상 정리" }
        assertEquals("성취 기록은 승인 완료로 남음", CompletionStatus.APPROVED, desk.status)
        assertEquals("한도 초과분은 적립 0", 0, desk.creditedMinutes)
        assertTrue(r.message.contains("성취 기록"))
        assertTrue(repo.dao.getAllLedger().any { it.type == LedgerType.EARN_CAPPED && it.completionId == desk.id })
        assertEquals(180, repo.balance().earned)
    }

    @Test fun t07b_partialCredit_atCapBoundary(): Unit = runBlocking {
        val m170 = addMission(170)
        requestAndApprove(m170)
        val r = requestAndApprove(mission("부모가 말하기 전에 숙제 시작").id)
        assertTrue(r is Outcome.Ok)
        val c = repo.dao.getAllCompletions().last()
        assertEquals(10, c.rewardMinutes)
        assertEquals("한도까지 남은 10분만 적립", 10, c.creditedMinutes)
        assertEquals(180, repo.balance().earned)
    }

    @Test fun t08_use10Minutes_deductsBalance(): Unit = runBlocking {
        val m = addMission(30)
        requestAndApprove(m)
        val s = (repo.startSession(10) as Outcome.Ok).value
        assertEquals("진행 중에는 승인 시간만큼 예약", 20, repo.balance().available)
        clock.advanceMinutes(10)
        val done = repo.finalizeExpiredSessions()
        assertEquals(1, done.size)
        val fin = repo.dao.getSession(s.id)!!
        assertEquals(SessionStatus.FINISHED, fin.status)
        assertEquals(10, fin.usedMinutes)
        val b = repo.balance()
        assertEquals(10, b.used)
        assertEquals(20, b.available)
        assertTrue(repo.dao.getAllLedger().any { it.type == LedgerType.USE && it.minutes == -10 })
    }

    @Test fun t08b_finishEarly_onlyActualTimeDeducted(): Unit = runBlocking {
        requestAndApprove(addMission(30))
        repo.startSession(30)
        clock.advanceMinutes(12); clock.advanceSeconds(10)
        val fin = (repo.finishSession() as Outcome.Ok).value
        assertEquals(12, fin.usedMinutes)
        assertEquals(18, repo.balance().available)
    }

    @Test fun t09_insufficientBalance_blocksStart(): Unit = runBlocking {
        requestAndApprove(mission("책상 정리").id) // 5분
        val r = repo.startSession(10)
        assertTrue(r is Outcome.Err && r.reason == Reason.INSUFFICIENT_BALANCE)
        assertNull(repo.dao.getActiveSession())
        val zero = repo.startSession(1)
        assertTrue(zero is Outcome.Ok)
        // 이미 진행 중이면 두 번째 시작 불가
        assertTrue((repo.startSession(1) as Outcome.Err).reason == Reason.SESSION_ACTIVE)
    }

    @Test fun t09b_availableNeverNegative_afterCancelAfterUse(): Unit = runBlocking {
        val r = repo.requestCompletion(mission("부모가 말하기 전에 숙제 시작").id) as Outcome.Ok
        repo.approve(r.value.id)
        repo.startSession(10); clock.advanceMinutes(10); repo.finalizeExpiredSessions()
        assertTrue(repo.cancelApproval(r.value.id, "숙제를 다 하지 않았음") is Outcome.Ok)
        val b = repo.balance()
        assertEquals(0, b.earned)
        assertEquals(10, b.used)
        assertEquals("잔액은 음수가 되지 않음", 0, b.available)
        val c = repo.dao.getCompletion(r.value.id)!!
        assertEquals(CompletionStatus.CANCELLED, c.status)
        assertEquals("숙제를 다 하지 않았음", c.cancelReason)
        assertTrue(repo.dao.getAllLedger().any { it.type == LedgerType.CANCEL && it.minutes == -10 })
        // 취소 사유 없으면 거부
        val r2 = repo.requestCompletion(mission("책상 정리").id) as Outcome.Ok
        repo.approve(r2.value.id)
        assertTrue((repo.cancelApproval(r2.value.id, " ") as Outcome.Err).reason == Reason.INVALID)
    }

    @Test fun t10_timer_pauseResume_excludesPausedTime(): Unit = runBlocking {
        requestAndApprove(addMission(60))
        repo.startSession(20)
        clock.advanceMinutes(5)
        repo.pauseSession()
        clock.advanceMinutes(30) // 일시정지 30분 - 차감 안 됨
        assertTrue("일시정지 중에는 만료되지 않음", repo.finalizeExpiredSessions().isEmpty())
        repo.resumeSession()
        clock.advanceMinutes(7)
        val s = repo.dao.getActiveSession()!!
        assertEquals(30 * 60_000L, s.totalPausedMs)
        assertEquals(8 * 60_000L, kr.levelupkids.app.domain.TimerMath.remainingMs(s, clock.now()))
        val fin = (repo.finishSession() as Outcome.Ok).value
        assertEquals(12, fin.usedMinutes)
        assertEquals(48, repo.balance().available)
    }

    @Test fun t13_settlement_thenManualReset(): Unit = runBlocking {
        val hw = mission("부모가 말하기 전에 숙제 시작")
        requestAndApprove(hw.id)
        requestAndApprove(mission("분리수거 돕기").id)
        repo.startSession(5); clock.advanceMinutes(5); repo.finalizeExpiredSessions()
        // 날짜가 월요일로 바뀌어도 자동 리셋 없음
        clock.advanceDays(8)
        val w1 = repo.dao.getActiveWeek()!!
        assertEquals(1, w1.number)
        assertEquals(20, repo.balance().earned)

        val rep = repo.settlement()
        assertEquals(20, rep.balance.earned)
        assertEquals(5, rep.balance.used)
        assertEquals(15, rep.unused)
        assertEquals(2, rep.completed)
        assertTrue(rep.lowMissions.isNotEmpty())
        repo.saveWeekComment("숙제를 스스로 시작한 점이 멋졌어!")

        val r = repo.startNewWeek()
        assertTrue(r is Outcome.Ok)
        val w2 = repo.dao.getActiveWeek()!!
        assertEquals(2, w2.number)
        val b = repo.balance()
        assertEquals(0, b.earned); assertEquals(0, b.used); assertEquals(0, b.available)
        // 미션 완료 상태와 주간 반복 횟수 초기화
        val dash = repo.dashboard().first()
        assertTrue(dash.missions.all { it.usedInPeriod == 0 })
        assertTrue("주간 미션 다시 가능", requestAndApprove(mission("분리수거 돕기").id) is Outcome.Ok)
        assertTrue("오늘 일일 미션 다시 가능", requestAndApprove(hw.id) is Outcome.Ok)
    }

    @Test fun t13b_resetBlockedWhileTimerRunning_andPendingExpires(): Unit = runBlocking {
        requestAndApprove(addMission(30))
        val pending = repo.requestCompletion(mission("책상 정리").id) as Outcome.Ok
        repo.startSession(10)
        assertTrue((repo.startNewWeek() as Outcome.Err).reason == Reason.SESSION_ACTIVE)
        repo.finishSession()
        assertTrue(repo.startNewWeek() is Outcome.Ok)
        assertEquals(CompletionStatus.EXPIRED, repo.dao.getCompletion(pending.value.id)!!.status)
    }

    @Test fun t14_reset_preservesPastRecords(): Unit = runBlocking {
        requestAndApprove(mission("책상 정리").id)
        repo.startSession(5); clock.advanceMinutes(5); repo.finalizeExpiredSessions()
        repo.saveWeekComment("잘했어")
        val beforeCompletions = repo.dao.getAllCompletions().size
        val beforeSessions = repo.dao.getAllSessions().size
        val beforeLedger = repo.dao.getAllLedger().size
        repo.startNewWeek()
        assertEquals(beforeCompletions, repo.dao.getAllCompletions().size)
        assertEquals(beforeSessions, repo.dao.getAllSessions().size)
        assertTrue(repo.dao.getAllLedger().size >= beforeLedger)
        val w1 = repo.dao.getWeeks().first { it.number == 1 }
        assertEquals(WeekStatus.CLOSED, w1.status)
        assertEquals(5, w1.closedEarned); assertEquals(5, w1.closedUsed); assertEquals(1, w1.closedCompleted); assertEquals(0, w1.closedUnused)
        assertEquals("잘했어", w1.parentComment)
        assertEquals(18, repo.dao.getAllMissions().size)
        assertTrue(p.settings.hasPin())
        assertEquals("민준", repo.dao.getProfile()!!.name)
        val g = repo.growth().first()!!
        assertEquals(2, g.weekIndex)
        assertEquals(2, g.weeks.size)
    }

    @Test fun t15_reset_keepsAllowance(): Unit = runBlocking {
        repo.addMoney(MoneyType.BASE, 5000, "")
        repo.addMoney(MoneyType.SPEND, 1200, "과자")
        repo.addMoney(MoneyType.SAVE, 2000, "레고")
        val before = repo.moneySummary().first()
        assertEquals(1800, before.cash); assertEquals(2000, before.savings)
        repo.startNewWeek()
        val after = repo.moneySummary().first()
        assertEquals(1800, after.cash); assertEquals(2000, after.savings)
        assertEquals(3, after.transactions.size)
    }

    @Test fun t15b_allowanceRules_capsGoalWalletVoid(): Unit = runBlocking {
        assertTrue(repo.addMoney(MoneyType.BASE, 5000, "") is Outcome.Ok)
        assertTrue(repo.addMoney(MoneyType.BONUS, 3000, "") is Outcome.Ok)
        assertTrue("추가 보상 3,000원 초과 차단", (repo.addMoney(MoneyType.BONUS, 1, "") as Outcome.Err).reason == Reason.OVER_ALLOWANCE_CAP)
        assertTrue("총액 8,000원 초과 차단", (repo.addMoney(MoneyType.BASE, 1, "") as Outcome.Err).reason == Reason.OVER_ALLOWANCE_CAP)
        assertTrue("보유 현금 초과 소비 차단", (repo.addMoney(MoneyType.SPEND, 9000, "") as Outcome.Err).reason == Reason.INSUFFICIENT_BALANCE)
        repo.setGoal("레고", 40_000)
        repo.addMoney(MoneyType.SAVE, 6000, "")
        val s = repo.moneySummary().first()
        assertEquals(2000, s.cash); assertEquals(6000, s.savings)
        assertEquals("15.0%", s.goalPercentText)
        // 지갑 대조: 실제 1,500원 → -500 조정
        assertEquals(-500L, (repo.reconcileWallet(1500, "") as Outcome.Ok).value)
        assertEquals(1500, repo.moneySummary().first().cash)
        // 저축 기록 취소 시 현금 복원, 기록은 남음
        val saveTx = repo.dao.getAllMoney().first { it.type == MoneyType.SAVE }
        assertTrue(repo.voidMoney(saveTx.id, "잘못 입력") is Outcome.Ok)
        val s2 = repo.moneySummary().first()
        assertEquals(7500, s2.cash); assertEquals(0, s2.savings)
        assertTrue(repo.dao.getMoney(saveTx.id)!!.voided)
        // 레고 예시: 40,000 목표 / 15,000 저축 = 37.5%
        repo.setGoal("레고", 40_000)
        val goalOnly = repo.summarize(listOf(kr.levelupkids.app.data.MoneyTx(type = MoneyType.SAVE, amount = 15_000, createdAt = 0, dayEpoch = 0)), repo.dao.getAllGoals().last())
        assertEquals("37.5%", goalOnly.goalPercentText)
    }

    @Test fun t16_carryOver_optional(): Unit = runBlocking {
        requestAndApprove(addMission(40))
        repo.startNewWeek()
        assertEquals("기본은 이월 없음", 0, repo.balance().available)
        repo.setCarryOver(true)
        requestAndApprove(addMission(25))
        repo.startNewWeek()
        val b = repo.balance()
        assertEquals(25, b.carryIn)
        assertEquals(25, b.available)
        assertTrue(repo.dao.getAllLedger().any { it.type == LedgerType.CARRY_IN && it.minutes == 25 })
    }

    @Test fun t17_missionManagement_editAndArchive(): Unit = runBlocking {
        val m = mission("책상 정리")
        repo.saveMission(m.copy(rewardMinutes = 7, maxCount = 2, title = "책상 깔끔하게 정리"))
        assertTrue(requestAndApprove(m.id) is Outcome.Ok)
        assertTrue(requestAndApprove(m.id) is Outcome.Ok)
        assertEquals(14, repo.balance().earned)
        // 완료 기록이 있으면 삭제 대신 보관
        repo.deleteMission(m.id)
        val archived = repo.dao.getMission(m.id)!!
        assertTrue(archived.archived)
        assertEquals(2, repo.dao.getAllCompletions().count { it.missionId == m.id })
        // 검증
        assertTrue(repo.saveMission(m.copy(id = 0, title = "")) is Outcome.Err)
        assertTrue(repo.dao.getAllAudit().any { it.message.contains("적립 5→7분") })
    }
}
