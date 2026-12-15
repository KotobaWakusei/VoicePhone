package dev.ygkali.vocalchat.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ygkali.vocalchat.AppSettingsRepository
import dev.ygkali.vocalchat.studio.CallScreen
import dev.ygkali.vocalchat.studio.StudioViewModel

/**
 * M3/M5 主导航壳：会话列表 ⇄ 聊天页 ⇄ 通话页 ⇄ 设置 ⇄ 角色人设 ⇄ 记忆 六路由。
 * 用 rememberSaveable 存路由，转屏不丢。通话页复用 M2 的 CallScreen（自带权限请求）。
 */
@Composable
fun ChatHost(studio: StudioViewModel, modifier: Modifier = Modifier) {
    val chat: ChatViewModel = viewModel()
    LaunchedEffect(chat, studio) { ChatWiring.bind(chat, studio) }

    var route by rememberSaveable { mutableStateOf(ChatRoute.SESSIONS) }
    var memoryPersonaId by rememberSaveable { mutableStateOf("") }
    var memoryBack by rememberSaveable { mutableStateOf(ChatRoute.SESSIONS) }
    var personaEditorBack by rememberSaveable { mutableStateOf(ChatRoute.SESSIONS) }
    // Live2D 立绘显隐：状态挂在 Host 层跨路由记忆，THREAD 页顶栏按钮切换（传参见 ChatThreadPage）
    var showLive2D by rememberSaveable { mutableStateOf(false) }

    fun openMemory(pid: String, back: ChatRoute) {
        memoryPersonaId = pid
        memoryBack = back
        route = ChatRoute.MEMORY
    }

    fun currentPersonaId(): String {
        val s = chat.sessions.firstOrNull { it.id == chat.activeSessionId }
        return s?.characterIds?.firstOrNull() ?: chat.personas.firstOrNull()?.id.orEmpty()
    }

    val dark = when (studio.theme) {
        AppSettingsRepository.ThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppSettingsRepository.ThemeMode.LIGHT -> false
        AppSettingsRepository.ThemeMode.DARK -> true
    }

    // 路由切换动画：ordinal 更大 = 前进（新页从右入、旧页往左出），更小 = 后退（反向）。
    // content 用 AnimatedContent 的 lambda 参数分发， outgoing 内容在过渡期内仍保持组合，
    // 记得 SaveableStateHolder 由 AnimatedContent 提供；CALL 的权限流程不受影响。
    ChatThemeContainer(dark = dark) {
    AnimatedContent(
        targetState = route,
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            (fadeIn(Motion.standardTween) +
                slideInHorizontally(Motion.standardTweenOffset) { if (forward) it / 10 else -it / 10 }) togetherWith
                (fadeOut(Motion.standardTween) +
                    slideOutHorizontally(Motion.standardTweenOffset) { if (forward) -it / 10 else it / 10 })
        },
        label = "ChatRoute",
    ) { current ->
        when (current) {
            ChatRoute.CALL -> CallScreen(
                vm = studio,
                onHangUp = { studio.stopCall(); route = ChatRoute.SESSIONS },
            )
            ChatRoute.THREAD -> ChatThreadPage(
                chat = chat,
                onBack = { chat.backToList(); route = ChatRoute.SESSIONS },
                onOpenCall = { route = ChatRoute.CALL },
                onOpenMemory = { openMemory(currentPersonaId(), ChatRoute.THREAD) },
                showLive2D = showLive2D,
                onToggleLive2D = { showLive2D = !showLive2D },
            )
            ChatRoute.SETTINGS -> ChatSettingsPage(
                studio = studio,
                chat = chat,
                onBack = { route = ChatRoute.SESSIONS },
                onOpenCall = { route = ChatRoute.CALL },
                onOpenPersonaEditor = { personaEditorBack = ChatRoute.SETTINGS; route = ChatRoute.PERSONA_EDITOR },
                onOpenNews = { route = ChatRoute.NEWS },
            )
            ChatRoute.MEMORY -> MemoryPage(
                chat = chat,
                personaId = memoryPersonaId.ifBlank { chat.personas.firstOrNull()?.id.orEmpty() },
                onBack = { route = memoryBack },
            )
            ChatRoute.PERSONA_EDITOR -> PersonaEditorPage(
                chat = chat,
                studio = studio,
                onBack = { route = personaEditorBack },
            )
            ChatRoute.NEWS -> MikuNewsPage(
                onBack = { route = ChatRoute.SETTINGS },
            )
            ChatRoute.SESSIONS -> SessionsPage(
                chat = chat,
                onOpenSettings = { route = ChatRoute.SETTINGS },
                onOpenCall = { route = ChatRoute.CALL },
                onOpenMemory = { pid -> openMemory(pid, ChatRoute.SESSIONS) },
            )
        }
    }
    }
}

enum class ChatRoute { SESSIONS, THREAD, CALL, SETTINGS, MEMORY, PERSONA_EDITOR, NEWS }