package kr.levelupkids.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kr.levelupkids.app.data.GameSession
import kr.levelupkids.app.data.SessionStatus
import kr.levelupkids.app.domain.TimerMath
import kr.levelupkids.app.ui.AppViewModel
import kr.levelupkids.app.ui.components.BigButton
import kr.levelupkids.app.ui.components.ConfirmDialog
import kr.levelupkids.app.ui.components.EmptyNote
import kr.levelupkids.app.ui.components.InputDialog
import kr.levelupkids.app.ui.components.PinDialog
import kr.levelupkids.app.ui.components.SectionCard
import kr.levelupkids.app.ui.components.VSpace
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFmt = DateTimeFormatter.ofPattern("M/d HH:mm").withZone(ZoneId.systemDefault())
fun fmtTime(ms: Long): String = timeFmt.format(Instant.ofEpochMilli(ms))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameTimeScreen(vm: AppViewModel, requestNotificationPermission: () -> Unit) {
    val d by vm.dashboard.collectAsStateWithLifecycle()
    val dash = d ?: return
    var selected by rememberSaveable { mutableStateOf(10) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var showCustom by remember { mutableStateOf(false) }
    var pinStart by remember { mutableStateOf(false) }
    var pinPause by remember { mutableStateOf(false) }
    var confirmFinish by remember { mutableStateOf(false) }
    val available = dash.balance.available

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
        val active = dash.activeSession
        if (active != null) {
            item {
                TimerCard(
                    s = active, onExpired = { vm.tickExpired() },
                    onPause = { pinPause = true }, onResume = { vm.resumeGame() }, onFinish = { confirmFinish = true },
                )
            }
        } else {
            item { GameBankCard(dash) }
            item {
                SectionCard(title = "🎮 얼마나 사용할까요?") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 15, 20, 30, 60).forEach { m ->
                            FilterChip(
                                selected = !custom && selected == m, onClick = { selected = m; custom = false },
                                label = { Text("${m}분", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp)) },
                                modifier = Modifier.testTag("choose_$m"),
                            )
                        }
                        FilterChip(
                            selected = custom, onClick = { showCustom = true },
                            label = { Text(if (custom) "직접 ${selected}분" else "직접 입력", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp)) },
                        )
                    }
                    VSpace(12.dp)
                    val enough = available >= selected
                    if (!enough) {
                        Text("사용 가능 시간이 부족해요. (남은 시간 ${available}분) 미션을 더 해서 시간을 모아 볼까요?",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("insufficient"))
                        VSpace(8.dp)
                    }
                    BigButton(
                        "부모님 승인 받고 ${selected}분 시작", onClick = { requestNotificationPermission(); pinStart = true },
                        enabled = enough && selected > 0, modifier = Modifier.testTag("startGame"),
                    )
                }
            }
        }
        item {
            Text("ℹ️ 이 타이머는 게임 시간을 관리하고 기록하는 용도예요. Roblox 앱을 자동으로 종료하거나 차단하지 않아요. 시간이 끝나면 알림으로 알려줘요.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { Text("이번 주 사용 내역", style = MaterialTheme.typography.titleMedium) }
        val finished = dash.sessions.filter { it.status == SessionStatus.FINISHED }
        if (finished.isEmpty()) item { EmptyNote("아직 사용 내역이 없어요.") }
        items(finished, key = { it.id }) { s ->
            SectionCard {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("${s.usedMinutes ?: 0}분 사용", style = MaterialTheme.typography.titleMedium)
                        Text("${fmtTime(s.startedAt)} ~ ${s.endedAt?.let(::fmtTime) ?: ""} · 승인 ${s.requestedMinutes}분" +
                            (if (s.totalPausedMs > 0) " · 일시정지 ${TimerMath.format(s.totalPausedMs)}" else ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(s.endReason ?: "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }

    if (showCustom) InputDialog(
        title = "직접 입력", label = "사용할 시간(분)", numeric = true, initial = "",
        description = "현재 사용 가능 시간: ${available}분",
        onDismiss = { showCustom = false },
        onConfirm = { v, _ -> v.toIntOrNull()?.takeIf { it in 1..600 }?.let { selected = it; custom = true }; showCustom = false },
    )
    if (pinStart) PinDialog(
        title = "게임 시간 ${selected}분 승인",
        subtitle = "부모님이 승인하면 타이머가 시작돼요",
        verify = vm::verifyPin, onDismiss = { pinStart = false },
        onSuccess = { pinStart = false; vm.startGame(selected) },
    )
    if (pinPause) PinDialog(
        title = "타이머 일시정지",
        subtitle = "일시정지한 시간은 사용 시간에서 빠져요. 부모님 확인이 필요해요.",
        verify = vm::verifyPin, onDismiss = { pinPause = false },
        onSuccess = { pinPause = false; vm.pauseGame() },
    )
    if (confirmFinish) ConfirmDialog(
        title = "게임 시간 종료", text = "지금 종료하면 실제로 사용한 시간만 차감돼요. 종료할까요?", confirmText = "종료",
        onDismiss = { confirmFinish = false }, onConfirm = { confirmFinish = false; vm.finishGame() },
    )
}

@Composable
private fun TimerCard(s: GameSession, onExpired: () -> Unit, onPause: () -> Unit, onResume: () -> Unit, onFinish: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s) {
        while (true) {
            now = System.currentTimeMillis()
            if (s.status == SessionStatus.RUNNING && TimerMath.remainingMs(s, now) <= 0) { onExpired(); break }
            delay(250)
        }
    }
    val remaining = TimerMath.remainingMs(s, now)
    val fraction = remaining.toFloat() / TimerMath.totalMs(s)
    val paused = s.status == SessionStatus.PAUSED
    val warn = remaining <= 5 * TimerMath.MINUTE
    val ringColor = when {
        paused -> MaterialTheme.colorScheme.outline
        remaining <= TimerMath.MINUTE -> MaterialTheme.colorScheme.error
        warn -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
    val track = MaterialTheme.colorScheme.surfaceVariant
    SectionCard(title = if (paused) "⏸ 일시정지 중" else "🎮 게임 시간 진행 중") {
        Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(240.dp)) {
                val stroke = 22.dp.toPx()
                val sz = Size(size.width - stroke, size.height - stroke)
                val tl = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
                drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(stroke))
                drawArc(ringColor, -90f, 360f * fraction, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(TimerMath.format(remaining), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black, modifier = Modifier.testTag("remaining"))
                Text("남은 시간 / 승인 ${s.requestedMinutes}분", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (warn && !paused) {
            Text(if (remaining <= TimerMath.MINUTE) "⏰ 1분 남았어요! 저장하고 마무리해요." else "⏳ 5분 남았어요. 마무리할 준비를 해요.",
                color = ringColor, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            VSpace(8.dp)
        }
        Text("시작 ${fmtTime(s.startedAt)} · 실제 사용 ${TimerMath.format(TimerMath.activeMs(s, now))}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        VSpace(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (paused) BigButton("▶ 다시 시작", onResume, Modifier.weight(1f).testTag("resume"))
            else BigButton("⏸ 일시정지", onPause, Modifier.weight(1f).testTag("pause"), container = MaterialTheme.colorScheme.secondaryContainer, content = MaterialTheme.colorScheme.onSecondaryContainer)
            OutlinedButton(onClick = onFinish, modifier = Modifier.weight(1f).height(60.dp).testTag("finish")) { Text("■ 종료", style = MaterialTheme.typography.titleMedium) }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text("앱을 닫거나 휴대폰을 다시 켜도 남은 시간은 정확하게 유지돼요.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
}
