package dev.ygkali.vocalchat.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 风格常量统一取自 ChatTheme.palette（深浅随宿主亮暗）
private val ItemBg: Color @Composable get() = ChatTheme.palette.card
private val Purple: Color @Composable get() = ChatTheme.palette.accent
private val InkDark: Color @Composable get() = ChatTheme.palette.ink
private val InkSoft: Color @Composable get() = ChatTheme.palette.inkSoft
private val OnAccent: Color @Composable get() = ChatTheme.palette.onAccent

private val DateFmt = SimpleDateFormat("yyyy/M/d HH:mm", Locale.CHINA)

/**
 * M7b 秘密日记 Tab：列表（倒序、锁定态打码）+「让 TA 写日记」悬浮按钮。
 * 解锁规则见 [DiaryStore]：最新 3 篇可读，更早的需角色新说 10 句解锁。
 */
@Composable
fun DiaryTab(chat: ChatViewModel, personaId: String, personaName: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rev by remember { mutableIntStateOf(0) }
    val diaries = remember(rev) { DiaryStore.load(context, personaId) }
    var generating by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<DiaryEntry?>(null) }

    // 当前会话该角色的累计发言数（解锁依据；无会话则 0）
    fun assistantCount(): Int = chat.messages.count { !it.isMine }

    Box(modifier.fillMaxSize()) {
        if (diaries.isEmpty() && !generating) {
            Column(
                Modifier.fillMaxSize().padding(bottom = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.Edit, null, tint = InkSoft)
                Text("还没有日记", color = InkSoft, style = MaterialTheme.typography.bodyMedium)
                Text("点右下角的笔，让 TA 给你写第一篇", color = InkSoft, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(diaries, key = { _, d -> d.id }) { index, d ->
                    val unlocked = DiaryStore.isUnlocked(diaries, index, d, assistantCount())
                    StaggerIn(index) {
                        Column(
                            Modifier.fillMaxWidth()
                                .shadow(2.dp, RoundedCornerShape(18.dp))
                                .background(ItemBg, RoundedCornerShape(18.dp))
                                .clickable(enabled = unlocked) { reading = d }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    d.title.ifBlank { "日记" },
                                    modifier = Modifier.weight(1f),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = InkDark,
                                    maxLines = 1,
                                )
                                if (!unlocked) {
                                    Icon(Icons.Outlined.Lock, null, tint = InkSoft)
                                }
                            }
                            Text(
                                DateFmt.format(Date(d.createdAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSoft,
                            )
                            if (unlocked) {
                                Text(
                                    d.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkDark,
                                    maxLines = 2,
                                )
                            } else {
                                Text(
                                    "继续和 TA 聊 ${DiaryStore.sentencesUntilUnlock(d, assistantCount())} 句解锁这一篇",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSoft,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (generating) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Purple)
                    Text("正在回忆你们的故事…", color = InkSoft, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        FloatingActionButton(
            onClick = {
                if (generating) return@FloatingActionButton
                generating = true
                errorMsg = null
                scope.launch {
                    val persona = chat.personas.firstOrNull { it.id == personaId }
                    val entry = DiaryGenerator.generate(
                        context = context,
                        personaId = personaId,
                        personaName = persona?.name ?: personaName ?: "TA",
                        personaPrompt = persona?.systemPrompt,
                        memories = chat.memoriesOf(personaId).map { it.text },
                        recentTopics = chat.messages.takeLast(10).mapNotNull { it.text }.joinToString("；").take(300).ifBlank { null },
                        assistantMsgCount = assistantCount(),
                    )
                    generating = false
                    if (entry == null) errorMsg = "日记没写成，检查本地模型是否就绪后重试"
                    else rev++
                }
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = Purple,
            contentColor = OnAccent,
        ) { Icon(Icons.Filled.Edit, "写日记") }
    }

    reading?.let { d ->
        AlertDialog(
            onDismissRequest = { reading = null },
            confirmButton = { TextButton(onClick = { reading = null }) { Text("合上") } },
            title = { Text(d.title.ifBlank { "日记" }, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(DateFmt.format(Date(d.createdAt)), style = MaterialTheme.typography.labelSmall, color = InkSoft)
                    Text(d.body, style = MaterialTheme.typography.bodyMedium)
                }
            },
        )
    }

    errorMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { errorMsg = null },
            confirmButton = { TextButton(onClick = { errorMsg = null }) { Text("好") } },
            title = { Text("写日记失败") },
            text = { Text(msg) },
        )
    }
}
