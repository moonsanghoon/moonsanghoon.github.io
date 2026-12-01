package kr.levelupkids.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kr.levelupkids.app.data.ThemeMode

val Blue = Color(0xFF3B6CF6)
val BlueDeep = Color(0xFF2747C9)
val Mint = Color(0xFF14C3A8)
val Purple = Color(0xFF8B5CF6)
val Gold = Color(0xFFF5B83D)
val Coral = Color(0xFFF2667A)

private val Light = lightColorScheme(
    primary = Blue, onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE6FF), onPrimaryContainer = Color(0xFF0B1F66),
    secondary = Mint, onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCF5EE), onSecondaryContainer = Color(0xFF003D34),
    tertiary = Purple, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEBE2FF), onTertiaryContainer = Color(0xFF2B0D6B),
    background = Color(0xFFF5F7FF), onBackground = Color(0xFF151A30),
    surface = Color.White, onSurface = Color(0xFF151A30),
    surfaceVariant = Color(0xFFEDF0FA), onSurfaceVariant = Color(0xFF4A5070),
    surfaceContainer = Color(0xFFF0F3FC), surfaceContainerHigh = Color(0xFFE8ECF8),
    outline = Color(0xFFB9C0DA), outlineVariant = Color(0xFFDDE1F0),
    error = Color(0xFFD93654), errorContainer = Color(0xFFFFDDE2),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FA8FF), onPrimary = Color(0xFF0B1F66),
    primaryContainer = Color(0xFF243A8F), onPrimaryContainer = Color(0xFFDDE6FF),
    secondary = Color(0xFF4FE3C9), onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF0B4F45), onSecondaryContainer = Color(0xFFCCF5EE),
    tertiary = Color(0xFFBDA4FF), onTertiary = Color(0xFF2B0D6B),
    tertiaryContainer = Color(0xFF45288F), onTertiaryContainer = Color(0xFFEBE2FF),
    background = Color(0xFF0E1020), onBackground = Color(0xFFE6E8F5),
    surface = Color(0xFF171A2E), onSurface = Color(0xFFE6E8F5),
    surfaceVariant = Color(0xFF23273F), onSurfaceVariant = Color(0xFFB8BDD8),
    surfaceContainer = Color(0xFF1B1F35), surfaceContainerHigh = Color(0xFF242842),
    outline = Color(0xFF5A6085), outlineVariant = Color(0xFF30355A),
    error = Color(0xFFFF8597), errorContainer = Color(0xFF5C1525),
)

data class Gradients(val hero: Brush, val mint: Brush, val gold: Brush, val isDark: Boolean)

val LocalGradients = staticCompositionLocalOf {
    Gradients(Brush.linearGradient(listOf(Blue, Purple)), Brush.linearGradient(listOf(Mint, Blue)), Brush.linearGradient(listOf(Gold, Coral)), false)
}

private val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontWeight = FontWeight.Black),
        displayMedium = displayMedium.copy(fontWeight = FontWeight.Black),
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Bold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
        bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp),
    )
}

@Composable
fun LevelUpTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val gradients = if (dark) Gradients(
        hero = Brush.linearGradient(listOf(Color(0xFF2A3FB8), Color(0xFF5B34C9))),
        mint = Brush.linearGradient(listOf(Color(0xFF0E7F70), Color(0xFF2A4FC9))),
        gold = Brush.linearGradient(listOf(Color(0xFFB07A12), Color(0xFFB23A55))),
        isDark = true,
    ) else Gradients(
        hero = Brush.linearGradient(listOf(Blue, Purple)),
        mint = Brush.linearGradient(listOf(Mint, Blue)),
        gold = Brush.linearGradient(listOf(Gold, Coral)),
        isDark = false,
    )
    CompositionLocalProvider(LocalGradients provides gradients) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppTypography, content = content)
    }
}
