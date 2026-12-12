package dev.ygkali.vocalchat.chat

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

    fun openMemory(pid: String, back: ChatRoute) {
        memoryPersonaId = pid
        memoryBack = back
        route = ChatRoute.MEMORY
    }

    fun currentPersonaId(): String {
        val s = chat.sessions.firstOrNull { it.id == chat.activeSessionId }
        return s?.characterIds?.firstOrNull() ?: chat.personas.firstOrNull()?.id.orEmpty()
    }

    when (route) {
        ChatRoute.CALL -> CallScreen(
            vm = studio,
            onHangUp = { studio.stopCall(); route = ChatRoute.SESSIONS },
        )
        ChatRoute.THREAD -> ChatThreadPage(
            chat = chat,
            onBack = { chat.backToList(); route = ChatRoute.SESSIONS },
            onOpenCall = { route = ChatRoute.CALL },
            onOpenMemory = { openMemory(currentPersonaId(), ChatRoute.THREAD) },
        )
        ChatRoute.SETTINGS -> ChatSettingsPage(
            studio = studio,
            chat = chat,
            onBack = { route = ChatRoute.SESSIONS },
            onOpenCall = { route = ChatRoute.CALL },
            onOpenPersonaEditor = { personaEditorBack = ChatRoute.SETTINGS; route = ChatRoute.PERSONA_EDITOR },
        )
        ChatRoute.MEMORY -> MemoryPage(
            chat = chat,
            personaId = memoryPersonaId.ifBlank { chat.personas.firstOrNull()?.id.orEmpty() },
            onBack = { route = memoryBack },
        )
        ChatRoute.PERSONA_EDITOR -> PersonaEditorPage(
            chat = chat,
            onBack = { route = personaEditorBack },
        )
        ChatRoute.SESSIONS -> SessionsPage(
            chat = chat,
            onOpenSettings = { route = ChatRoute.SETTINGS },
            onOpenCall = { route = ChatRoute.CALL },
            onOpenMemory = { pid -> openMemory(pid, ChatRoute.SESSIONS) },
        )
    }
}

enum class ChatRoute { SESSIONS, THREAD, CALL, SETTINGS, MEMORY, PERSONA_EDITOR }