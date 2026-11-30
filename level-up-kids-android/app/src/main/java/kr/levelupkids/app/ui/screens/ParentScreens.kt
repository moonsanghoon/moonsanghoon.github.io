package kr.levelupkids.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.levelupkids.app.data.CompletionStatus
import kr.levelupkids.app.data.Mission
import kr.levelupkids.app.data.MissionCategory
import kr.levelupkids.app.data.RepeatPeriod
import kr.levelupkids.app.data.SettlementReport
import kr.levelupkids.app.data.ThemeMode
import kr.levelupkids.app.domain.DefaultMissions
import kr.levelupkids.app.ui.AppViewModel
import kr.levelupkids.app.ui.components.BigButton
import kr.levelupkids.app.ui.components.ConfirmDialog
import kr.levelupkids.app.ui.components.EmptyNote
import kr.levelupkids.app.ui.components.InputDialog
import kr.levelupkids.app.ui.components.Pill
import kr.levelupkids.app.ui.components.PinDialog
import kr.levelupkids.app.ui.components.SectionCard
import kr.levelupkids.app.ui.components.StatTile
import kr.levelupkids.app.ui.components.VSpace
import java.time.LocalDate

@Composable
fun ParentLockedScreen(onUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🔒", fontSize = 48.sp)
        Text("부모 모드가 잠겨 있어요", style = MaterialTheme.typography.titleLarge)
        VSpace(16.dp)
        BigButton("PIN 입력", onUnlock)
    }
}

// ===========================================================================
// 부모 모드 홈
// ===========================================================================

@Composable
fun ParentHomeScreen(vm: AppViewModel, onNavigate: (String) -> Unit) {
    val pending by vm.pending.collectAsStateWithLifecycle()
    val d by vm.dashboard.collectAsStateWithLifecycle()
    val menus = listOf(
        Triple("parent/approvals", "✅ 미션 승인", "승인 대기 ${pending.size}건 · 승인 취소"),
        Triple("parent/settlement", "📋 이번 주 정산", "정산 확인 후 새로운 주 시작"),
        Triple("parent/missions", "🗂 미션 관리", "추가 · 수정 · 활성화 · 보관"),
        Triple("parent/settings", "⚙️ 부모 설정", "한도 · 이월 · 용돈 · PIN · 테마"),
        Triple("parent/backup", "💾 백업 및 복원", "JSON 파일로 내보내기/불러오기"),
        Triple("parent/history", "🧾 변경 이력", "적립 · 사용 · 취소 · 설정 기록"),
    )
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        d?.let { dash ->
            item {
                SectionCard(title = "${dash.week.number}주차 현황") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("적립", "${dash.balance.earned}분", Modifier.weight(1f))
                        StatTile("사용", "${dash.balance.used}분", Modifier.weight(1f))
                        StatTile("잔액", "${dash.balance.available}분", Modifier.weight(1f))
                    }
                }
            }
        }
        items(menus) { (route, title, sub) ->
            SectionCard(modifier = Modifier.clickable { onNavigate(route) }.testTag("menu_$route")) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Text("용돈 지급과 칭찬 메시지는 '용돈', '성장기록' 탭에서 부모 모드로 이용할 수 있어요. 앱을 3분 이상 벗어나면 부모 모드가 자동으로 잠겨요.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ===========================================================================
// 승인 대기 / 승인 취소
// ===========================================================================

@Composable
fun ApprovalsScreen(vm: AppViewModel) {
    val pending by vm.pending.collectAsStateWithLifecycle()
    val d by vm.dashboard.collectAsStateWithLifecycle()
    var rejectId by remember { mutableStateOf<Long?>(null) }
    var cancelPinId by remember { mutableStateOf<Long?>(null) }
    var cancelReasonId by remember { mutableStateOf<Long?>(null) }
    val approved = d?.weekCompletions.orEmpty().filter { it.status == CompletionStatus.APPROVED }
    val others = d?.weekCompletions.orEmpty().filter { it.status in listOf(CompletionStatus.REJECTED, CompletionStatus.CANCELLED) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item { Text("승인 대기 (${pending.size})", style = MaterialTheme.typography.titleLarge) }
        if (pending.isEmpty()) item { EmptyNote("승인을 기다리는 미션이 없어요.") }
        items(pending, key = { "p${it.id}" }) { c ->
            SectionCard(modifier = Modifier.testTag("pending_${c.id}")) {
                Text(c.missionTitle, style = MaterialTheme.typography.titleMedium)
                Text("요청 ${fmtTime(c.requestedAt)} · ${LocalDate.ofEpochDay(c.dayEpoch)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                VSpace(10.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { vm.approve(c.id) }, modifier = Modifier.weight(1f).height(52.dp).testTag("approve_${c.id}")) { Text("승인") }
                    OutlinedButton(onClick = { rejectId = c.id }, modifier = Modifier.weight(1f).height(52.dp)) { Text("반려") }
                }
            }
        }
        item { HorizontalDivider(); VSpace(4.dp); Text("이번 주 승인 완료 (${approved.size})", style = MaterialTheme.typography.titleMedium) }
        if (approved.isEmpty()) item { EmptyNote("아직 승인된 미션이 없어요.") }
        items(approved, key = { "a${it.id}" }) { c ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.missionTitle, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "승인 ${c.decidedAt?.let(::fmtTime) ?: ""} · 적립 ${c.creditedMinutes}분" + if (c.creditedMinutes < c.rewardMinutes) " (한도 초과: 성취만 기록)" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { cancelPinId = c.id }) { Text("승인 취소", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        if (others.isNotEmpty()) {
            item { Text("반려 / 취소 기록", style = MaterialTheme.typography.titleMedium) }
            items(others, key = { "o${it.id}" }) { c ->
                SectionCard {
                    Text("${c.missionTitle} · ${c.status.label}", style = MaterialTheme.typography.titleSmall)
                    Text((c.rejectReason ?: c.cancelReason)?.let { "사유: $it" } ?: "", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    rejectId?.let { id ->
        InputDialog(title = "반려", label = "반려 사유 (아이에게 보여요)", requireNonBlank = false,
            description = "다음에 어떻게 하면 되는지 짧게 알려 주세요.",
            onDismiss = { rejectId = null }, onConfirm = { r, _ -> vm.reject(id, r); rejectId = null })
    }
    cancelPinId?.let { id ->
        PinDialog(title = "승인 취소 확인", subtitle = "승인을 취소하려면 PIN을 다시 입력해 주세요", verify = vm::verifyPin,
            onDismiss = { cancelPinId = null }, onSuccess = { cancelPinId = null; cancelReasonId = id })
    }
    cancelReasonId?.let { id ->
        InputDialog(title = "승인 취소 사유", label = "취소 사유 (필수)", description = "취소 기록은 변경 이력에 영구 보존됩니다.",
            onDismiss = { cancelReasonId = null }, onConfirm = { r, _ -> vm.cancelApproval(id, r); cancelReasonId = null })
    }
}

// ===========================================================================
// 주간 정산 + 수동 리셋
// ===========================================================================

@Composable
fun SettlementScreen(vm: AppViewModel, onDone: () -> Unit) {
    val d by vm.dashboard.collectAsStateWithLifecycle()
    var report by remember { mutableStateOf<SettlementReport?>(null) }
    var comment by rememberSaveable { mutableStateOf<String?>(null) }
    var step by remember { mutableIntStateOf(0) } // 0 없음, 1 확인문구, 2 PIN, 3 최종확인
    LaunchedEffect(d) { report = vm.settlement() }
    val r = report ?: return
    if (comment == null) comment = r.week.parentComment

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize().testTag("settlement")) {
        item {
            SectionCard(title = "📋 ${r.week.number}주차 정산 (${r.days}일째)") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("총 적립", "${r.balance.earned}분", Modifier.weight(1f))
                    StatTile("총 사용", "${r.balance.used}분", Modifier.weight(1f))
                    StatTile("미사용", "${r.unused}분", Modifier.weight(1f))
                }
                VSpace(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("완료 미션", "${r.completed}개", Modifier.weight(1f))
                    StatTile("승인 대기", "${r.pending}개", Modifier.weight(1f))
                    StatTile("한도 초과 성취", "${r.cappedCount}개", Modifier.weight(1f))
                }
                if (r.balance.rawEarned > r.balance.earned) {
                    VSpace(6.dp)
                    Text("미션 보상 합계 ${r.balance.rawEarned}분 중 주간 최대 ${r.balance.cap}분까지 적립되었습니다.", style = MaterialTheme.typography.bodySmall)
                }
                if (r.balance.carryIn > 0) Text("지난주 이월 ${r.balance.carryIn}분 포함", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            SectionCard(title = "🏅 가장 자주 성공한 미션") {
                if (r.topMissions.isEmpty()) EmptyNote("아직 없어요.")
                r.topMissions.forEach { (t, n) -> Text("• $t - ${n}회", style = MaterialTheme.typography.bodyLarge) }
            }
        }
        item {
            SectionCard(title = "🌱 성공률이 낮은 미션") {
                if (r.lowMissions.isEmpty()) EmptyNote("모든 미션의 성공률이 50% 이상이에요.")
                r.lowMissions.forEach { m -> Text("• ${m.title} - ${m.approved}/${m.possible} (${(m.rate * 100).toInt()}%)", style = MaterialTheme.typography.bodyLarge) }
                VSpace(4.dp)
                Text("성공률이 낮은 미션은 난이도나 시간을 조정하거나, 단계적 도전으로 바꿔 보세요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            SectionCard(title = "📈 지난주 대비") {
                val p = r.previous
                if (p == null) EmptyNote("비교할 지난주 기록이 없어요.")
                else {
                    Text("적립: 지난주 ${p.closedEarned ?: 0}분 → 이번 주 ${r.balance.earned}분 (${signed(r.diffEarned)}분)", style = MaterialTheme.typography.bodyLarge)
                    Text("완료 미션: 지난주 ${p.closedCompleted ?: 0}개 → 이번 주 ${r.completed}개 (${signed(r.diffCompleted)}개)", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item {
            SectionCard(title = "💬 주간 부모 코멘트") {
                OutlinedTextField(comment ?: "", { comment = it.take(500) }, label = { Text("이번 주 아이에게 해 주고 싶은 말") },
                    modifier = Modifier.fillMaxWidth().testTag("weekComment"), minLines = 3)
                VSpace(8.dp)
                OutlinedButton(onClick = { vm.saveWeekComment(comment ?: "") }, modifier = Modifier.fillMaxWidth()) { Text("코멘트 저장") }
            }
        }
        item {
            if (r.pending > 0) Text("⚠️ 승인 대기 ${r.pending}건은 새 주를 시작하면 '만료'로 보관돼요. 먼저 승인/반려하는 것을 권장해요.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            if (d?.activeSession != null) Text("⚠️ 진행 중인 게임 타이머가 있어요. 먼저 종료해 주세요.", color = MaterialTheme.colorScheme.error)
            VSpace(8.dp)
            BigButton("🚀 새로운 주 시작", onClick = { vm.saveWeekComment(comment ?: ""); step = 1 }, modifier = Modifier.testTag("newWeek"),
                container = MaterialTheme.colorScheme.tertiary, content = MaterialTheme.colorScheme.onTertiary)
            VSpace(6.dp)
            Text("새로운 주를 시작해도 지난주 기록, 게임 사용 기록, 성장 기록, 용돈, 미션 설정, PIN, 프로필은 삭제되지 않아요.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    when (step) {
        1 -> ConfirmDialog(
            title = "새로운 주 시작", text = "이번 주 기록을 보관하고 새로운 주를 시작하시겠습니까?", confirmText = "계속",
            onDismiss = { step = 0 }, onConfirm = { step = 2 },
        )
        2 -> PinDialog(title = "새로운 주 시작", subtitle = "부모 PIN을 입력해 주세요", verify = vm::verifyPin, onDismiss = { step = 0 }, onSuccess = { step = 3 })
        3 -> ConfirmDialog(
            title = "최종 확인",
            text = "${r.week.number}주차를 보관하고 ${r.week.number + 1}주차를 시작합니다.\n이번 주 적립·사용 시간과 미션 완료 상태가 0에서 다시 시작돼요.",
            confirmText = "새로운 주 시작", onDismiss = { step = 0 },
            onConfirm = { step = 0; vm.startNewWeek { onDone() } },
        )
    }
}

private fun signed(v: Int?) = v?.let { if (it >= 0) "+$it" else "$it" } ?: "-"

// ===========================================================================
// 미션 관리
// ===========================================================================

@Composable
fun MissionManageScreen(vm: AppViewModel, onEdit: (Long) -> Unit) {
    val missions by vm.allMissions.collectAsStateWithLifecycle()
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val list = missions.filter { showArchived || !it.archived }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item { BigButton("＋ 새 미션 추가", { onEdit(0) }) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("보관된 미션도 보기", modifier = Modifier.weight(1f))
                Switch(showArchived, { showArchived = it })
            }
        }
        list.groupBy { it.category }.toSortedMap().forEach { (cat, ms) ->
            item(key = "h${cat.name}") { Text("${cat.emoji} ${cat.label}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp)) }
            items(ms, key = { it.id }) { m ->
                SectionCard(modifier = Modifier.clickable { onEdit(m.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${m.rewardMinutes}분 · ${m.period.label} ${m.maxCount}회 · ${if (m.requiresApproval) "승인 필요" else "자동 승인"}" + if (m.archived) " · 보관됨" else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!m.archived) Switch(m.enabled, { vm.toggleMission(m) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MissionEditScreen(vm: AppViewModel, id: Long, onDone: () -> Unit) {
    var loaded by remember { mutableStateOf(id == 0L) }
    var m by remember { mutableStateOf(Mission(title = "", category = MissionCategory.SPECIAL, rewardMinutes = 10, period = RepeatPeriod.DAILY, maxCount = 1)) }
    var reward by remember { mutableStateOf("10") }
    var count by remember { mutableStateOf("1") }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (id != 0L) vm.getMission(id)?.let { m = it; reward = it.rewardMinutes.toString(); count = it.maxCount.toString() }
        loaded = true
    }
    if (!loaded) return
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard(title = "기본 정보") {
                OutlinedTextField(m.title, { m = m.copy(title = it.take(40)) }, label = { Text("미션 이름") }, modifier = Modifier.fillMaxWidth().testTag("edit_title"))
                VSpace(8.dp)
                OutlinedTextField(m.description, { m = m.copy(description = it.take(200)) }, label = { Text("설명") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
        }
        item {
            SectionCard(title = "카테고리") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MissionCategory.entries.forEach { c -> FilterChip(m.category == c, { m = m.copy(category = c) }, label = { Text("${c.emoji} ${c.label}") }) }
                }
            }
        }
        item {
            SectionCard(title = "적립 및 반복") {
                OutlinedTextField(reward, { reward = it.filter(Char::isDigit).take(3) }, label = { Text("적립 시간(분, 0~180)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("edit_reward"))
                VSpace(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RepeatPeriod.entries.forEach { p -> FilterChip(m.period == p, { m = m.copy(period = p) }, label = { Text("${p.label} 기준") }) }
                }
                OutlinedTextField(count, { count = it.filter(Char::isDigit).take(2) }, label = { Text("${m.period.label} 최대 반복 횟수 (1~20)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("edit_count"))
            }
        }
        item {
            SectionCard(title = "옵션") {
                SwitchRow("부모 승인 필요", m.requiresApproval) { m = m.copy(requiresApproval = it) }
                SwitchRow("활성화", m.enabled) { m = m.copy(enabled = it) }
                SwitchRow("보관 (목록에서 숨김, 기록은 유지)", m.archived) { m = m.copy(archived = it) }
                if (!m.requiresApproval) Text("승인이 필요 없는 미션은 아이가 완료를 누르면 바로 적립돼요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        if (m.templateKey == DefaultMissions.KEY_MEAL) item {
            SectionCard(title = "🍚 식사 미션 안내") {
                Text("식사 미션은 빨리 먹거나 많이 먹도록 강요하지 않아야 합니다. 시간 제한 없는 버전으로 바꿀 수 있어요.", style = MaterialTheme.typography.bodyMedium)
                VSpace(8.dp)
                OutlinedButton(onClick = { m = m.copy(title = DefaultMissions.MEAL_NO_LIMIT_TITLE, description = DefaultMissions.MEAL_NO_LIMIT_DESC) }, modifier = Modifier.fillMaxWidth()) {
                    Text("'${DefaultMissions.MEAL_NO_LIMIT_TITLE}'로 변경")
                }
            }
        }
        if (m.templateKey == DefaultMissions.KEY_SLEEP_ALONE) item {
            SectionCard(title = "🌙 혼자 잠들기 단계적 도전") {
                Text("아이가 불안해하면 단계를 낮춰 주세요. 부모를 부르는 것은 실패가 아닙니다.", style = MaterialTheme.typography.bodyMedium)
                DefaultMissions.sleepSteps.forEach { (t, desc) ->
                    TextButton(onClick = { m = m.copy(title = t, description = desc) }) { Text(t, textAlign = TextAlign.Start) }
                }
            }
        }
        item {
            BigButton("저장", onClick = {
                vm.saveMission(m.copy(rewardMinutes = reward.toIntOrNull() ?: -1, maxCount = count.toIntOrNull() ?: 0), onDone)
            }, modifier = Modifier.testTag("edit_save"))
        }
        if (id != 0L) item {
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("미션 삭제", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirmDelete) ConfirmDialog(
        title = "미션 삭제", text = "완료 기록이 있는 미션은 기록 보존을 위해 삭제 대신 보관 처리됩니다.", confirmText = "삭제", danger = true,
        onDismiss = { confirmDelete = false }, onConfirm = { confirmDelete = false; vm.deleteMission(id, onDone) },
    )
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(value, onChange)
    }
}

// ===========================================================================
// 부모 설정
// ===========================================================================

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val d by vm.dashboard.collectAsStateWithLifecycle()
    var name by remember(d?.profile?.name) { mutableStateOf(d?.profile?.name ?: "") }
    var avatar by remember(d?.profile?.avatar) { mutableStateOf(d?.profile?.avatar ?: "🦊") }
    var cap by remember(s.weeklyCapMinutes) { mutableStateOf(s.weeklyCapMinutes.toString()) }
    var base by remember(s.baseAllowance) { mutableStateOf(s.baseAllowance.toString()) }
    var bonus by remember(s.bonusMax) { mutableStateOf(s.bonusMax.toString()) }
    var allowCap by remember(s.allowanceCap) { mutableStateOf(s.allowanceCap.toString()) }
    var pinStep by remember { mutableIntStateOf(0) }
    var deleteStep by remember { mutableIntStateOf(0) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard(title = "👦 아이 프로필") {
                OutlinedTextField(name, { name = it.take(20) }, label = { Text("이름") }, modifier = Modifier.fillMaxWidth())
                VSpace(8.dp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("🦊", "🐯", "🦁", "🐼", "🐉", "🚀", "🤖", "⚽", "🦖", "🐺").forEach { a ->
                        FilterChip(avatar == a, { avatar = a }, label = { Text(a, fontSize = 22.sp) })
                    }
                }
                VSpace(8.dp)
                OutlinedButton(onClick = { vm.updateProfile(name, avatar) }, modifier = Modifier.fillMaxWidth()) { Text("프로필 저장") }
            }
        }
        item {
            SectionCard(title = "🎮 게임 시간 규칙") {
                OutlinedTextField(cap, { cap = it.filter(Char::isDigit).take(4) }, label = { Text("주간 최대 적립 시간(분)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                VSpace(6.dp)
                OutlinedButton(onClick = { cap.toIntOrNull()?.let { vm.setWeeklyCap(it) } }, modifier = Modifier.fillMaxWidth()) { Text("최대 적립 시간 저장") }
                VSpace(8.dp)
                SwitchRow("미사용 시간 다음 주로 이월", s.carryOverEnabled) { vm.setCarryOver(it) }
                Text("기본값은 '이월 안 함'입니다. 이월 시 최대 적립 시간까지만 넘어갑니다.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            SectionCard(title = "💰 용돈 설정") {
                MoneyField("기본 용돈(주)", base) { base = it }
                MoneyField("추가 미션 보상 최대(주)", bonus) { bonus = it }
                MoneyField("주간 용돈 총액 상한", allowCap) { allowCap = it }
                VSpace(6.dp)
                OutlinedButton(onClick = { vm.setAllowance(base.toLongOrNull() ?: 0, bonus.toLongOrNull() ?: 0, allowCap.toLongOrNull() ?: 0) }, modifier = Modifier.fillMaxWidth()) { Text("용돈 설정 저장") }
            }
        }
        item {
            SectionCard(title = "🎨 화면") {
                ThemeMode.entries.forEach { t ->
                    Row(Modifier.fillMaxWidth().clickable { vm.setTheme(t) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (s.themeMode == t) "◉" else "○", fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(t.label)
                    }
                }
            }
        }
        item {
            SectionCard(title = "🔐 보안") {
                OutlinedButton(onClick = { pinStep = 1 }, modifier = Modifier.fillMaxWidth()) { Text("부모 PIN 변경") }
                VSpace(6.dp)
                Text("PIN은 암호화 해시(PBKDF2)로만 저장되며 평문으로 저장되지 않아요. 5번 틀리면 잠시 잠깁니다.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            SectionCard(title = "⚠️ 위험 구역") {
                Button(onClick = { deleteStep = 1 }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Text("모든 데이터 삭제")
                }
                Text("삭제 전에 '백업 및 복원'에서 백업 파일을 만들어 두세요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    when (pinStep) {
        1 -> PinDialog("현재 PIN 확인", verify = vm::verifyPin, onDismiss = { pinStep = 0 }, onSuccess = { pinStep = 2 })
        2 -> InputDialog("새 PIN", "새 PIN (숫자 4~6자리)", numeric = true, onDismiss = { pinStep = 0 }, onConfirm = { p, _ -> vm.changePin(p); pinStep = 0 })
    }
    when (deleteStep) {
        1 -> PinDialog("모든 데이터 삭제", subtitle = "PIN을 입력해 주세요", verify = vm::verifyPin, onDismiss = { deleteStep = 0 }, onSuccess = { deleteStep = 2 })
        2 -> ConfirmDialog("경고 1/2", "미션 기록, 게임 시간 기록, 용돈 기록, 성장 기록, 설정이 모두 영구 삭제됩니다. 되돌릴 수 없습니다.",
            confirmText = "계속", danger = true, onDismiss = { deleteStep = 0 }, onConfirm = { deleteStep = 3 })
        3 -> InputDialog("경고 2/2 - 최종 확인", "확인을 위해 '삭제'라고 입력", description = "정말 모든 데이터를 삭제하시겠습니까?",
            confirmText = "영구 삭제", onDismiss = { deleteStep = 0 },
            onConfirm = { t, _ -> deleteStep = 0; if (t.trim() == "삭제") vm.deleteAllData() })
    }
}

@Composable
private fun MoneyField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(it.filter(Char::isDigit).take(8)) }, label = { Text("$label (원)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp))
}

// ===========================================================================
// 백업 및 복원
// ===========================================================================

@Composable
fun BackupScreen(vm: AppViewModel) {
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::exportBackup) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importBackup) }
    var confirmImport by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard(title = "💾 백업 파일 만들기") {
                Text("모든 기록과 설정을 JSON 파일 하나로 저장합니다. 앱을 삭제하면 휴대폰 안의 데이터도 지워지므로, 매주 정산 후 백업을 권장합니다.", style = MaterialTheme.typography.bodyMedium)
                VSpace(10.dp)
                BigButton("백업 파일 저장", { exportLauncher.launch("levelupkids-backup-${LocalDate.now()}.json") })
                VSpace(6.dp)
                Text("저장 위치 예: '내 파일 > 다운로드' 또는 Google Drive. 파일에는 아이 이름과 기록이 포함되니 안전하게 보관하세요.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            SectionCard(title = "📂 백업에서 복원") {
                Text("복원하면 현재 앱의 모든 데이터가 백업 파일 내용으로 교체됩니다. 부모 PIN도 백업 당시 PIN으로 바뀝니다.", style = MaterialTheme.typography.bodyMedium)
                VSpace(10.dp)
                OutlinedButton(onClick = { confirmImport = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("백업 파일 불러오기") }
                VSpace(6.dp)
                Text("복원 전 파일 형식, 체크섬(SHA-256), 데이터 간 참조 무결성을 검사합니다. 검사에 실패하면 기존 데이터는 그대로 유지됩니다.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (confirmImport) ConfirmDialog("복원 확인", "현재 데이터가 백업 파일 내용으로 교체됩니다. 계속할까요?", confirmText = "파일 선택",
        onDismiss = { confirmImport = false }, onConfirm = { confirmImport = false; importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) })
}

// ===========================================================================
// 변경 이력
// ===========================================================================

@Composable
fun HistoryScreen(vm: AppViewModel) {
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val audit by vm.audit.collectAsStateWithLifecycle()
    val weeks by vm.weeks.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val weekNo = weeks.associate { it.id to it.number }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text("게임 시간 거래") })
            Tab(tab == 1, { tab = 1 }, text = { Text("전체 변경 이력") })
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            if (tab == 0) {
                if (ledger.isEmpty()) item { EmptyNote("기록이 없어요.") }
                items(ledger, key = { "l${it.id}" }) { e ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${e.type.label} · ${weekNo[e.weekId] ?: "?"}주차", style = MaterialTheme.typography.titleSmall)
                            Text("${fmtTime(e.createdAt)} · ${e.note}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text((if (e.minutes > 0) "+" else "") + "${e.minutes}분", fontWeight = FontWeight.Bold,
                            color = if (e.minutes < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            } else {
                if (audit.isEmpty()) item { EmptyNote("기록이 없어요.") }
                items(audit, key = { "a${it.id}" }) { a ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row { Pill(a.category, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer); Spacer(Modifier.width(8.dp)); Text(fmtTime(a.createdAt), style = MaterialTheme.typography.labelMedium) }
                        Text(a.message, style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
