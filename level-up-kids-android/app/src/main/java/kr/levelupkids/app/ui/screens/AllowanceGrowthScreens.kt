package kr.levelupkids.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.levelupkids.app.data.LevelUpRepository.Companion.won
import kr.levelupkids.app.data.MoneyType
import kr.levelupkids.app.data.StageState
import kr.levelupkids.app.ui.AppViewModel
import kr.levelupkids.app.ui.components.BigButton
import kr.levelupkids.app.ui.components.ConfirmDialog
import kr.levelupkids.app.ui.components.EmptyNote
import kr.levelupkids.app.ui.components.GradientCard
import kr.levelupkids.app.ui.components.InputDialog
import kr.levelupkids.app.ui.components.Pill
import kr.levelupkids.app.ui.components.RoundProgress
import kr.levelupkids.app.ui.components.SectionCard
import kr.levelupkids.app.ui.components.StatTile
import kr.levelupkids.app.ui.components.VSpace
import kr.levelupkids.app.ui.theme.LocalGradients

// ===========================================================================
// 현금 용돈
// ===========================================================================

@Composable
fun AllowanceScreen(vm: AppViewModel, onUnlock: () -> Unit) {
    val m by vm.money.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val unlocked by vm.parentUnlocked.collectAsStateWithLifecycle()
    val s = m ?: return
    var input by remember { mutableStateOf<MoneyType?>(null) }
    var goalDialog by remember { mutableStateOf(false) }
    var walletDialog by remember { mutableStateOf(false) }
    var voidId by remember { mutableStateOf<Long?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GradientCard(LocalGradients.current.mint) {
                Text("💰 내 용돈", color = Color.White, style = MaterialTheme.typography.titleMedium)
                VSpace(6.dp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("보유 현금", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                        Text(won(s.cash), color = Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("cash"))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("저축액", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                        Text(won(s.savings), color = Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("savings"))
                    }
                }
            }
        }
        item {
            SectionCard(title = "🎯 저축 목표", trailing = { if (unlocked) TextButton(onClick = { goalDialog = true }) { Text(if (s.goal == null) "목표 설정" else "목표 변경") } }) {
                val g = s.goal
                if (g == null) EmptyNote("아직 저축 목표가 없어요. 부모님과 함께 정해 보세요.")
                else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.titleLarge)
                            Text("목표 ${won(g.targetAmount)} · 현재 저축 ${won(s.savings)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(s.goalPercentText, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    VSpace(8.dp)
                    RoundProgress(s.goalRate, brush = LocalGradients.current.gold)
                    VSpace(6.dp)
                    Text(
                        if (s.savings >= g.targetAmount) "🎉 목표 달성! 기다리고 모은 힘이 대단해요."
                        else "목표까지 ${won(g.targetAmount - s.savings)} 남았어요.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        item {
            SectionCard(title = "✏️ 용돈기입장 쓰기") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("🛍 소비 기록", { input = MoneyType.SPEND }, Modifier.weight(1f).testTag("spend"), container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer)
                    BigButton("🐷 저축하기", { input = MoneyType.SAVE }, Modifier.weight(1f).testTag("save"), container = MaterialTheme.colorScheme.secondaryContainer, content = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
        item {
            SectionCard(title = "👨‍👩‍👦 부모님 메뉴") {
                if (!unlocked) {
                    Text("용돈 지급, 추가 보상, 저축 인출, 지갑 대조, 기록 취소는 부모 모드에서 할 수 있어요.", style = MaterialTheme.typography.bodyMedium)
                    VSpace(8.dp)
                    OutlinedButton(onClick = onUnlock, modifier = Modifier.fillMaxWidth()) { Text("🔒 부모 모드 열기") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { input = MoneyType.BASE }, Modifier.weight(1f).testTag("payBase")) { Text("용돈 지급", maxLines = 1) }
                        FilledTonalButton(onClick = { input = MoneyType.BONUS }, Modifier.weight(1f)) { Text("추가 보상", maxLines = 1) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { input = MoneyType.WITHDRAW }, Modifier.weight(1f)) { Text("저축 인출", maxLines = 1) }
                        FilledTonalButton(onClick = { walletDialog = true }, Modifier.weight(1f)) { Text("지갑 대조", maxLines = 1) }
                    }
                    VSpace(6.dp)
                    Text("이번 주 지급: 기본 ${won(s.weekBase)} + 추가 ${won(s.weekBonus)} / 상한 ${won(settings.allowanceCap)} (추가 보상 최대 ${won(settings.bonusMax)})",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("기본 용돈은 미션 실패에 대한 벌로 차감하지 않아요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            SectionCard(title = "📊 용돈 통계") {
                Text("이번 주", style = MaterialTheme.typography.labelLarge)
                VSpace(4.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("받은 돈", won(s.weekIncome), Modifier.weight(1f))
                    StatTile("쓴 돈", won(s.weekSpend), Modifier.weight(1f))
                    StatTile("저축", won(s.weekSave), Modifier.weight(1f))
                }
                VSpace(10.dp)
                Text("이번 달", style = MaterialTheme.typography.labelLarge)
                VSpace(4.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("받은 돈", won(s.monthIncome), Modifier.weight(1f))
                    StatTile("쓴 돈", won(s.monthSpend), Modifier.weight(1f))
                    StatTile("저축", won(s.monthSave), Modifier.weight(1f))
                }
            }
        }
        item { Text("기록", style = MaterialTheme.typography.titleMedium) }
        if (s.transactions.isEmpty()) item { EmptyNote("아직 기록이 없어요.") }
        items(s.transactions, key = { it.id }) { t ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.type.label + if (t.memo.isNotBlank()) " · ${t.memo}" else "", style = MaterialTheme.typography.titleSmall,
                            textDecoration = if (t.voided) TextDecoration.LineThrough else null)
                        Text(fmtTime(t.createdAt) + if (t.voided) " · 취소됨 (${t.voidReason ?: ""})" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val sign = when (t.type) { MoneyType.SPEND, MoneyType.SAVE -> "-"; MoneyType.ADJUST -> if (t.amount >= 0) "+" else ""; else -> "+" }
                    Text("$sign${won(t.amount)}", style = MaterialTheme.typography.titleMedium,
                        color = if (sign == "-" || t.amount < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                        textDecoration = if (t.voided) TextDecoration.LineThrough else null)
                    if (unlocked && !t.voided) TextButton(onClick = { voidId = t.id }) { Text("취소") }
                }
            }
        }
    }

    input?.let { type ->
        val initial = when (type) { MoneyType.BASE -> settings.baseAllowance.toString(); else -> "" }
        InputDialog(
            title = type.label, label = "금액(원)", numeric = true, initial = initial, secondLabel = "메모 (예: 과자, 레고 저금)",
            description = when (type) {
                MoneyType.SPEND, MoneyType.SAVE -> "보유 현금: ${won(s.cash)}"
                MoneyType.WITHDRAW -> "저축액: ${won(s.savings)}"
                else -> null
            },
            onDismiss = { input = null },
            onConfirm = { v, memo -> v.toLongOrNull()?.let { vm.addMoney(type, it, memo) }; input = null },
        )
    }
    if (goalDialog) InputDialog(
        title = "저축 목표", label = "목표 이름 (예: 레고)", secondLabel = "목표 금액(원)",
        onDismiss = { goalDialog = false },
        onConfirm = { name, amount -> amount.filter(Char::isDigit).toLongOrNull()?.let { vm.setGoal(name, it) }; goalDialog = false },
    )
    if (walletDialog) InputDialog(
        title = "지갑 대조", label = "실제 지갑에 있는 현금(원)", numeric = true,
        description = "앱 기록상 보유 현금: ${won(s.cash)}\n실제로 세어 본 금액을 입력하면 차액을 조정 기록으로 남깁니다.",
        onDismiss = { walletDialog = false },
        onConfirm = { v, _ -> v.toLongOrNull()?.let { vm.reconcileWallet(it) }; walletDialog = false },
    )
    voidId?.let { id ->
        InputDialog(title = "기록 취소", label = "취소 사유", description = "기록은 삭제되지 않고 '취소됨'으로 남아요.",
            onDismiss = { voidId = null }, onConfirm = { r, _ -> vm.voidMoney(id, r); voidId = null })
    }
}

// ===========================================================================
// 12주 성장 기록
// ===========================================================================

@Composable
fun GrowthScreen(vm: AppViewModel, onUnlock: () -> Unit) {
    val g by vm.growth.collectAsStateWithLifecycle()
    val unlocked by vm.parentUnlocked.collectAsStateWithLifecycle()
    val st = g ?: return
    var noteDialog by remember { mutableStateOf(false) }
    var newProject by remember { mutableStateOf(false) }
    val currentRow = st.stages.firstOrNull { it.state == StageState.CURRENT }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GradientCard(LocalGradients.current.hero) {
                Text("📈 ${st.project.title}", color = Color.White, style = MaterialTheme.typography.titleMedium)
                VSpace(4.dp)
                Text(if (st.finished) "12주 완주! 🏆" else "${st.weekIndex}주차 / 12주", color = Color.White, style = MaterialTheme.typography.headlineMedium)
                VSpace(8.dp)
                RoundProgress((st.weekIndex.coerceAtMost(12)) / 12f, track = Color.White.copy(alpha = 0.25f), brush = androidx.compose.ui.graphics.SolidColor(Color.White))
                VSpace(6.dp)
                Text(if (st.finished) "12주가 지나도 앱은 계속 사용할 수 있어요." else "${st.currentStage.emoji} 지금 단계: ${st.currentStage.title}",
                    color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (currentRow != null) item {
            val stage = currentRow.stage
            SectionCard(title = "${stage.emoji} 이번 단계 (${stage.weeks.first}~${stage.weeks.last}주)") {
                Text(stage.title, style = MaterialTheme.typography.titleLarge)
                Text("목표: ${stage.goal}", style = MaterialTheme.typography.bodyLarge)
                VSpace(10.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("성공 일수", "${currentRow.successDays}일", Modifier.weight(1f), "✅", MaterialTheme.colorScheme.secondaryContainer)
                    StatTile("완료 미션", "${currentRow.approvedCount}개", Modifier.weight(1f), "⭐", MaterialTheme.colorScheme.primaryContainer)
                }
                VSpace(8.dp)
                Text(
                    currentRow.changeFromPrev?.let { if (it >= 0) "지난 단계보다 성공 일수 +${it}일" else "지난 단계보다 성공 일수 ${it}일 (괜찮아요, 다시 도전!)" } ?: "첫 단계예요. 시작이 반이에요!",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary,
                )
                VSpace(8.dp)
                Text("👉 다음 단계: ${stage.nextGuide}", style = MaterialTheme.typography.bodyMedium)
                if (unlocked) {
                    VSpace(8.dp)
                    Text("부모 팁: ${stage.parentTip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            val stageIdx = currentRow?.stage?.index ?: 5
            val notes = st.notes.filter { it.stageIndex == stageIdx }
            SectionCard(title = "💌 부모님의 칭찬 메시지", trailing = {
                TextButton(onClick = { if (unlocked) noteDialog = true else onUnlock() }) { Text(if (unlocked) "쓰기" else "🔒 쓰기") }
            }) {
                if (st.notes.isEmpty()) EmptyNote("아직 메시지가 없어요.")
                (notes.ifEmpty { st.notes.take(3) }).forEach { n ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Text("“${n.message}”", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(fmtTime(n.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (unlocked) TextButton(onClick = { vm.deleteNote(n.id) }) { Text("삭제") }
                    }
                }
            }
        }
        item { Text("12주 로드맵", style = MaterialTheme.typography.titleMedium) }
        items(st.stages, key = { it.stage.index }) { row ->
            val cs = MaterialTheme.colorScheme
            val (bg, label) = when (row.state) {
                StageState.DONE -> cs.secondaryContainer to "완료"
                StageState.CURRENT -> cs.primaryContainer to "진행 중"
                StageState.UPCOMING -> cs.surfaceVariant to "예정"
            }
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { Text(row.stage.emoji, fontSize = 22.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${row.stage.weeks.first}~${row.stage.weeks.last}주 · ${row.stage.title}", style = MaterialTheme.typography.titleSmall)
                        if (row.state != StageState.UPCOMING) Text("성공 ${row.successDays}일 · 완료 미션 ${row.approvedCount}개" +
                            (row.changeFromPrev?.let { " · 이전 단계 대비 ${if (it >= 0) "+" else ""}${it}일" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    Pill(label, bg, cs.onSurface)
                }
            }
        }
        item { Text("주차별 기록", style = MaterialTheme.typography.titleMedium) }
        items(st.weeks, key = { "w${it.week.id}" }) { w ->
            SectionCard {
                Text("${w.week.number}주차" + if (w.week.endedAt == null) " (진행 중)" else "", style = MaterialTheme.typography.titleSmall)
                Text("적립 ${w.earned}분 · 사용 ${w.used}분 · 완료 미션 ${w.completed}개 · 성공 ${w.successDays}일",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (w.week.parentComment.isNotBlank()) Text("💬 ${w.week.parentComment}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            OutlinedButton(onClick = { if (unlocked) newProject = true else onUnlock() }, modifier = Modifier.fillMaxWidth()) {
                Text(if (unlocked) "새로운 12주 프로젝트 시작" else "🔒 새로운 12주 프로젝트 시작 (부모)")
            }
        }
    }
    if (noteDialog) InputDialog(
        title = "칭찬 메시지", label = "아이에게 남길 말",
        description = "결과보다 노력과 과정을 구체적으로 칭찬해 주세요.",
        onDismiss = { noteDialog = false },
        onConfirm = { msg, _ -> vm.addNote(currentRow?.stage?.index ?: 5, msg); noteDialog = false },
    )
    if (newProject) ConfirmDialog(
        title = "새로운 12주 프로젝트", text = "현재 주차부터 새 프로젝트의 1주차로 시작해요. 지난 프로젝트 기록은 그대로 보관됩니다.",
        confirmText = "시작", onDismiss = { newProject = false }, onConfirm = { newProject = false; vm.startNewProject() },
    )
}
