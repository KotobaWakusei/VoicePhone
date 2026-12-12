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
 * M3 主导航壳：会话列表 ⇄ 聊天页 ⇄ 通话页 ⇄ 设置 四路由。
 * 用 rememberSaveable 存路由，转屏不丢。通话页复用 M2 的 CallScreen（自带权限请求）。
 */
@Composable
fun ChatHost(studio: StudioViewModel, modifier: Modifier = Modifier) {
    val chat: ChatViewModel = viewModel()
    LaunchedEffect(chat, studio) { ChatWiring.bind(chat, studio) }

    var route by rememberSaveable { mutableStateOf(ChatRoute.SESSIONS) }
    when (route) {
        ChatRoute.CALL -> CallScreen(
            vm = studio,
            onHangUp = { studio.stopCall(); route = ChatRoute.SESSIONS },
        )
        ChatRoute.THREAD -> ChatThreadPage(
            chat = chat,
            onBack = { chat.backToList(); route = ChatRoute.SESSIONS },
            onOpenCall = { route = ChatRoute.CALL },
        )
        ChatRoute.SETTINGS -> ChatSettingsPage(
            studio = studio,
            chat = chat,
            onBack = { route = ChatRoute.SESSIONS },
            onOpenCall = { route = ChatRoute.CALL },
        )
        ChatRoute.SESSIONS -> SessionsPage(
            chat = chat,
            onOpenSettings = { route = ChatRoute.SETTINGS },
            onOpenCall = { route = ChatRoute.CALL },
        )
    }
}

enum class ChatRoute { SESSIONS, THREAD, CALL, SETTINGS }
