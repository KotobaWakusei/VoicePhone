package dev.ygkali.vocalchat.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.ygkali.vocalchat.llm.LlmRuntime
import dev.ygkali.vocalchat.studio.StudioViewModel
import dev.ygkali.vocalchat.studio.official.OfficialVoiceCatalog
import dev.ygkali.vocalchat.studio.official.OfficialVoiceInstaller
import kotlinx.coroutines.launch

/**
 * M4/M5 设置页：本地模型管理（一键下载 / 进度 / 状态）+ 语音转文字说明 + 角色人设入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSettingsPage(
    studio: StudioViewModel,
    chat: ChatViewModel,
    onBack: () -> Unit,
    onOpenCall: () -> Unit,
    onOpenPersonaEditor: () -> Unit,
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
                Text("本地大模型", style = MaterialTheme.typography.titleMedium)
                val ready = LlmRuntime.isModelReady()
                ListItem(
                    headlineContent = { Text("Qwen2.5-1.5B（Q4 量化）") },
                    supportingContent = {
                        Text(if (ready) "已就绪 · 断网可用，回复走本地推理"
                        else "约 1.1GB · 下载后离线可用，聊天/语音转文字全程不出手机")
                    },
                    trailingContent = {
                        when {
                            chat.isDownloading -> CircularProgressIndicator(
                                Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            ready -> Text("✓", color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium)
                            else -> Button(
                                onClick = { chat.downloadModel() },
                                enabled = !chat.isDownloading,
                                colors = ButtonDefaults.buttonColors(),
                            ) { Text("下载") }
                        }
                    },
                )
                if (chat.isDownloading) {
                    Column {
                        LinearProgressIndicator(
                            progress = { chat.downloadProgress },
                            Modifier.fillMaxWidth().height(6.dp),
                        )
                        Text(
                            "下载中 ${(chat.downloadProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                Text("语音转文字", style = MaterialTheme.typography.titleMedium)
                val asrDir = dev.ygkali.vocalchat.AppSettingsRepository(
                    LocalContext.current
                ).asrLocalModelDir
                ListItem(
                    headlineContent = { Text("SenseVoice（本地）") },
                    supportingContent = {
                        Text(if (asrDir.isBlank()) "未配置模型目录——请在「通话模型」页选择 SenseVoice 模型后，语音条自动转文字"
                        else "已配置：$asrDir")
                    },
                )

                Text("角色人设", style = MaterialTheme.typography.titleMedium)
                ListItem(
                    headlineContent = { Text("角色人设卡") },
                    supportingContent = { Text("编辑初音未来 / 镜音连 / 镜音铃的人设、问候语与主题色，或新建自定义角色") },
                    trailingContent = { Text("›", style = MaterialTheme.typography.titleLarge) },
                    modifier = Modifier.clickable { onOpenPersonaEditor() },
                )

                Text("角色音色", style = MaterialTheme.typography.titleMedium)
                val appContext = LocalContext.current.applicationContext
                val voiceInstaller = remember {
                    OfficialVoiceInstaller(appContext).apply { onInstalled = { studio.refreshResources() } }
                }
                val voiceScope = rememberCoroutineScope()
                val installStates by voiceInstaller.states.collectAsState()
                val voiceCatalog = remember { runCatching { OfficialVoiceCatalog.load(appContext) }.getOrNull() }
                val installedVoices = remember(installStates) { voiceInstaller.installedRoles() }
                voiceCatalog?.roles?.forEach { role ->
                    val installState = installStates[role.id]
                    val phase = installState?.phase
                    val percent = installState?.percent
                    val errorText = installState?.error
                    val sizeMb = role.totalBytes / (1024 * 1024)
                    val resources = LocalContext.current.resources
                    ListItem(
                        headlineContent = { Text(role.displayName) },
                        supportingContent = {
                            when {
                                errorText != null -> Text(errorText.resolve(resources))
                                phase == OfficialVoiceInstaller.Phase.DOWNLOAD ->
                                    Text("下载中 ${percent ?: 0}% · 共约${sizeMb}MB，请保持网络畅通")
                                phase == OfficialVoiceInstaller.Phase.IMPORT -> {
                                    val detail = installState?.message?.resolve(resources)
                                    Text("导入中 ${percent ?: 70}%${if (detail.isNullOrBlank()) "" else " · $detail"}")
                                }
                                role.id in installedVoices -> Text("已安装 · 全程离线可用")
                                else -> Text("下载（约${sizeMb}MB）后，通话即可使用官方音色")
                            }
                        },
                        trailingContent = {
                            when {
                                phase != null -> TextButton(onClick = { voiceInstaller.cancel(role.id) }) { Text("取消") }
                                errorText != null -> Button(
                                    onClick = { voiceScope.launch { voiceInstaller.installRole(role.id) } },
                                ) { Text("重试") }
                                role.id in installedVoices -> TextButton(
                                    onClick = { voiceScope.launch { voiceInstaller.installRole(role.id, force = true) } },
                                ) { Text("重新导入") }
                                else -> Button(
                                    onClick = { voiceScope.launch { voiceInstaller.installRole(role.id) } },
                                ) { Text("下载") }
                            }
                        },
                    )
                    if (phase != null) {
                        LinearProgressIndicator(
                            progress = { (percent ?: 0) / 100f },
                            Modifier.fillMaxWidth().height(6.dp),
                        )
                    }
                }

                Text("关于", style = MaterialTheme.typography.titleMedium)
                ListItem(headlineContent = { Text("VocalChat") },
                    supportingContent = { Text("纯本地语音聊天 · 聊天记录保存在本机，不联网上传") })
            }
        }
    }
}