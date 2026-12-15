@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package dev.ygkali.vocalchat.chat

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ygkali.vocalchat.R
import dev.ygkali.vocalchat.core.i18n.UiText
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.delay

// GUI 重写：chat 侧配色统一收口到 ChatTheme（浅/深双调 + 跟随宿主亮暗）。
// 保留原名作为 @Composable 快捷 getter，避免改动下面几十处引用点；stylreply 等非组合函数改用参数传入。
private val PageBg: Color @Composable get() = ChatTheme.palette.bg
private val Purple: Color @Composable get() = ChatTheme.palette.accent
private val ItemBg: Color @Composable get() = ChatTheme.palette.card
private val InputBg: Color @Composable get() = ChatTheme.palette.inputBg
private val InkDark: Color @Composable get() = ChatTheme.palette.ink
private val InkSoft: Color @Composable get() = ChatTheme.palette.inkSoft
private val RecRed: Color @Composable get() = ChatTheme.palette.rec
private val BubbleOther: Color @Composable get() = ChatTheme.palette.bubbleOther
private val OnAccent: Color @Composable get() = ChatTheme.palette.onAccent

/** M11 内心戏：圆括号/全角括号包住的舞台指示（动作、内心活动）。 */
private val StageDir = Regex("[（(][^（）()\n]{1,40}[）)]")

/**
 * M11 内心戏（借鉴 Open-LLM-VTuber think_tag_prompt）：括号内的动作/内心话
 * 用浅色斜体渲染——读得出「语气」，但视觉上与正式台词分层；TTS 端 M9b 已剥。
 */
private fun styledReply(text: String, soft: Color): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in StageDir.findAll(text)) {
        append(text, last, m.range.first)
        withStyle(SpanStyle(color = soft, fontStyle = FontStyle.Italic)) { append(m.value) }
        last = m.range.last + 1
    }
    append(text, last, text.length)
}

@Composable
fun SessionsPage(
    chat: ChatViewModel,
    onOpenSettings: () -> Unit,
    onOpenCall: () -> Unit,
    onOpenMemory: (String) -> Unit = {},
) {
    val snackbar = rememberErrorSnackbar(chat)
    var showNewGroup by remember { mutableStateOf(false) }
    var showNewSingle by remember { mutableStateOf(false) }
    var fabsOpen by remember { mutableStateOf(false) }
    // M25 全局消息搜索（借鉴 SillyTavern 的 chat search）：顶栏放大镜展开搜索框
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val searchHits = remember(searchQuery, chat.messageVersion) {
        if (searchQuery.isBlank()) emptyList()
        else ChatSearch.search(chat.allMessages(), chat.sessions, chat.personas, searchQuery)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().background(chatBackgroundBrush()),
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    if (searchOpen) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("搜消息…", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text("VocalChat", fontWeight = FontWeight.Bold, color = InkDark)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                actions = {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    }) { Icon(Icons.Filled.Search, "搜索消息") }
                    IconButton(onClick = onOpenCall) { Icon(Icons.Outlined.Call, "通话") }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "设置") }
                },
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 子 FAB 菜单：淡入 + 纵向展开，收起时收缩回主键
                AnimatedVisibility(
                    visible = fabsOpen,
                    enter = fadeIn(tween(160)) + expandVertically(tween(220, easing = LinearOutSlowInEasing)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(140)),
                ) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("新建单聊", color = InkDark, style = MaterialTheme.typography.labelMedium)
                            FloatingActionButton(
                                onClick = {
                                    fabsOpen = false
                                    showNewSingle = true
                                },
                                containerColor = ItemBg,
                                contentColor = InkDark,
                                modifier = Modifier.size(44.dp),
                            ) { Icon(Icons.Outlined.Person, "新建单聊") }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("新建群聊", color = InkDark, style = MaterialTheme.typography.labelMedium)
                            FloatingActionButton(
                                onClick = {
                                    fabsOpen = false
                                    showNewGroup = true
                                },
                                containerColor = ItemBg,
                                contentColor = InkDark,
                                modifier = Modifier.size(44.dp),
                            ) { Icon(Icons.Filled.Add, "新建群聊") }
                        }
                    }
                }
                FloatingActionButton(
                    onClick = { fabsOpen = !fabsOpen },
                    containerColor = Purple,
                    contentColor = OnAccent,
                ) {
                    Icon(
                        if (fabsOpen) Icons.Filled.Close else Icons.Filled.Add,
                        if (fabsOpen) "收起" else "新建会话",
                    )
                }
            }
        },
    ) { padding ->
        if (searchOpen && searchQuery.isNotBlank()) {
            // M25 搜索结果列表：命中片段 + 发言人 + 会话标题；点击跳不出（仅查阅），后续可加跳转
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (searchHits.isEmpty()) {
                    item { Text("没有找到「$searchQuery」", color = InkSoft, style = MaterialTheme.typography.bodySmall) }
                }
                itemsIndexed(searchHits, key = { i, h -> "${h.sessionId}-${h.timestamp}-$i" }) { _, hit ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ItemBg),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "${hit.speakerName} · ${hit.sessionTitle}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSoft,
                            )
                            Text(hit.snippet, style = MaterialTheme.typography.bodyMedium, color = InkDark)
                        }
                    }
                }
            }
        } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(chat.sessions, key = { _, s -> s.id }) { index, s ->
                // 首次进按序错落滑入，滚动回来不重播（StaggerIn 内部 rememberSaveable）
                StaggerIn(index, modifier = Modifier.animateItem()) {
                    SessionItem(chat, s, onOpenMemory)
                }
            }
        }
        }
    }
    if (showNewGroup) NewGroupDialog(chat) { showNewGroup = false }
    if (showNewSingle) NewSingleDialog(chat) { showNewSingle = false }
}

@Composable
private fun SessionItem(chat: ChatViewModel, s: Session, onOpenMemory: (String) -> Unit = {}) {
    val firstPersona = chat.personas.firstOrNull { it.id == s.characterIds.firstOrNull() }
    val avatarBg = firstPersona?.let { Color(it.colorHex) } ?: Purple
    val last = chat.messages.lastOrNull { it.sessionId == s.id }
    val preview = when {
        last == null -> ""
        last.voicePath != null -> "[语音]"
        last.imageUri != null -> if (last.text.isNullOrBlank()) "[图片]" else last.text
        else -> last.text ?: ""
    }
    val time = formatTime(last?.timestamp ?: 0L)
    var menuOpen by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    // 长按菜单「进入角色记忆页」的目标角色：单聊=该角色；群聊=第一位角色
    val memoryPid = firstPersona?.id
    // 按压时整卡轻微缩放，替代生硬的瞬时反馈
    val pressInteraction = remember { MutableInteractionSource() }
    val pressed by pressInteraction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "sessionPress")
    Row(
        Modifier.fillMaxWidth()
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .shadow(2.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(ItemBg)
            .combinedClickable(
                interactionSource = pressInteraction,
                indication = LocalIndication.current,
                onClick = { chat.openSession(s.id) },
                onLongClick = { menuOpen = true },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            InitialAvatar(if (s.isGroup) s.title else firstPersona?.name ?: s.title, avatarBg, 44.dp)
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("角色记忆（${chat.memoriesOf(memoryPid ?: "").size} 条）") },
                    onClick = {
                        menuOpen = false
                        memoryPid?.let(onOpenMemory)
                    },
                )
                DropdownMenuItem(
                    text = { Text("导出会话") },
                    onClick = {
                        menuOpen = false
                        val md = chat.exportSession(s.id)
                        if (md != null) {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, md)
                                putExtra(Intent.EXTRA_SUBJECT, "${s.title} 对话记录")
                            }
                            ctx.startActivity(Intent.createChooser(intent, "导出 ${s.title}"))
                        }
                    },
                )
                DropdownMenuItem(
                    text = { Text("删除会话") },
                    onClick = {
                        menuOpen = false
                        chat.deleteSession(s.id)
                    },
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(s.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, color = InkDark)
            if (preview.isNotEmpty()) {
                Text(
                    preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (time.isNotEmpty()) {
            Text(time, style = MaterialTheme.typography.labelSmall, color = InkSoft)
        }
    }
}

/** 列表项首次进场：fadeIn + 轻微上滑，index*40ms 错落（封顶 400ms）；rememberSaveable 保证滚动回来不重播。 */
@Composable
internal fun StaggerIn(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val delayMs = (index * 40).coerceAtMost(400)
    AnimatedVisibility(
        visible = entered,
        modifier = modifier,
        enter = fadeIn(tween(260, delayMillis = delayMs)) +
            slideInVertically(tween(320, delayMillis = delayMs, easing = LinearOutSlowInEasing)) { it / 3 },
    ) { content() }
}

@Composable
private fun NewGroupDialog(chat: ChatViewModel, onDismiss: () -> Unit) {
    val selected = remember { mutableStateListOf<String>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建群聊") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                chat.personas.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (p.id in selected) selected.remove(p.id) else selected.add(p.id)
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(
                            checked = p.id in selected,
                            onCheckedChange = { on ->
                                if (on) selected.add(p.id) else selected.remove(p.id)
                            },
                        )
                        InitialAvatar(p.name, Color(p.colorHex), 32.dp, MaterialTheme.typography.labelMedium)
                        Text(p.name)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = {
                    chat.newGroup(selected.toList())
                    onDismiss()
                },
            ) { Text("创建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun NewSingleDialog(chat: ChatViewModel, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建单聊") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                chat.personas.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selected = if (selected == p.id) null else p.id }
                            .background(if (selected == p.id) ItemBg else Color.Transparent)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(
                            checked = selected == p.id,
                            onCheckedChange = { on -> selected = if (on) p.id else null },
                        )
                        InitialAvatar(p.name, Color(p.colorHex), 32.dp, MaterialTheme.typography.labelMedium)
                        Text(p.name)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected != null,
                onClick = {
                    chat.newSingle(selected!!)
                    onDismiss()
                },
            ) { Text("创建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun ChatThreadPage(
    chat: ChatViewModel,
    onBack: () -> Unit,
    onOpenCall: () -> Unit,
    onOpenMemory: () -> Unit = {},
    showLive2D: Boolean = false,
    onToggleLive2D: () -> Unit = {},
) {
    val session = chat.sessions.firstOrNull { it.id == chat.activeSessionId }
    val snackbar = rememberErrorSnackbar(chat)
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var recording by remember { mutableStateOf(false) }
    var recordSecs by remember { mutableIntStateOf(0) }
    var playingPath by remember { mutableStateOf<String?>(null) }
    // 页面打开时已存在的消息视为历史，不播进场动画；之后新增的才淡入上滑
    val initialMessageIds = remember { chat.messages.map { it.id }.toHashSet() }
    val context = LocalContext.current
    val recordPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            chat.interruptReply()
            if (chat.voiceRecorder?.start() == true) {
                recording = true
                recordSecs = 0
            }
        }
    }

    // 看图（M5 任务 D）：选图 → 压缩 → 云端 VL 回复；点「+」时输入框已有的文字先作为图片附言
    var pendingCaption by remember { mutableStateOf("") }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val caption = pendingCaption
        pendingCaption = ""
        uri?.let { chat.sendImage(it.toString(), caption) }
    }

    BackHandler(enabled = recording) {
        chat.voiceRecorder?.cancel()
        recording = false
        recordSecs = 0
    }
    LaunchedEffect(recording) {
        while (recording) {
            delay(1000)
            recordSecs++
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            playingPath = chat.voicePlayer?.playingPath
            delay(300)
        }
    }
    LaunchedEffect(chat.messages.size) {
        if (chat.messages.isNotEmpty()) listState.animateScrollToItem(chat.messages.lastIndex)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().background(chatBackgroundBrush()),
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                title = {
                    Column {
                        Text(
                            session?.title ?: "聊天",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = InkDark,
                        )
                        Text("在线 · 本地引擎", style = MaterialTheme.typography.labelSmall, color = InkSoft)
                    }
                },
                actions = {
                    // Live2D 立绘显隐切换：开启时图标高亮主题紫
                    IconButton(onClick = onToggleLive2D) {
                        Icon(
                            Icons.Outlined.Face,
                            "Live2D 立绘",
                            tint = if (showLive2D) Purple else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = onOpenMemory) { Icon(Icons.Outlined.Person, "记忆") }
                    IconButton(onClick = onOpenCall) { Icon(Icons.Outlined.Call, "通话") }
                },
            )
        },
        bottomBar = {
            Column {
                // 「正在输入」提示：淡入展开 / 收起，避免生硬跳变
                AnimatedVisibility(
                    visible = chat.isReplying,
                    enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(140)),
                ) { TypingDots() }
                InputBar(
                    input = input,
                    onInput = { input = it },
                    onPickImage = if (chat.visionEnabled) {
                        {
                            if (chat.visionApiKey.isBlank()) {
                                chat.promptVisionNeedKey()
                            } else {
                                pendingCaption = input.trim()
                                input = ""
                                pickImage.launch("image/*")
                            }
                        }
                    } else null,
                    onSend = {
                        val body = input.trim()
                        if (body.isNotEmpty()) {
                            chat.sendText(body)
                            input = ""
                        }
                    },
                    recording = recording,
                    recordSecs = recordSecs,
                    onMic = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                            != PackageManager.PERMISSION_GRANTED
                        ) {
                            recordPermission.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            val rec = chat.voiceRecorder
                            if (!recording) {
                                chat.interruptReply()
                                if (rec?.start() == true) {
                                    recording = true
                                    recordSecs = 0
                                }
                            } else {
                                val path = rec?.recordingPath
                                val sec = rec?.stop() ?: 0
                                recording = false
                                recordSecs = 0
                                if (sec > 0 && path != null) chat.sendVoice(path, sec)
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(chat.messages, key = { it.id }) { m ->
                    // 新消息淡入上滑；历史消息直接显示不重播；animateItem 让插入/移动顺滑
                    var shown by rememberSaveable { mutableStateOf(m.id in initialMessageIds) }
                    LaunchedEffect(Unit) { shown = true }
                    AnimatedVisibility(
                        visible = shown,
                        modifier = Modifier.animateItem(),
                        enter = fadeIn(tween(220)) +
                            slideInVertically(tween(260, easing = LinearOutSlowInEasing)) { it / 4 },
                    ) {
                        MessageRow(
                            chat = chat,
                            m = m,
                            group = session?.isGroup == true,
                            playing = m.voicePath != null && playingPath == m.voicePath,
                            onTogglePlay = { path ->
                                playingPath = if (chat.voicePlayer?.toggle(path) == true) path else null
                            },
                        )
                    }
                }
            }
            // Live2D 立绘覆盖层：默认隐藏，顶栏按钮切换淡入淡出；
            // padding 取自 Scaffold（含顶栏/输入区），overlay 不遮挡输入框
            AnimatedVisibility(
                visible = showLive2D,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180)),
            ) {
                Live2DPage(
                    chat = chat,
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
            }
        }
    }
}

@Composable
private fun MessageRow(
    chat: ChatViewModel,
    m: ChatMessage,
    group: Boolean,
    playing: Boolean,
    onTogglePlay: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingText by remember { mutableStateOf("") }
    val persona = if (m.isMine) null else chat.personas.firstOrNull { it.id == m.senderId }
    val bubbleColor = if (m.isMine) Purple else BubbleOther
    val contentColor = if (m.isMine) OnAccent else InkDark
    Row(Modifier.fillMaxWidth()) {
        if (!m.isMine && group) {
            InitialAvatar(persona?.name ?: "·", persona?.let { Color(it.colorHex) } ?: Purple, 28.dp,
                MaterialTheme.typography.labelMedium)
        }
        Column(
            Modifier.weight(1f),
            horizontalAlignment = if (m.isMine) Alignment.End else Alignment.Start,
        ) {
            if (!m.isMine && group) {
                Text(
                    persona?.name ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                )
            }
            Box {
                Column(
                    // 不对称圆角：收尾的小圆角贴向发言者一侧，气泡更有方向感
                    Modifier.clip(
                        if (m.isMine) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
                        else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
                    )
                        .background(bubbleColor)
                        .combinedClickable(onClick = {}, onLongClick = { menuOpen = true }),
                ) {
                    val path = m.voicePath
                    when {
                        path != null ->
                            VoiceContent(path, m.voiceDurationSec, m.isMine, playing) { onTogglePlay(path) }
                        m.imageUri != null -> ImageContent(m, contentColor)
                        else -> Text(
                            styledReply(m.text ?: "", InkSoft),
                            color = contentColor,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }
                // M23 emoji 反应角标：贴在气泡右下角，有点击计数就显示
                val reactions = chat.reactionsOf(m.id)
                if (reactions.isNotEmpty()) {
                    ReactionBadge(reactions) { emoji -> chat.toggleReaction(m.id, emoji) }
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    // M23 加反应：六个常用 emoji
                    if (m.text?.isNotBlank() == true || m.voicePath != null || m.imageUri != null) {
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            listOf("👍", "❤️", "😂", "😮", "😢", "🔥").forEach { emoji ->
                                Text(
                                    emoji,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            menuOpen = false
                                            chat.toggleReaction(m.id, emoji)
                                        }
                                        .padding(6.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                    if (m.text?.isNotBlank() == true) {
                        // M13 复制（借鉴 Yume Companion message menu）
                        val ctx = LocalContext.current
                        DropdownMenuItem(
                            text = { Text("复制") },
                            onClick = {
                                menuOpen = false
                                m.text?.let {
                                    ctx.getSystemService(android.content.ClipboardManager::class.java)
                                        ?.setPrimaryClip(android.content.ClipData.newPlainText("chat", it))
                                }
                            },
                        )
                    }
                    // M15 编辑自己的文本消息（借鉴 Yume Companion message menu 的 edit）
                    if (m.isMine && m.voicePath == null) {
                        DropdownMenuItem(
                            text = { Text("编辑") },
                            onClick = {
                                menuOpen = false
                                editingText = m.text ?: ""
                                editingId = m.id
                            },
                        )
                    }
                    if (!m.isMine && m.text?.isNotBlank() == true) {
                        // M13 重新生成：删除本条及之后，以最后一条用户消息重发
                        DropdownMenuItem(
                            text = { Text("重新生成") },
                            onClick = {
                                menuOpen = false
                                chat.regenerateFrom(m.id)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("删除") },
                        onClick = {
                            menuOpen = false
                            chat.deleteMessage(m.id)
                        },
                    )
                }
            }
        }
    }

    // M15 编辑对话框：改自己的文本消息
    if (editingId == m.id) {
        AlertDialog(
            onDismissRequest = { editingId = null },
            confirmButton = {
                TextButton(onClick = {
                    chat.editMessage(m.id, editingText)
                    editingId = null
                }) { Text("保存", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { editingId = null }) { Text("取消") } },
            title = { Text("编辑消息", fontWeight = FontWeight.Bold, color = InkDark) },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { editingText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 6,
                )
            },
        )
    }
}

/**
 * M23 emoji 反应角标：贴在气泡边缘的小胶囊（emoji × 计数），点一下 = toggle 计数。
 * 参照 Yume Companion / IM 常见样式：白底圆角胶囊 + 描边。
 */
@Composable
private fun ReactionBadge(reactions: Map<String, Int>, onToggle: (String) -> Unit) {
    Row(
        Modifier
            .offset(x = 6.dp, y = (-4).dp)
            .clip(RoundedCornerShape(12.dp))
            .background(BubbleOther)
            .border(1.dp, InkSoft.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        reactions.entries.sortedByDescending { it.value }.forEach { (emoji, count) ->
            Text(
                if (count > 1) "$emoji $count" else emoji,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.clickable { onToggle(emoji) },
            )
        }
    }
}

/** 图片消息气泡（M5 任务 D）：缩略图 + 可选附言；看图走云端 VL，带「云端」小标记。 */
@Composable
private fun ImageContent(m: ChatMessage, tint: Color) {
    val thumb = remember(m.imageUri) { m.imageUri?.let { VisionClient.loadThumb(it) } }
    Column(Modifier.padding(8.dp)) {
        thumb?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = stringResource(R.string.vision_pick_image),
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).widthIn(max = 220.dp),
            )
        }
        m.text?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                color = tint,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
            )
        }
        Text(
            stringResource(R.string.vision_tag),
            color = tint.copy(alpha = 0.65f),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
        )
    }
}

@Composable
private fun VoiceContent(
    path: String,
    durationSec: Int,
    mine: Boolean,
    playing: Boolean,
    onToggle: () -> Unit,
) {
    val tint = if (mine) OnAccent else Purple
    Row(
        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 播放键按压回缩，替代瞬时点击
        val playInteraction = remember { MutableInteractionSource() }
        val playPressed by playInteraction.collectIsPressedAsState()
        val playScale by animateFloatAsState(if (playPressed) 0.85f else 1f, label = "playPress")
        Box(
            Modifier.size(30.dp)
                .graphicsLayer { scaleX = playScale; scaleY = playScale }
                .clip(CircleShape)
                .background(tint.copy(alpha = if (mine) 0.25f else 0.12f))
                .clickable(interactionSource = playInteraction, indication = null, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            if (playing) {
                StopGlyph(tint, Modifier.size(12.dp))
            } else {
                Icon(Icons.Filled.PlayArrow, "播放", tint = tint, modifier = Modifier.size(18.dp))
            }
        }
        Waveform(path, tint, active = playing)
        Text("${durationSec}″", color = tint, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Waveform(seed: String, tint: Color, active: Boolean) {
    val heights = remember(seed) {
        val r = Random(seed.hashCode())
        List(8) { r.nextInt(8, 26) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        heights.forEachIndexed { i, h ->
            // 播放中才呼吸：相位由 seed+下标错开、幅度小不晃眼；静态列表保持安静
            val phase = (seed.hashCode() * 31 + i * 137).mod(880)
            WaveBar(h.dp, phase, tint, active)
        }
    }
}

@Composable
private fun WaveBar(height: Dp, phaseMs: Int, tint: Color, active: Boolean) {
    if (!active) {
        WaveBarBox(height, tint)
        return
    }
    val breath = rememberInfiniteTransition(label = "wavebar")
    val scale by breath.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(880, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
            initialStartOffset = StartOffset(phaseMs),
        ),
        label = "breath",
    )
    WaveBarBox(height * scale, tint)
}

@Composable
private fun WaveBarBox(height: Dp, tint: Color) {
    Box(Modifier.width(3.dp).height(height).clip(RoundedCornerShape(2.dp)).background(tint))
}

@Composable
private fun InputBar(
    input: String,
    onInput: (String) -> Unit,
    /** 看图「+」：非空才显示按钮（M5 任务 D，关开关即隐藏）。 */
    onPickImage: (() -> Unit)? = null,
    onSend: () -> Unit,
    recording: Boolean,
    recordSecs: Int,
    onMic: () -> Unit,
) {
    Surface(color = InputBg) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onPickImage != null && !recording) {
                IconButton(onClick = onPickImage) {
                    Icon(Icons.Filled.Add, stringResource(R.string.vision_pick_image), tint = InkSoft)
                }
            }
            if (recording) {
                Text(
                    "录音中… ${recordSecs}s",
                    color = RecRed,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            } else {
                TextField(
                    value = input,
                    onValueChange = onInput,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("说点什么…") },
                    shape = RoundedCornerShape(22.dp),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = BubbleOther,
                        unfocusedContainerColor = BubbleOther,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
            }
            // 发送键：有文字且非录音时淡入展开，按压缩放反馈
            AnimatedVisibility(
                visible = !recording && input.isNotBlank(),
                enter = fadeIn(tween(150)) + expandHorizontally(tween(200)),
                exit = shrinkHorizontally(tween(180)) + fadeOut(tween(120)),
            ) {
                val sendInteraction = remember { MutableInteractionSource() }
                val sendPressed by sendInteraction.collectIsPressedAsState()
                val sendScale by animateFloatAsState(if (sendPressed) 0.88f else 1f, label = "sendPress")
                Box(
                    Modifier.size(40.dp)
                        .graphicsLayer { scaleX = sendScale; scaleY = sendScale }
                        .clip(CircleShape)
                        .background(Purple)
                        .clickable(interactionSource = sendInteraction, indication = null, onClick = onSend),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, "发送", tint = OnAccent, modifier = Modifier.size(20.dp))
                }
            }
            MicButton(recording, onMic)
        }
    }
}

/** 麦克风键：按压 0.9 缩放；录音时外圈红光环呼吸（drawBehind 在裁剪之前，光圈可溢出按钮边界）。 */
@Composable
private fun MicButton(recording: Boolean, onMic: () -> Unit) {
    if (recording) {
        val pulse = rememberInfiniteTransition(label = "recPulse")
        val ringScale by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 1.45f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearOutSlowInEasing)),
            label = "ringScale",
        )
        val ringAlpha by pulse.animateFloat(
            initialValue = 0.4f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearOutSlowInEasing)),
            label = "ringAlpha",
        )
        MicButtonContent(recording, ringScale, ringAlpha, onMic)
    } else {
        MicButtonContent(recording, 1f, 0f, onMic)
    }
}

@Composable
private fun MicButtonContent(recording: Boolean, ringScale: Float, ringAlpha: Float, onMic: () -> Unit) {
    val micInteraction = remember { MutableInteractionSource() }
    val micPressed by micInteraction.collectIsPressedAsState()
    val micScale by animateFloatAsState(if (micPressed) 0.9f else 1f, label = "micPress")
    val recColor = RecRed  // drawBehind 的 lambda 非组合，先把 @Composable 颜色取出
    Box(
        Modifier.size(46.dp)
            .drawBehind {
                if (recording && ringAlpha > 0f) {
                    drawCircle(recColor.copy(alpha = ringAlpha), radius = size.minDimension / 2f * ringScale)
                }
            }
            .graphicsLayer { scaleX = micScale; scaleY = micScale }
            .clip(CircleShape)
            .background(if (recording) recColor else Purple)
            .clickable(interactionSource = micInteraction, indication = null, onClick = onMic),
        contentAlignment = Alignment.Center,
    ) {
        if (recording) StopGlyph(OnAccent, Modifier.size(15.dp)) else MicGlyph(OnAccent, Modifier.size(24.dp))
    }
}

@Composable
private fun TypingDots() {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(
        Modifier.padding(start = 16.dp, top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(3) { i ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse, initialStartOffset = StartOffset(i * 220)),
                label = "dot$i",
            )
            // 与透明度同拍同错落的小幅上跳，三点错落跳动
            val jump by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse, initialStartOffset = StartOffset(i * 220)),
                label = "jump$i",
            )
            Box(
                Modifier.size(8.dp)
                    .graphicsLayer { translationY = -jump * 3.dp.toPx() }
                    .clip(CircleShape)
                    .background(Purple.copy(alpha = alpha)),
            )
        }
    }
}

@Composable
private fun InitialAvatar(label: String, bg: Color, size: Dp, style: TextStyle = MaterialTheme.typography.titleMedium) {
    // 同色系对角渐变：左上提亮、右下压暗，纯色头像更有温度
    val brush = remember(bg) { Brush.linearGradient(listOf(shade(bg, 1.10f), shade(bg, 0.82f))) }
    Box(Modifier.size(size).clip(CircleShape).background(brush), contentAlignment = Alignment.Center) {
        Text(
            if (label.isEmpty()) "·" else label.take(1),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            style = style,
        )
    }
}

@Composable
private fun MicGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val line = w * 0.08f
        val cx = w / 2f
        drawRoundRect(
            color = tint,
            topLeft = Offset(cx - w * 0.17f, h * 0.10f),
            size = Size(w * 0.34f, h * 0.40f),
            cornerRadius = CornerRadius(w * 0.17f, w * 0.17f),
        )
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - w * 0.26f, h * 0.24f),
            size = Size(w * 0.52f, h * 0.44f),
            style = Stroke(width = line, cap = StrokeCap.Round),
        )
        drawLine(tint, Offset(cx, h * 0.68f), Offset(cx, h * 0.88f), strokeWidth = line, cap = StrokeCap.Round)
        drawLine(tint, Offset(cx - w * 0.16f, h * 0.88f), Offset(cx + w * 0.16f, h * 0.88f), strokeWidth = line, cap = StrokeCap.Round)
    }
}

@Composable
private fun StopGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRoundRect(color = tint, cornerRadius = CornerRadius(size.width * 0.2f, size.width * 0.2f))
    }
}

@Composable
private fun rememberErrorSnackbar(chat: ChatViewModel): SnackbarHostState {
    val state = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var shown by remember { mutableStateOf<UiText?>(null) }
    LaunchedEffect(chat.error) {
        val e = chat.error ?: return@LaunchedEffect
        if (e !== shown) {
            shown = e
            state.showSnackbar(e.resolve(resources), withDismissAction = true)
        }
    }
    return state
}

/** 同色系明暗 shade() 已上移到 chat/ChatTheme.kt（公开共享，供 ChatTheme 与各 chat 页面复用）。 */

private fun formatTime(ts: Long): String {
    if (ts <= 0L) return ""
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ts }
    val pattern = if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    ) "HH:mm" else "MM-dd"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ts))
}
