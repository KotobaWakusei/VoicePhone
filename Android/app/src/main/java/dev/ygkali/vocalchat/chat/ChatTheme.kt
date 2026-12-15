package dev.ygkali.vocalchat.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * GUI 重写 · 统一配色系统（chat 侧）。
 * 之前 4 个页面（ChatScreens / DiaryTab / PersonaEditor / MemoryPage）各自硬编码一套
 * 浅紫 hex、且全不支持深色模式；studio 侧又是另一套 oklch 暖橙 MaterialTheme——两边不一致。
 * 这里把 chat 侧收拢为「主题紫 + 深浅双调」，跟随宿主 StudioTheme 的亮暗选择，
 * 头像渐变用角色 colorHex 驱动，让每个角色有自己的氛围色。
 */

@Immutable
data class ChatPalette(
    val bg: Color,          // 页面背景
    val bgTop: Color,       // 背景纵向渐变的顶部（微弱氛围光）
    val card: Color,        // 列表卡片 / 搜索卡 / 选中态淡紫
    val bubbleOther: Color, // 对方气泡、输入框底部
    val accent: Color,      // 主题紫：我的气泡、按钮、高亮
    val onAccent: Color,    // accent 之上的文字
    val accentDim: Color,   // accent 再淡一档（可选高亮点缀）
    val ink: Color,         // 主文字
    val inkSoft: Color,     // 次文字 / 说明 / 时间
    val inputBg: Color,     // 输入栏底色
    val rec: Color,         // 录音红
    val outline: Color,     // 描边 / 分隔线
)

private val Light = ChatPalette(
    bg = Color(0xFFF2F0FB),
    bgTop = Color(0xFFFBF9FF),
    card = Color(0xFFFFFFFF),
    bubbleOther = Color(0xFFFFFFFF),
    accent = Color(0xFF7C4DFF),
    onAccent = Color(0xFFFFFFFF),
    accentDim = Color(0xFFF1ECFE),
    ink = Color(0xFF1C1B1F),
    inkSoft = Color(0xFF6B6685),
    inputBg = Color(0xFFF3F0FB),
    rec = Color(0xFFE53935),
    outline = Color(0xFFE6E2F2),
)

private val Dark = ChatPalette(
    bg = Color(0xFF13101E),
    bgTop = Color(0xFF1D1832),
    card = Color(0xFF211C33),
    bubbleOther = Color(0xFF2B2444),
    accent = Color(0xFF9F7BFF),
    onAccent = Color(0xFF1B1238),
    accentDim = Color(0xFF2E2550),
    ink = Color(0xFFEDEAF8),
    inkSoft = Color(0xFFA79FC3),
    inputBg = Color(0xFF1B1730),
    rec = Color(0xFFFF6B6B),
    outline = Color(0xFF352D53),
)

private val LocalChatPalette = staticCompositionLocalOf { Light }

/** 当前 chat 配色（深浅随宿主亮暗）。 */
object ChatTheme {
    val palette: ChatPalette
        @Composable @ReadOnlyComposable get() = LocalChatPalette.current

    val isDark: Boolean
        @Composable @ReadOnlyComposable get() = LocalChatPalette.current === Dark
}

/** 把整棵 chat UI 包进配色（dark = 深色，由 ChatHost 依据宿主主题模式算好）。 */
@Composable
fun ChatThemeContainer(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    androidx.compose.runtime.CompositionLocalProvider(LocalChatPalette provides p, content = content)
}

/** 页面背景氛围渐变：顶部微光压到底色，比平涂更有层次。 */
@Composable
fun chatBackgroundBrush(): Brush = Brush.verticalGradient(
    listOf(ChatTheme.palette.bgTop, ChatTheme.palette.bg),
)

/** 头像对角渐变：同色系左上提亮、右下压暗；空值回落到主题紫。 */
fun personaBrush(colorHex: Long, fallback: Color): Brush {
    val base = if (colorHex == 0L) fallback else Color(colorHex)
    return Brush.linearGradient(listOf(shade(base, 1.10f), shade(base, 0.82f)))
}

/** 同色系明暗：按系数缩放 RGB（>1 提亮，<1 压暗），保持色相与透明度。 */
fun shade(c: Color, factor: Float): Color = Color(
    (c.red * factor).coerceIn(0f, 1f),
    (c.green * factor).coerceIn(0f, 1f),
    (c.blue * factor).coerceIn(0f, 1f),
    c.alpha,
)