package com.yg.seedhub.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---- v6.2.1 排版设计 tokens：全站统一的间距 / 圆角 / 字阶 ----
// 间距只用 4/8/12/16/20/24 这档；圆角：卡片 16dp、海报 12dp、小 pill 8dp。
object SeedHubSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val screen = 16.dp          // 页面左右边距
    val grid = 12.dp            // 海报网格间距
    val cardPadding = 16.dp     // 卡片内边距
    val sectionGap = 20.dp      // 大区块之间
    val itemGap = 12.dp         // 列表项之间
}

object SeedHubShapes {
    val card = RoundedCornerShape(16.dp)
    val poster = RoundedCornerShape(12.dp)
    val pill = RoundedCornerShape(8.dp)
    val searchBar = RoundedCornerShape(28.dp)
    val sheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
}

// 字阶：标题 20/18/16、卡片标题 14/13、正文 13/12、辅助 11
private val SeedHubTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp),
)

// ---- 品牌色板（修复此前 chip/卡片"发紫"根因：旧代码只填了部分 M3 色槽，
//      secondaryContainer / surfaceVariant / tertiary 全部落到 Material 默认淡紫）----
private val BrandBlue = Color(0xFF1E88E5)      // 主品牌蓝
private val BrandBlueDark = Color(0xFF1565C0)
private val Accent = Color(0xFF4FC3F7)          // 亮蓝强调
private val Teal = Color(0xFF26A69A)            // 第三色（次要标签）
private val RatingGold = Color(0xFFFFC107)      // 评分金
private val StoredGreen = Color(0xFF2E7D32)     // 已存绿

private val DarkBg = Color(0xFF0E1116)
private val DarkSurface = Color(0xFF161B22)
private val DarkSurfaceVariant = Color(0xFF232A33)
private val DarkOutline = Color(0xFF3A444F)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4FA8F0),
    onPrimary = Color(0xFF06243D),
    primaryContainer = BrandBlueDark,
    onPrimaryContainer = Color(0xFFE6EDF3),
    secondary = Accent,
    onSecondary = Color(0xFF04263A),
    secondaryContainer = Color(0xFF1C3A50),
    onSecondaryContainer = Color(0xFFCDE9FB),
    tertiary = Teal,
    onTertiary = Color(0xFF04201C),
    tertiaryContainer = Color(0xFF18332F),
    onTertiaryContainer = Color(0xFFB9E6E0),
    background = DarkBg,
    onBackground = Color(0xFFE6EDF3),
    surface = DarkSurface,
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFB7C0CB),
    outline = DarkOutline,
    outlineVariant = Color(0xFF2C343D),
    error = Color(0xFFF2837C),
    onError = Color(0xFF3B0A08),
    errorContainer = Color(0xFF4A1A17),
    onErrorContainer = Color(0xFFFBDAD7),
    // 新版 M3 Card/NavigationBar 用的是 surfaceContainer* 家族，不填会回落到默认淡紫
    surfaceTint = Color(0xFF4FA8F0),
    surfaceBright = Color(0xFF2A323B),
    surfaceDim = Color(0xFF0B0E12),
    surfaceContainerLowest = Color(0xFF0B0E12),
    surfaceContainerLow = Color(0xFF14191F),
    surfaceContainer = Color(0xFF181E25),
    surfaceContainerHigh = Color(0xFF1F2630),
    surfaceContainerHighest = Color(0xFF262E38),
    inverseSurface = Color(0xFFE6EDF3),
    inverseOnSurface = Color(0xFF161B22),
)

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E9FB),
    onPrimaryContainer = Color(0xFF0A3A63),
    secondary = Color(0xFF2478B8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEEFA),   // 选中 chip 底色：浅蓝（原来是默认淡紫）
    onSecondaryContainer = Color(0xFF06304A),
    tertiary = Color(0xFF00897B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCBEAE5),
    onTertiaryContainer = Color(0xFF00382F),
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF11151A),
    surface = Color.White,
    onSurface = Color(0xFF11151A),
    surfaceVariant = Color(0xFFEAF0F7),       // 卡片/标签底：浅蓝灰（原来是默认淡紫）
    onSurfaceVariant = Color(0xFF47525E),
    outline = Color(0xFFC4CDD6),
    outlineVariant = Color(0xFFDDE4EC),
    error = Color(0xFFD32F2F),
    onError = Color.White,
    errorContainer = Color(0xFFFBE0E0),
    onErrorContainer = Color(0xFF5F1414),
    // 新版 M3 Card/NavigationBar 用的是 surfaceContainer* 家族，不填会回落到默认淡紫 —— 这就是"发紫"真根因
    surfaceTint = BrandBlue,
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDDE3EA),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBFCFE),
    surfaceContainer = Color(0xFFF3F6FA),
    surfaceContainerHigh = Color(0xFFEEF2F7),
    surfaceContainerHighest = Color(0xFFE9EEF4),
    inverseSurface = Color(0xFF2B3138),
    inverseOnSurface = Color(0xFFF1F4F8),
)

/** 供页面直接引用的语义色（不依赖 M3 色槽的部分） */
object SeedHubColors {
    val rating = RatingGold
    val stored = StoredGreen
    val scrimPill = Color(0xCC000000)
}

@Composable
fun SeedHubTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = SeedHubTypography,
        content = content
    )
}
