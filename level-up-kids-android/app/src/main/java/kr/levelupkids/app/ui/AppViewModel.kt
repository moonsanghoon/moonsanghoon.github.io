package kr.levelupkids.app.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.levelupkids.app.LevelUpApp
import kr.levelupkids.app.data.AppSettings
import kr.levelupkids.app.data.Dashboard
import kr.levelupkids.app.data.GrowthState
import kr.levelupkids.app.data.Mission
import kr.levelupkids.app.data.MoneySummary
import kr.levelupkids.app.data.MoneyType
import kr.levelupkids.app.data.Outcome
import kr.levelupkids.app.data.PinResult
import kr.levelupkids.app.data.SettlementReport
import kr.levelupkids.app.data.ThemeMode
import kr.levelupkids.app.data.Week

enum class AppPhase { LOADING, ONBOARDING, READY }

class AppViewModel(private val app: LevelUpApp) : ViewModel() {
    private val c = app.container
    private val repo = c.repo
    private val settingsRepo = c.settings

    private val _phase = MutableStateFlow(AppPhase.LOADING)
    val phase: StateFlow<AppPhase> = _phase.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val dashboard: StateFlow<Dashboard?> = repo.dashboard().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val money: StateFlow<MoneySummary?> = repo.moneySummary().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val growth: StateFlow<GrowthState?> = repo.growth().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val pending = repo.pending.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val audit = repo.auditLog.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val ledger = repo.ledger.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allMissions = repo.allMissions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val weeks = repo.dao.observeWeeks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 부모 모드 잠금 해제 여부. 앱이 일정 시간 백그라운드에 있으면 자동으로 잠긴다. */
    private val _parentUnlocked = MutableStateFlow(false)
    val parentUnlocked: StateFlow<Boolean> = _parentUnlocked.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val _celebrate = MutableStateFlow(0)
    val celebrate: StateFlow<Int> = _celebrate.asStateFlow()

    private var backgroundAt = 0L

    init {
        viewModelScope.launch { refreshPhase() }
    }

    private suspend fun refreshPhase() {
        val s = settingsRepo.current()
        if (!s.onboarded || s.pinHash.isEmpty()) {
            _phase.value = AppPhase.ONBOARDING
            return
        }
        if (!repo.isInitialized()) repo.initialize("우리 아이")
        c.timer.restore()
        _phase.value = AppPhase.READY
    }

    fun onAppForeground() {
        if (backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > AUTO_LOCK_MS) _parentUnlocked.value = false
        backgroundAt = 0
        viewModelScope.launch { if (_phase.value == AppPhase.READY) c.timer.restore() }
    }

    fun onAppBackground() { backgroundAt = System.currentTimeMillis() }

    private fun toast(m: String) { if (m.isNotBlank()) _messages.tryEmit(m) }

    private fun <T> Outcome<T>.report(celebrate: Boolean = false): Boolean = when (this) {
        is Outcome.Ok -> { toast(message); if (celebrate) _celebrate.value++; true }
        is Outcome.Err -> { toast(message); false }
    }

    // ----- 온보딩 -----
    fun completeOnboarding(name: String, pin: String) = viewModelScope.launch {
        settingsRepo.setPin(pin)
        repo.initialize(name)
        settingsRepo.setOnboarded(true)
        refreshPhase()
    }

    // ----- PIN / 부모 모드 -----
    suspend fun verifyPin(pin: String): PinResult = withContext(Dispatchers.Default) { settingsRepo.verifyPin(pin) }
    fun unlockParent() { _parentUnlocked.value = true }
    fun lockParent() { _parentUnlocked.value = false }

    fun changePin(newPin: String) = viewModelScope.launch {
        if (!settingsRepo.isValidPinFormat(newPin)) { toast("PIN은 숫자 4~6자리여야 해요."); return@launch }
        settingsRepo.setPin(newPin)
        repo.logAudit("보안", "부모 PIN 변경")
        toast("PIN을 변경했어요.")
    }

    // ----- 미션 -----
    fun requestMission(id: Long) = viewModelScope.launch { repo.requestCompletion(id).report(celebrate = true) }
    fun approve(id: Long) = viewModelScope.launch { repo.approve(id).report(celebrate = true) }
    fun reject(id: Long, reason: String) = viewModelScope.launch { repo.reject(id, reason).report() }
    fun cancelApproval(id: Long, reason: String) = viewModelScope.launch { repo.cancelApproval(id, reason).report() }
    fun saveMission(m: Mission, onDone: () -> Unit = {}) = viewModelScope.launch { if (repo.saveMission(m).report()) onDone() }
    fun deleteMission(id: Long, onDone: () -> Unit = {}) = viewModelScope.launch { if (repo.deleteMission(id).report()) onDone() }
    fun toggleMission(m: Mission) = viewModelScope.launch { repo.saveMission(m.copy(enabled = !m.enabled)).report() }
    suspend fun getMission(id: Long) = repo.dao.getMission(id)

    // ----- 게임 시간 -----
    fun startGame(minutes: Int) = viewModelScope.launch { c.timer.start(minutes).report() }
    fun pauseGame() = viewModelScope.launch { c.timer.pause().report() }
    fun resumeGame() = viewModelScope.launch { c.timer.resume().report() }
    fun finishGame() = viewModelScope.launch { c.timer.finish().report() }
    fun tickExpired() = viewModelScope.launch {
        if (repo.finalizeExpiredSessions().isNotEmpty()) { c.timer.restore(); toast("⏰ 게임 시간이 끝났어요!") }
    }

    // ----- 주간 정산 -----
    suspend fun settlement(): SettlementReport = repo.settlement()
    fun saveWeekComment(text: String) = viewModelScope.launch { repo.saveWeekComment(text); toast("코멘트를 저장했어요.") }
    fun startNewWeek(onDone: (Week) -> Unit) = viewModelScope.launch {
        val r = repo.startNewWeek()
        if (r.report(celebrate = true) && r is Outcome.Ok) onDone(r.value)
    }

    // ----- 용돈 -----
    fun addMoney(type: MoneyType, amount: Long, memo: String) = viewModelScope.launch { repo.addMoney(type, amount, memo).report() }
    fun reconcileWallet(actual: Long) = viewModelScope.launch { repo.reconcileWallet(actual, "").report() }
    fun voidMoney(id: Long, reason: String) = viewModelScope.launch { repo.voidMoney(id, reason).report() }
    fun setGoal(name: String, target: Long) = viewModelScope.launch { repo.setGoal(name, target).report() }

    // ----- 성장 -----
    fun addNote(stage: Int, msg: String) = viewModelScope.launch { repo.addParentNote(stage, msg).report() }
    fun deleteNote(id: Long) = viewModelScope.launch { repo.deleteParentNote(id) }
    fun startNewProject() = viewModelScope.launch { repo.startNewProject("12주 자립 성장 프로젝트").report(celebrate = true) }

    // ----- 설정 -----
    fun setTheme(m: ThemeMode) = viewModelScope.launch { settingsRepo.setTheme(m) }
    fun setCarryOver(v: Boolean) = viewModelScope.launch { repo.setCarryOver(v) }
    fun setWeeklyCap(v: Int) = viewModelScope.launch { repo.updateWeeklyCap(v); toast("주간 최대 적립 시간을 ${v}분으로 바꿨어요.") }
    fun setAllowance(base: Long, bonus: Long, cap: Long) = viewModelScope.launch {
        settingsRepo.setAllowance(base, bonus, cap)
        repo.logAudit("설정", "용돈 설정 변경: 기본 $base / 추가 최대 $bonus / 주간 상한 $cap")
        toast("용돈 설정을 저장했어요.")
    }
    fun updateProfile(name: String, avatar: String) = viewModelScope.launch { repo.updateProfile(name, avatar); toast("프로필을 저장했어요.") }

    // ----- 백업 / 복원 / 삭제 -----
    fun exportBackup(uri: Uri) = viewModelScope.launch {
        val r = runCatching {
            val text = c.backup.export()
            withContext(Dispatchers.IO) {
                app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            }
            repo.logAudit("백업", "JSON 백업 파일 내보내기")
        }
        toast(if (r.isSuccess) "백업 파일을 저장했어요." else "백업 저장 실패: ${r.exceptionOrNull()?.message}")
    }

    fun importBackup(uri: Uri) = viewModelScope.launch {
        val text = runCatching {
            withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            }
        }.getOrElse { toast("파일을 읽을 수 없어요: ${it.message}"); return@launch }
        when (val r = c.backup.parseAndValidate(text)) {
            is Outcome.Err -> toast("복원 실패 - ${r.message}")
            is Outcome.Ok -> {
                c.backup.restore(r.value)
                c.timer.restore()
                toast("복원을 완료했어요. (무결성 검사 통과)")
            }
        }
    }

    fun deleteAllData() = viewModelScope.launch {
        c.timer.cancelAlarms(); c.timer.cancelOngoing()
        repo.deleteAllData()
        _parentUnlocked.value = false
        _phase.value = AppPhase.ONBOARDING
    }

    companion object {
        const val AUTO_LOCK_MS = 3 * 60_000L
        fun factory(app: LevelUpApp): ViewModelProvider.Factory = viewModelFactory { initializer { AppViewModel(app) } }
    }
}
