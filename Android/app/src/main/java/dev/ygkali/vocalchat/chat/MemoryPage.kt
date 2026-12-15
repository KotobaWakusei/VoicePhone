@file:OptIn(ExperimentalMaterial3Api::class)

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext

// 风格常量与 ChatScreens.kt 同值（各文件私有，不跨文件引用别人的 private 常量）
private val PageBg: Color @Composable get() = ChatTheme.palette.bg
private val Purple: Color @Composable get() = ChatTheme.palette.accent
private val ItemBg: Color @Composable get() = ChatTheme.palette.card
private val InkDark: Color @Composable get() = ChatTheme.palette.ink
private val InkSoft: Color @Composable get() = ChatTheme.palette.inkSoft
private val OnAccent: Color @Composable get() = ChatTheme.palette.onAccent

/**
 * M5 任务 C：角色长期记忆管理页。
 * 列表展示 chat.memoriesOf(personaId)，单条删除 / 顶栏「清空记忆」（AlertDialog 确认），空态友好文案。
 * 依赖任务 B 在 ChatViewModel 提供的 memoriesOf(pid) / deleteMemory(pid, mid) / clearMemories(pid)。
 */
@Composable
fun MemoryPage(chat: ChatViewModel, personaId: String, onBack: () -> Unit) {
    val persona = chat.personas.firstOrNull { it.id == personaId }
    val context = LocalContext.current
    // memoriesOf 返回普通 List 而非状态，用 rev 计数在删除/清空后触发重算
    var rev by remember { mutableIntStateOf(0) }
    val memories = remember(rev) { chat.memoriesOf(personaId) }
    var confirmClear by remember { mutableStateOf(false) }
    // M9c：手动添加记忆（文本 + 可选触发关键词，逗号分隔）
    var showAdd by remember { mutableStateOf(false) }
    var addText by remember { mutableStateOf("") }
    var addKeywords by remember { mutableStateOf("") }
    // M7b：记忆/日记双 Tab（0=记忆，1=日记）
    var tab by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = PageBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBg),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                title = {
                    Column {
                        Text(
                            persona?.let { "${it.name} 的记忆" } ?: "角色记忆",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = InkDark,
                        )
                        Text("共 ${memories.size} 条", style = MaterialTheme.typography.labelSmall, color = InkSoft)
                    }
                },
                actions = {
                    // M22：世界书模板一键导入
                    TextButton(onClick = {
                        WorldBookTemplates.items.forEach { chat.addMemory(personaId, it.text, it.keywords) }
                        rev++
                        Toast.makeText(context, "已导入 ${WorldBookTemplates.items.size} 条模板", Toast.LENGTH_SHORT).show()
                    }) { Text("模板") }
                    IconButton(onClick = { addText = ""; addKeywords = ""; showAdd = true }) {
                        Icon(Icons.Filled.Add, "添加记忆", tint = InkSoft)
                    }
                    IconButton(
                        enabled = memories.isNotEmpty(),
                        onClick = { confirmClear = true },
                    ) { Icon(Icons.Outlined.Delete, "清空记忆", tint = InkSoft) }
                },
            )
        },
    ) { padding ->
        // M7b：Tab 行（记忆 / 日记）
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("记忆" to 0, "日记" to 1).forEach { (label, idx) ->
                val selected = tab == idx
                Text(
                    label,
                    modifier = Modifier
                        .shadow(if (selected) 2.dp else 0.dp, RoundedCornerShape(14.dp))
                        .background(if (selected) Purple else ItemBg, RoundedCornerShape(14.dp))
                        .clickable { tab = idx }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    color = if (selected) OnAccent else InkSoft,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
        if (tab == 1) {
            DiaryTab(chat = chat, personaId = personaId, personaName = persona?.name)
            return@Scaffold
        }
        if (memories.isEmpty()) {
            Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "还没有记住关于你的事，多聊聊吧",
                    color = InkSoft,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(memories, key = { _, m -> m.id }) { index, m ->
                    // 与会话列表同款：卡片化 + 首次错落进场；animateItem 让删除后其余项顺滑归位
                    StaggerIn(index, modifier = Modifier.animateItem()) {
                        Row(
                            Modifier.fillMaxWidth()
                                .shadow(2.dp, RoundedCornerShape(18.dp))
                                .background(ItemBg, RoundedCornerShape(18.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(m.text, style = MaterialTheme.typography.bodyMedium, color = InkDark)
                                // M9c：触发式记忆显示关键词；常驻记忆显示「常驻」
                                Text(
                                    buildString {
                                        append(formatMemoryTime(m.timestamp))
                                        if (m.keywords.isNotEmpty()) {
                                            append("  ·  触发词：")
                                            append(m.keywords.joinToString("、"))
                                        } else {
                                            append("  ·  常驻")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSoft,
                                )
                            }
                            IconButton(onClick = {
                                chat.deleteMemory(personaId, m.id)
                                rev++
                            }) { Icon(Icons.Outlined.Delete, "删除", tint = InkSoft) }
                        }
                    }
                }
            }
        }
    }

    // M9c：手动添加记忆对话框
    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("添加记忆") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = addText,
                        onValueChange = { addText = it },
                        label = { Text("记忆内容") },
                        placeholder = { Text("如：用户在准备考研") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = addKeywords,
                        onValueChange = { addKeywords = it },
                        label = { Text("触发关键词（可选）") },
                        placeholder = { Text("逗号分隔，如：考研,复试；留空=常驻") },
                        singleLine = true,
                    )
                    Text(
                        "触发词非空时，仅当聊天提到关键词才把这条记忆告诉角色；留空则总是注入。",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = addText.isNotBlank(),
                    onClick = {
                        showAdd = false
                        chat.addMemory(
                            personaId, addText.trim(),
                            addKeywords.split(',', '，', '、').map { it.trim() }.filter { it.isNotEmpty() },
                        )
                        rev++
                    },
                ) { Text("添加", color = Purple) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("取消") }
            },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空记忆") },
            text = { Text("将删除${persona?.name ?: "该角色"}记下的全部长期记忆，且无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    chat.clearMemories(personaId)
                    rev++
                }) { Text("清空", color = Purple) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }
}

private fun formatMemoryTime(ts: Long): String =
    if (ts <= 0L) "" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
