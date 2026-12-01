package kr.levelupkids.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kr.levelupkids.app.data.PinResult
import kr.levelupkids.app.ui.theme.Gold
import kr.levelupkids.app.ui.theme.LocalGradients
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun GradientCard(brush: Brush, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(brush)
            .padding(20.dp)
    ) { Column(content = content) }
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (LocalGradients.current.isDark) 0.dp else 2.dp),
    ) {
        Column(Modifier.padding(18.dp)) {
            if (title != null || trailing != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    trailing?.invoke(this)
                }
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

/** 둥근 진행률 막대 */
@Composable
fun RoundProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
    track: Color = MaterialTheme.colorScheme.surfaceVariant,
    brush: Brush = LocalGradients.current.mint,
) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "progress")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) {
        if (p > 0f) Box(Modifier.fillMaxWidth(p).height(height).clip(CircleShape).background(brush))
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, emoji: String = "", container: Color = MaterialTheme.colorScheme.surfaceVariant) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(container).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text("$emoji $label".trim(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 60.dp),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}

@Composable
fun Pill(text: String, container: Color, contentColor: Color, modifier: Modifier = Modifier) {
    Surface(color = container, contentColor = contentColor, shape = CircleShape, modifier = modifier) {
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

// ---------------------------------------------------------------------------
// 부모 PIN 입력
// ---------------------------------------------------------------------------

@Composable
fun PinDialog(
    title: String,
    subtitle: String = "부모님 PIN을 입력해 주세요",
    verify: suspend (String) -> PinResult,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun submit() {
        if (pin.length < 4 || busy) return
        busy = true
        // 결과 처리(화면 이동 등)는 반드시 메인 스레드에서 수행
        scope.launch(Dispatchers.Main) {
            when (val r = verify(pin)) {
                PinResult.Ok -> { onSuccess() }
                is PinResult.Wrong -> error = "PIN이 맞지 않아요. (남은 시도 ${r.remainingAttempts}회)"
                is PinResult.Locked -> error = "여러 번 틀려서 잠시 잠겼어요. ${((r.untilMillis - System.currentTimeMillis()) / 1000).coerceAtLeast(1)}초 후 다시 시도해 주세요."
            }
            pin = ""
            busy = false
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.testTag("pinDialog")) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🔒", fontSize = 36.sp)
                Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                PinDots(pin.length)
                Spacer(Modifier.height(8.dp))
                Text(error ?: " ", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.heightIn(min = 32.dp))
                PinPad(
                    onDigit = { if (pin.length < 6) { pin += it; error = null } },
                    onDelete = { pin = pin.dropLast(1) },
                    onOk = { submit() },
                    okEnabled = pin.length >= 4 && !busy,
                )
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        }
    }
}

@Composable
fun PinDots(count: Int, total: Int = 6) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(total) { i ->
            Box(
                Modifier.size(16.dp).clip(CircleShape).background(
                    if (i < count) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    }
}

@Composable
fun PinPad(onDigit: (String) -> Unit, onDelete: () -> Unit, onOk: () -> Unit, okEnabled: Boolean) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "확인"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    val isOk = k == "확인"
                    val enabled = !isOk || okEnabled
                    Box(
                        Modifier
                            .size(width = 76.dp, height = 58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                when {
                                    isOk && enabled -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                            .clickable(enabled = enabled) {
                                when (k) { "⌫" -> onDelete(); "확인" -> onOk(); else -> onDigit(k) }
                            }
                            .testTag("pin_$k"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            k, fontSize = if (isOk) 17.sp else 24.sp, fontWeight = FontWeight.Bold,
                            color = if (isOk && enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 공용 다이얼로그
// ---------------------------------------------------------------------------

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String = "확인",
    danger: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (danger) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors(),
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
fun InputDialog(
    title: String,
    label: String,
    initial: String = "",
    numeric: Boolean = false,
    description: String? = null,
    confirmText: String = "확인",
    requireNonBlank: Boolean = true,
    secondLabel: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    var second by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (description != null) Text(description, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = value,
                    onValueChange = { v -> value = if (numeric) v.filter { it.isDigit() }.take(9) else v.take(200) },
                    label = { Text(label) },
                    singleLine = numeric,
                    keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth().testTag("input_main"),
                )
                if (secondLabel != null) OutlinedTextField(
                    value = second, onValueChange = { second = it.take(100) }, label = { Text(secondLabel) },
                    modifier = Modifier.fillMaxWidth().testTag("input_second"),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(value, second) }, enabled = !requireNonBlank || value.isNotBlank()) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

// ---------------------------------------------------------------------------
// 미션 완료 축하: 작은 별 애니메이션 (짧고 과하지 않게)
// ---------------------------------------------------------------------------

@Composable
fun StarBurst(trigger: Int, modifier: Modifier = Modifier) {
    if (trigger == 0) return
    val anim = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) { anim.snapTo(0f); anim.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    val t = anim.value
    if (t >= 1f) return
    val colors = listOf(Gold, Color(0xFF4FE3C9), Color(0xFF8FA8FF), Color(0xFFBDA4FF))
    Canvas(modifier.fillMaxSize()) {
        val c = Offset(size.width / 2, size.height * 0.42f)
        val maxR = size.minDimension * 0.42f
        repeat(12) { i ->
            val ang = (i / 12f) * 2 * Math.PI + t * 0.6
            val r = maxR * t
            val p = Offset(c.x + (cos(ang) * r).toFloat(), c.y + (sin(ang) * r).toFloat())
            val s = 22f * (1f - t * 0.6f)
            rotate(t * 180f, p) {
                drawPath(starPath(p, s), colors[i % colors.size].copy(alpha = 1f - t))
            }
        }
        drawPath(starPath(c, 70f * (0.6f + 0.4f * t)), Gold.copy(alpha = (1f - t) * 0.9f))
    }
}

private fun starPath(center: Offset, r: Float): Path = Path().apply {
    for (i in 0 until 10) {
        val rr = if (i % 2 == 0) r else r * 0.45f
        val a = Math.PI / 2 + i * Math.PI / 5
        val x = center.x + (cos(a) * rr).toFloat()
        val y = center.y - (sin(a) * rr).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
fun EmptyNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
fun BoxScope.CenterText(text: String) {
    Text(text, modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodyLarge)
}

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))
