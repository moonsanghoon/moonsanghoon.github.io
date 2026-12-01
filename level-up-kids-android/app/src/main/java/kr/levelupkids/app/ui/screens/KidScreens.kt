package kr.levelupkids.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.levelupkids.app.data.Dashboard
import kr.levelupkids.app.data.MissionCategory
import kr.levelupkids.app.data.MissionToday
import kr.levelupkids.app.data.RepeatPeriod
import kr.levelupkids.app.data.SessionStatus
import kr.levelupkids.app.domain.Leveling
import kr.levelupkids.app.domain.TimerMath
import kr.levelupkids.app.ui.AppViewModel
import kr.levelupkids.app.ui.components.BigButton
import kr.levelupkids.app.ui.components.GradientCard
import kr.levelupkids.app.ui.components.Pill
import kr.levelupkids.app.ui.components.RoundProgress
import kr.levelupkids.app.ui.components.SectionCard
import kr.levelupkids.app.ui.components.StatTile
import kr.levelupkids.app.ui.components.VSpace
import kr.levelupkids.app.ui.theme.LocalGradients

// ===========================================================================
// 온보딩: 아이 이름 + 부모 PIN 설정
// ===========================================================================

@Composable
fun OnboardingScreen(onDone: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }
    var pin2 by rememberSaveable { mutableStateOf("") }
    val pinOk = pin.length in 4..6 && pin.all { it.isDigit() }
    val match = pin == pin2
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        GradientCard(LocalGradients.current.hero) {
            Text("⭐ LEVEL UP KIDS", color = Color.White, style = MaterialTheme.typography.headlineMedium)
            Text("우리 아이 자립 성장 프로젝트", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.titleMedium)
            VSpace(12.dp)
            Text(
                "스스로 노력하고, 기다리고, 선택하는 경험을 만드는 앱입니다.\n식사, 수면, 애정 표현 같은 기본 돌봄은 보상이나 벌의 대상이 아닙니다.",
                color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodyMedium,
            )
        }
        SectionCard(title = "1. 아이 이름") {
            OutlinedTextField(name, { name = it.take(20) }, label = { Text("아이 이름 또는 별명") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("onboard_name"))
        }
        SectionCard(title = "2. 부모 PIN 설정 (숫자 4~6자리)") {
            Text("미션 승인, 게임 시간 승인, 정산과 리셋에 사용합니다. 아이가 모르는 번호로 정해 주세요.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            VSpace(8.dp)
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text("PIN") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth().testTag("onboard_pin"))
            VSpace(8.dp)
            OutlinedTextField(pin2, { pin2 = it.filter(Char::isDigit).take(6) }, label = { Text("PIN 확인") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                isError = pin2.isNotEmpty() && !match, modifier = Modifier.fillMaxWidth().testTag("onboard_pin2"))
            if (pin2.isNotEmpty() && !match) Text("PIN이 일치하지 않아요.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            VSpace(6.dp)
            Text("⚠️ PIN을 잊으면 복구할 수 없습니다. 안전한 곳에 기록해 두세요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BigButton("시작하기", onClick = { onDone(name.ifBlank { "우리 아이" }, pin) }, enabled = pinOk && match,
            modifier = Modifier.testTag("onboard_start"))
        Spacer(Modifier.height(24.dp))
    }
}

// ===========================================================================
// 홈
// ===========================================================================

@Composable
fun HomeScreen(vm: AppViewModel, onGoMissions: () -> Unit, onGoGame: () -> Unit, onGoApprovals: () -> Unit) {
    val d by vm.dashboard.collectAsStateWithLifecycle()
    val dash = d ?: return
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize().testTag("homeList"),
    ) {
        item { HeroHeader(dash) }
        item { GameBankCard(dash, onGoGame) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("완료한 미션", "${dash.approvedCount}개", Modifier.weight(1f), "✅", MaterialTheme.colorScheme.secondaryContainer)
                StatTile("승인 대기", "${dash.pendingCount}개", Modifier.weight(1f), "⏳", MaterialTheme.colorScheme.tertiaryContainer)
            }
        }
        if (dash.pendingCount > 0) item {
            TextButton(onClick = onGoApprovals, modifier = Modifier.fillMaxWidth()) { Text("👨‍👩‍👦 부모님: 승인 대기 ${dash.pendingCount}건 확인하기") }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("오늘의 미션", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onGoMissions) { Text("전체 보기") }
            }
        }
        // 아직 할 수 있거나 승인 대기 중인 미션을 원래 순서대로 보여준다 (요청 후에도 상태를 확인할 수 있도록)
        val today = dash.missions.filter { it.mission.enabled && (it.canRequest || it.pendingInPeriod > 0) }.take(6)
        items(today, key = { it.mission.id }) { m -> MissionCard(m, compact = true) { vm.requestMission(m.mission.id) } }
        item { BigButton("🎮 게임 시간 사용하기", onClick = onGoGame, container = MaterialTheme.colorScheme.tertiary, content = MaterialTheme.colorScheme.onTertiary) }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun HeroHeader(d: Dashboard) {
    val level = Leveling.level(d.totalApprovedAllTime)
    GradientCard(LocalGradients.current.hero) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Text(d.profile?.avatar ?: "🦊", fontSize = 30.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(d.profile?.name ?: "", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                Text("Lv.$level ${Leveling.title(level)}", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.titleSmall)
            }
            Pill("${d.week.number}주차", Color.White.copy(alpha = 0.22f), Color.White)
        }
        VSpace(12.dp)
        RoundProgress(Leveling.progress(d.totalApprovedAllTime), height = 8.dp, track = Color.White.copy(alpha = 0.25f),
            brush = androidx.compose.ui.graphics.SolidColor(Color.White))
        VSpace(4.dp)
        Text("다음 레벨까지 미션 ${10 - d.totalApprovedAllTime % 10}개", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun GameBankCard(d: Dashboard, onUse: (() -> Unit)? = null) {
    val b = d.balance
    SectionCard(title = "🏦 게임 시간 은행") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${b.available}", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("availableMinutes"))
            Text(" 분 사용 가능", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 10.dp))
        }
        VSpace(8.dp)
        RoundProgress(b.progress, height = 18.dp)
        VSpace(6.dp)
        Row {
            Text("이번 주 적립 ${b.earned} / ${b.cap}분", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("${(b.progress * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        }
        VSpace(10.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("적립", "${b.earned}분", Modifier.weight(1f))
            StatTile("사용", "${b.used}분", Modifier.weight(1f))
            if (b.carryIn > 0) StatTile("이월", "${b.carryIn}분", Modifier.weight(1f))
            if (b.reserved > 0) StatTile("진행 중", "${b.reserved}분", Modifier.weight(1f))
        }
        if (b.capReached) {
            VSpace(8.dp)
            Text("🏆 이번 주 최대 ${b.cap}분을 모두 모았어요! 미션을 더 하면 성취 기록이 남아요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
        d.activeSession?.let { s ->
            VSpace(8.dp)
            Text(
                if (s.status == SessionStatus.PAUSED) "⏸ 게임 타이머 일시정지 중" else "🎮 게임 타이머 진행 중 (남은 ${TimerMath.format(TimerMath.remainingMs(s, System.currentTimeMillis()))})",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

@Composable
fun MissionCard(m: MissionToday, compact: Boolean = false, onRequest: () -> Unit) {
    val mission = m.mission
    val done = m.approvedInPeriod >= mission.maxCount
    SectionCard(modifier = Modifier.testTag("mission_${mission.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Text(mission.category.emoji, fontSize = 24.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(mission.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    "+${mission.rewardMinutes}분 · ${mission.period.label} ${mission.maxCount}회 · ${m.usedInPeriod}/${mission.maxCount}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill(m)
        }
        if (!compact && mission.description.isNotBlank()) {
            VSpace(6.dp)
            Text(mission.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        m.lastRejected?.takeIf { m.pendingInPeriod == 0 && !done }?.rejectReason?.takeIf { it.isNotBlank() }?.let {
            VSpace(4.dp)
            Text("반려 사유: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (mission.enabled) {
            VSpace(10.dp)
            Button(
                onClick = onRequest, enabled = m.canRequest,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("request_${mission.id}"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary),
            ) {
                Text(
                    when {
                        m.canRequest -> if (mission.requiresApproval) "완료했어요! (승인 요청)" else "완료했어요!"
                        m.pendingInPeriod > 0 -> "부모님 승인 기다리는 중"
                        else -> if (mission.period == RepeatPeriod.DAILY) "오늘은 완료! 내일 또 도전" else "이번 주는 완료!"
                    },
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun StatusPill(m: MissionToday) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when {
        m.pendingInPeriod > 0 -> cs.tertiaryContainer to cs.onTertiaryContainer
        m.approvedInPeriod > 0 -> cs.secondaryContainer to cs.onSecondaryContainer
        m.lastRejected != null -> cs.errorContainer to cs.error
        else -> cs.surfaceVariant to cs.onSurfaceVariant
    }
    Pill(m.statusLabel, bg, fg)
}

// ===========================================================================
// 미션 목록 (카테고리별)
// ===========================================================================

@Composable
fun MissionsScreen(vm: AppViewModel) {
    val d by vm.dashboard.collectAsStateWithLifecycle()
    val dash = d ?: return
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val list = dash.missions.filter { it.mission.enabled }.filter { filter == null || it.mission.category.name == filter }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Text("미션을 하고 '완료했어요!'를 누르면 부모님이 확인 후 시간을 적립해 줘요.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("전체") })
                MissionCategory.entries.forEach { c ->
                    FilterChip(selected = filter == c.name, onClick = { filter = c.name }, label = { Text("${c.emoji} ${c.label}") })
                }
            }
        }
        val grouped = list.groupBy { it.mission.category }.toSortedMap()
        grouped.forEach { (cat, ms) ->
            item(key = "h_${cat.name}") { Text("${cat.emoji} ${cat.label}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp)) }
            items(ms, key = { it.mission.id }) { m -> MissionCard(m) { vm.requestMission(m.mission.id) } }
        }
        if (list.isEmpty()) item { Text("이 카테고리에 활성화된 미션이 없어요.", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp)) }
    }
}
