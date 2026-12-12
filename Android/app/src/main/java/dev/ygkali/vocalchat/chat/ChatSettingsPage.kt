package dev.ygkali.vocalchat.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ygkali.vocalchat.studio.StudioViewModel

/**
 * M3 设置页（纯本地）：语音/通话行为开关 + 服务器入口（M4 将替换为模型下载管理）。
 * 现阶段只暴露已有 StudioViewModel 的 LLM/ASR 配置入口，砍掉云端 ASR。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSettingsPage(
    studio: StudioViewModel,
    onBack: () -> Unit,
    onOpenCall: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenCall) { Icon(Icons.Outlined.Call, "通话") }
                },
            )
        },
    ) { padding ->
        Surface(Modifier.fillMaxSize().padding(padding), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("关于", style = MaterialTheme.typography.titleMedium)
                ListItem(headlineContent = { Text("VocalChat") },
                    supportingContent = { Text("纯本地语音聊天 · M3 骨架\n模型管理（一键下载）在 M4 接入") })
                Text("数据", style = MaterialTheme.typography.titleMedium)
                ListItem(headlineContent = { Text("聊天记录") },
                    supportingContent = { Text("保存在本机应用私有目录，不联网上传") })
            }
        }
    }
}
