package dev.ygkali.vocalchat.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ygkali.vocalchat.BuildConfig
import dev.ygkali.vocalchat.R
import dev.ygkali.vocalchat.llm.LlmRuntime
import dev.ygkali.vocalchat.studio.SectionLabel
import dev.ygkali.vocalchat.studio.StudioViewModel
import dev.ygkali.vocalchat.studio.official.OfficialVoiceCatalog
import dev.ygkali.vocalchat.studio.official.OfficialVoiceInstaller
import kotlinx.coroutines.launch

/** 官方角色的「人话」介绍：与 ChatViewModel 内置人设保持同一性格口径，只写常识，不编参数。 */
private val voiceRoleIntro = mapOf(
    "miku" to "虚拟歌姬的代名词，双马尾的元气少女，音色清亮活泼。",
    "len" to "少年音，直率爽朗、重情义，带点小臭屁。",
    "rin" to "少女音，元气俏皮、爱恶作剧，和连是一对镜像搭档。",
)

/** 开源仓库主页：关于组内可点击跳转。 */
private const val REPO_URL = "https://github.com/KotobaWakusei/VoicePhone"

/**
 * M4/M5 设置页：卡片分组版式——本地大模型 / 语音转文字 / 角色人设 / 角色音色 / 关于。
 * 每组与每个条目都带「人话」说明：这条设置干什么、开了会怎样、不开会怎样。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSettingsPage(
    studio: StudioViewModel,
    chat: ChatViewModel,
    onBack: () -> Unit,
    onOpenCall: () -> Unit,
    onOpenPersonaEditor: () -> Unit,
    onOpenNews: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenCall) { Icon(Icons.Outlined.Call, "通话") }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Surface(Modifier.fillMaxSize().padding(padding), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SettingsSection(
                    title = "本地大模型",
                    description = "聊天回复的「大脑」：下载到手机后，回复优先在本机推理，断网也能聊；不下载则只能靠云端 LLM API 兜底（未配置时收不到回复）。",
                ) {
                    val ready = LlmRuntime.isModelReady()
                    ListItem(
                        headlineContent = { Text("Qwen2.5-1.5B（Q4 量化）") },
                        supportingContent = {
                            Text(if (ready) "已就绪 · 聊天回复在手机本地生成，断网可用，对话不出手机"
                            else "约 1.1GB · 从 ModelScope 下载（国内 CDN，支持断点续传）；下载后聊天回复走本地推理，全程离线可用")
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
                        colors = transparentListItem(),
                    )
                    if (chat.isDownloading) {
                        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                            LinearProgressIndicator(
                                progress = { chat.downloadProgress },
                                Modifier.fillMaxWidth().height(6.dp),
                            )
                            Text(
                                "下载中 ${(chat.downloadProgress * 100).toInt()}% · 可以离开这个页面，下载在后台继续",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }

                SettingsSection(
                    title = "语音转文字",
                    description = "把语音条变成文字，角色才能「听到」你说的话。识别在本机完成，录音不出手机。",
                ) {
                    val asrDir = dev.ygkali.vocalchat.AppSettingsRepository(
                        LocalContext.current
                    ).asrLocalModelDir
                    ListItem(
                        headlineContent = { Text("SenseVoice（本地）") },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(if (asrDir.isBlank())
                                    "未配置模型目录——语音条不会被转成文字，角色也无法回复语音消息。到全局设置「语音识别（ASR）」里填好本地模型目录即可启用。"
                                else
                                    "已配置 · 语音条会自动转成文字并触发回复；录音只在本机解码，不上传。")
                                if (asrDir.isNotBlank()) {
                                    Text(
                                        asrDir,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        colors = transparentListItem(),
                    )
                }

                SettingsSection(
                    title = stringResource(R.string.vision_section_title),
                    description = stringResource(R.string.vision_section_desc),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.vision_enable), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.vision_enable_support),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = chat.visionEnabled, onCheckedChange = { chat.setVisionEnabled(it) })
                    }
                    if (chat.visionEnabled) {
                        Column(
                            Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = chat.visionApiKey,
                                onValueChange = { chat.setVisionApiKey(it) },
                                label = { Text(stringResource(R.string.vision_api_key)) },
                                supportingText = { Text(stringResource(R.string.vision_api_key_support)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = chat.visionBaseUrl,
                                onValueChange = { chat.setVisionBaseUrl(it) },
                                label = { Text(stringResource(R.string.vision_base_url)) },
                                supportingText = { Text(stringResource(R.string.vision_base_url_support)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = chat.visionModel,
                                onValueChange = { chat.setVisionModel(it) },
                                label = { Text(stringResource(R.string.vision_model)) },
                                supportingText = { Text(stringResource(R.string.vision_model_support)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                SettingsSection(
                    title = "角色人设",
                    description = "决定每个角色的性格、语气与开场白，聊天回复会照着人设来；内置角色可改，也能新建自己的角色。",
                ) {
                    ListItem(
                        headlineContent = { Text("角色人设卡") },
                        supportingContent = { Text("编辑初音未来 / 镜音连 / 镜音铃的人设、问候语与主题色，或新建自定义角色") },
                        trailingContent = { Text("›", style = MaterialTheme.typography.titleLarge) },
                        modifier = Modifier.clickable { onOpenPersonaEditor() },
                        colors = transparentListItem(),
                    )
                }

                SettingsSection(
                    title = "角色音色",
                    description = "给角色配一副「嗓子」：下载官方音色包后，通话时角色用对应音色说话，下载完全程离线可用。",
                ) {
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
                        val statusText = when {
                            errorText != null -> errorText.resolve(resources)
                            phase == OfficialVoiceInstaller.Phase.DOWNLOAD ->
                                "下载中 ${percent ?: 0}% · 共约${sizeMb}MB，请保持网络畅通"
                            phase == OfficialVoiceInstaller.Phase.IMPORT -> {
                                val detail = installState?.message?.resolve(resources)
                                "导入中 ${percent ?: 70}%${if (detail.isNullOrBlank()) "" else " · $detail"}"
                            }
                            role.id in installedVoices -> "已安装 · 全程离线可用"
                            else -> "下载（约${sizeMb}MB）后，通话即可使用官方音色"
                        }
                        ListItem(
                            headlineContent = { Text(role.displayName) },
                            supportingContent = {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        voiceRoleIntro[role.id].orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(statusText)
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
                            colors = transparentListItem(),
                        )
                        if (phase != null) {
                            LinearProgressIndicator(
                                progress = { (percent ?: 0) / 100f },
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
                                    .height(6.dp),
                            )
                        }
                    }
                }

                SettingsSection(
                    title = "角色语音回复",
                    description = "角色把文字回复合成语音播出来——「开口说话」的地基。未导入对应音色时自动跳过（只回文字）。",
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("语音回复", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "关闭后角色只回文字气泡，不出声",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = chat.voiceReplyEnabled, onCheckedChange = { chat.setVoiceReplyEnabled(it) })
                    }
                    if (chat.voiceReplyEnabled) {
                        Column(
                            Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "语速  ×" + "%.2f".format(chat.chatSpeed),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Slider(
                                value = chat.chatSpeed,
                                onValueChange = { chat.setChatSpeed(it) },
                                valueRange = 0.6f..1.65f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                SettingsSection(
                    title = "回复风格",
                    description = "给角色的回复定一个整体语气（M24，借鉴 SillyTavern 的风格预设）：每条回复的 system prompt 都会拼上对应指令。",
                ) {
                    var styleExpanded by remember { mutableStateOf(false) }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        ListItem(
                            headlineContent = { Text(chat.replyStyle.name) },
                            supportingContent = { Text(chat.replyStyle.desc) },
                            trailingContent = {
                                IconButton(onClick = { styleExpanded = !styleExpanded }) {
                                    Icon(
                                        if (styleExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                        "展开风格列表",
                                    )
                                }
                            },
                            colors = transparentListItem(),
                        )
                        if (styleExpanded) {
                            ReplyStyles.styles.forEach { st ->
                                ListItem(
                                    headlineContent = {
                                        Text(st.name, fontWeight = if (st.id == chat.replyStyleId) FontWeight.Bold else null)
                                    },
                                    supportingContent = { Text(st.desc) },
                                    trailingContent = {
                                        if (st.id == chat.replyStyleId) {
                                            Icon(Icons.Filled.Check, "已选", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    modifier = Modifier.clickable { chat.setReplyStyle(st.id) },
                                    colors = transparentListItem(),
                                )
                            }
                        }
                    }
                }

                SettingsSection(
                    title = stringResource(R.string.news_section_title),
                    description = stringResource(R.string.news_section_desc),
                ) {
                    val newsContext = LocalContext.current
                    var newsEnabled by remember { mutableStateOf(MikuNewsPrefs.isEnabled(newsContext)) }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.news_entry_title)) },
                        supportingContent = { Text(stringResource(R.string.news_entry_desc)) },
                        trailingContent = {
                            Switch(checked = newsEnabled, onCheckedChange = { checked ->
                                newsEnabled = checked
                                MikuNewsPrefs.setEnabled(newsContext, checked)
                            })
                        },
                        modifier = Modifier.clickable(enabled = newsEnabled) { onOpenNews() },
                        colors = transparentListItem(),
                    )
                }

                SettingsSection(
                    title = "关于",
                    description = "应用信息与开源仓库。",
                ) {
                    val uriHandler = LocalUriHandler.current
                    ListItem(
                        headlineContent = { Text("VocalChat") },
                        supportingContent = {
                            Text("纯本地语音聊天 · 聊天记录保存在本机，不联网上传\n版本 ${BuildConfig.VERSION_NAME}")
                        },
                        colors = transparentListItem(),
                    )
                    ListItem(
                        headlineContent = { Text("GitHub 仓库") },
                        supportingContent = { Text("项目主页与源码 · github.com/KotobaWakusei/VoicePhone") },
                        trailingContent = { Text("›", style = MaterialTheme.typography.titleLarge) },
                        modifier = Modifier.clickable { runCatching { uriHandler.openUri(REPO_URL) } },
                        colors = transparentListItem(),
                    )
                }
            }
        }
    }
}

/**
 * 一组设置：组标题（小字标签样式）+ 一句「人话」说明 + 圆角卡片容器。
 * 卡片背景 surfaceContainerLow、18dp 圆角、0.5dp outlineVariant 描边，与 StudioSurfaces 的分组卡风格协调。
 */
@Composable
private fun SettingsSection(
    title: String,
    description: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        SectionLabel(title)
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(vertical = 4.dp), content = content)
        }
    }
}

/** 卡片内的 ListItem 自身不再铺底色，露出卡片背景。 */
@Composable
private fun transparentListItem() = ListItemDefaults.colors(containerColor = Color.Transparent)
