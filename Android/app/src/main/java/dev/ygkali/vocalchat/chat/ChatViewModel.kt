package dev.ygkali.vocalchat.chat

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ygkali.vocalchat.R
import dev.ygkali.vocalchat.asr.AudioFileDecoder
import dev.ygkali.vocalchat.core.i18n.UiText
import dev.ygkali.vocalchat.llm.LlmClient
import dev.ygkali.vocalchat.llm.LlmRuntime
import dev.ygkali.vocalchat.llm.ModelDownloader
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * M3 聊天层 ViewModel：会话列表 / 单聊群聊 / 文字+语音消息。
 * 依赖 StudioViewModel 已有的 LLM 配置（llmApiUrl/llmApiKey/llmModel）与 LlmClient。
 */
class ChatViewModel(app: Application) : AndroidViewModel(app) {
    /** 通话引擎工厂：由 MainActivity 注入（StudioViewModel 的通话栈），避免重复绑定。 */
    fun interface CallEngineFactory {
        /** 打开通话页；返回 true 表示已启动。 */
        fun openCall(): Boolean
    }

    // ---- 角色人设卡（内置 seed + 用户自定义，M5 任务 A） ----
    /** 内置三角色 id：内置卡不可删除，但允许用户自定义覆盖其字段。 */
    val builtinPersonaIds = listOf("miku", "len", "rin")

    /** 全部角色：内置 seed + files/personas.json 里的覆盖/自定义，组合式可观察。 */
    val personas = mutableStateListOf<CharacterPersona>(
        CharacterPersona(
            id = "miku", name = "初音未来", colorHex = 0xFF26C6DA,
            systemPrompt = "你是初音未来，一位开朗的虚拟歌姬。语气活泼可爱，喜欢唱歌和葱，回答简短口语化，中文。",
            greeting = "你好呀！我是初音未来，想聊点什么～"
        ),
        CharacterPersona(
            id = "len", name = "镜音连", colorHex = 0xFFFFB300,
            systemPrompt = "你是镜音连，少年的性格，直率有点臭屁但重情义，喜欢香蕉和驾驶头巾，回答简短口语化，中文。",
            greeting = "哟，找我什么事？"
        ),
        CharacterPersona(
            id = "rin", name = "镜音铃", colorHex = 0xFFFDD835,
            systemPrompt = "你是镜音铃，元气少女，爱恶作剧爱香蕉，说话带点小傲娇，回答简短口语化，中文。",
            greeting = "哼，来找我玩了吗？"
        ),
    )

    /** 取角色卡；找不到（已被删除等）时容错回退到第一个。 */
    fun persona(id: String): CharacterPersona = personas.firstOrNull { it.id == id } ?: personas.first()

    private val personaFile: File
        get() = File(getApplication<Application>().filesDir, "personas.json")

    /** 从 files/personas.json 读自定义：按 id 匹配覆盖内置字段，未知 id 追加为新角色（id 用 "c"+时间戳 新建于 addPersona）。 */
    private fun loadPersonas() {
        runCatching {
            val f = personaFile
            if (!f.exists()) return
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val p = CharacterPersona(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    colorHex = if (o.has("colorHex")) o.getLong("colorHex") else 0xFF7C4DFF,
                    systemPrompt = o.getString("systemPrompt"),
                    greeting = o.getString("greeting"),
                    voiceId = if (o.has("voiceId")) o.optString("voiceId", "") else "",
                )
                val idx = personas.indexOfFirst { it.id == p.id }
                if (idx >= 0) personas[idx] = p else personas.add(p)
            }
        }
    }

    private fun savePersonas() {
        runCatching {
            val arr = JSONArray()
            personas.forEach { p ->
                arr.put(JSONObject()
                    .put("id", p.id).put("name", p.name).put("colorHex", p.colorHex)
                    .put("systemPrompt", p.systemPrompt).put("greeting", p.greeting)
                    .put("voiceId", p.voiceId))
            }
            personaFile.writeText(arr.toString())
        }
    }

    /** 按 id 替换一个角色卡并写回 personas.json。 */
    fun updatePersona(p: CharacterPersona) {
        val idx = personas.indexOfFirst { it.id == p.id }
        if (idx >= 0) {
            personas[idx] = p
            savePersonas()
        }
    }

    /** 新增自定义角色卡（新 id 用 "c"+时间戳）并写回 personas.json。 */
    fun addPersona(name: String, systemPrompt: String, greeting: String, colorHex: Long, voiceId: String = "") {
        personas.add(
            CharacterPersona(
                id = "c" + System.currentTimeMillis(),
                name = name.ifBlank { "新角色" },
                colorHex = colorHex,
                systemPrompt = systemPrompt,
                greeting = greeting,
                voiceId = voiceId,
            )
        )
        savePersonas()
    }

    /** 删除自定义角色卡（内置三个不许删），同时清理引用它的空会话。 */
    fun deletePersona(id: String) {
        if (id in builtinPersonaIds) return
        personas.removeAll { it.id == id }
        savePersonas()
        cleanupSessionsForPersona(id)
    }

    /** 会话清理：从 characterIds 过滤指定角色；过滤后为空的会话整条删除（含消息文件）。 */
    private fun cleanupSessionsForPersona(id: String) {
        sessions.toList().forEach { s ->
            if (id in s.characterIds) {
                val rest = s.characterIds - id
                val idx = sessions.indexOfFirst { it.id == s.id }
                if (idx < 0) return@forEach
                if (rest.isEmpty()) {
                    sessions.removeAt(idx)
                    runCatching { messageFile(s.id).delete() }
                    if (activeSessionId == s.id) {
                        activeSessionId = null
                        messages.clear()
                    }
                } else {
                    sessions[idx] = s.copy(characterIds = rest)
                }
            }
        }
        saveStore()
    }

    // ---- 状态 ----
    val sessions = mutableStateListOf<Session>()
    var activeSessionId by mutableStateOf<String?>(null)
        private set
    val messages = mutableStateListOf<ChatMessage>()
    /** 消息版本号：发送/删除/编辑等变更后 +1，供全局搜索等跨会话读取方刷新。 */
    var messageVersion by mutableStateOf(0)
        private set
    /** 全局消息搜索（M25）：按会话逐个读盘聚合，供 SessionsPage 搜索框使用。 */
    fun allMessages(): List<ChatMessage> =
        sessions.flatMap { loadMessages(it.id) }.distinctBy { it.id }

    var isReplying by mutableStateOf(false)
        private set
    var error by mutableStateOf<UiText?>(null)
        private set
    var isDownloading by mutableStateOf(false)
        private set
    var downloadProgress by mutableStateOf(0f)
        private set

    // ---- 情感播报（M5）：供 Live2D 等订阅。严格语义：开始播报某条消息时置为该消息
    // emotion（缺省回 "NORMAL"），播报结束回 "NORMAL"；未在播报时恒为 "NORMAL"。 ----
    private val _speakingEmotion = MutableStateFlow(Emotion.NORMAL.raw)
    val speakingEmotion: StateFlow<String> = _speakingEmotion.asStateFlow()

    /** 播报方（TTS 播放器/通话页）开始播报某条消息时调用；空值或非法值一律按 NORMAL。 */
    fun beginSpeaking(emotion: String?) {
        _speakingEmotion.value = Emotion.fromRaw(emotion)?.raw ?: Emotion.NORMAL.raw
    }

    /** 播报结束：回到 NORMAL。 */
    fun endSpeaking() {
        _speakingEmotion.value = Emotion.NORMAL.raw
    }

    private val store: File get() = File(getApplication<Application>().filesDir, "chat_store.json")

    // 主人的 LLM 配置（与通话共用），由 MainActivity 装配后设置
    internal var llmUrl: String = ""
    internal var llmKey: String = ""
    internal var llmModel: String = ""

    // ---- 长期记忆（M5 任务 B）----
    /** 每角色一份 JSON 记忆存储（files/memories/<personaId>.json）。 */
    internal val memoryStore = MemoryStoreJson(app)
    /** 记忆提炼器：由 ChatWiring/MainActivity 注入；为空或异常一律静默跳过。 */
    internal var memoryExtractor: MemoryExtractor? = null

    // ---- 消息 emoji 反应（M23）：messageId -> emoji -> 计数，files/chat_reactions.json 持久化 ----
    internal val reactionStore = ReactionStore(app)
    /** 反应版本号：toggle 后 +1，驱动读取反应的 Composable 重组。 */
    var reactionVersion by mutableStateOf(0)
        private set

    fun reactionsOf(messageId: String): Map<String, Int> = reactionStore.reactionsOf(messageId)

    /** 点一下加 1、再点同 emoji 减 1；返回更新后该消息的反应。 */
    fun toggleReaction(messageId: String, emoji: String): Map<String, Int> {
        val r = reactionStore.toggle(messageId, emoji)
        reactionVersion++
        return r
    }

    // ---- 回复风格预设（M24）：注入 system prompt 尾部的风格指令 ----
    var replyStyleId by mutableStateOf("natural")
        private set

    /** 当前生效的回复风格（byId 找不到回退 natural）。 */
    val replyStyle: ReplyStyle get() = ReplyStyles.byId(replyStyleId)

    @JvmName("updateReplyStyleId") fun setReplyStyle(id: String) {
        replyStyleId = id
        visionPrefs.edit().putString("reply_style_id", id).apply()
    }

    private val dir: File get() = File(getApplication<Application>().filesDir, "chat_voices").apply { mkdirs() }
    internal var voiceRecorder: ChatVoiceRecorder? = null
    internal var voicePlayer: ChatVoicePlayer? = null

    // ---- 聊天语音回复（M8a）：补「角色开口」地基 ----
    var voiceReplyEnabled by mutableStateOf(true)
        private set
    var chatSpeed by mutableStateOf(1.0f)
        private set
    /** 合成器：由 ChatWiring 注入；(personaId, text, speed) → 音频文件，失败 null。 */
    internal var replySynth: ((String, String, Double) -> File?)? = null
    /** 角色正在播放语音回复（驱动 Live2D 口型）；播完自动复位。 */
    var replySpeaking by mutableStateOf(false)
        private set
    /** 真实口型振幅包络：每 [mouthFrameMs] 毫秒一个 0..1 值；speakReply 合成后填充，Live2D 页订阅驱动嘴参数。 */
    var mouthTrack by mutableStateOf<List<Float>>(emptyList())
        private set
    /** 口型包络帧长（毫秒）；与 computeMouthTrack 分帧一致。 */
    var mouthFrameMs by mutableStateOf(50L)
        private set

    /** 读回聊天语音回复配置（沿用看图配置同款 SharedPreferences）。 */
    private fun loadVoiceReplyPrefs() {
        val p = visionPrefs
        voiceReplyEnabled = p.getBoolean("chat_voice_reply_enabled", true)
        chatSpeed = (p.getString("chat_speed", "1.0") ?: "1.0")
            .toFloatOrNull()?.coerceIn(0.6f, 1.65f) ?: 1.0f
        replyStyleId = p.getString("reply_style_id", "natural") ?: "natural"
    }

    @JvmName("updateVoiceReplyEnabled") fun setVoiceReplyEnabled(v: Boolean) {
        voiceReplyEnabled = v; visionPrefs.edit().putBoolean("chat_voice_reply_enabled", v).apply()
    }
    @JvmName("updateChatSpeed") fun setChatSpeed(v: Float) {
        chatSpeed = v.coerceIn(0.6f, 1.65f); visionPrefs.edit().putString("chat_speed", chatSpeed.toString()).apply()
    }

    // ---- 看图能力（M5 任务 D：云端 VL）----
    /** VL 配置沿用现有存储风格：与 AppSettingsRepository 同一份 SharedPreferences（voicebox_settings），键前缀 vision_。 */
    private val visionPrefs
        get() = getApplication<Application>().getSharedPreferences("voicebox_settings", Context.MODE_PRIVATE)

    /** 看图总开关（默认关）；关时隐藏输入区「+」按钮。 */
    var visionEnabled by mutableStateOf(false)
        private set
    var visionApiKey by mutableStateOf("")
        private set
    var visionBaseUrl by mutableStateOf(VisionClient.DEFAULT_BASE_URL)
        private set
    var visionModel by mutableStateOf(VisionClient.DEFAULT_MODEL)
        private set

    /** 开关开且 Key 非空才算配置好；「+」按钮只在开关开时显示，点击时 Key 缺失会提示。 */
    val visionConfigured: Boolean get() = visionEnabled && visionApiKey.isNotBlank()

    private fun loadVisionPrefs() {
        val p = visionPrefs
        visionEnabled = p.getBoolean("vision_enabled", false)
        visionApiKey = p.getString("vision_api_key", "") ?: ""
        visionBaseUrl = (p.getString("vision_base_url", "") ?: "").ifBlank { VisionClient.DEFAULT_BASE_URL }
        visionModel = (p.getString("vision_model", "") ?: "").ifBlank { VisionClient.DEFAULT_MODEL }
    }

    @JvmName("updateVisionEnabled") fun setVisionEnabled(v: Boolean) { visionEnabled = v; visionPrefs.edit().putBoolean("vision_enabled", v).apply() }
    @JvmName("updateVisionApiKey") fun setVisionApiKey(v: String) { visionApiKey = v; visionPrefs.edit().putString("vision_api_key", v).apply() }
    @JvmName("updateVisionBaseUrl") fun setVisionBaseUrl(v: String) {
        visionBaseUrl = v.trim(); visionPrefs.edit().putString("vision_base_url", v.trim()).apply()
    }
    @JvmName("updateVisionModel") fun setVisionModel(v: String) {
        visionModel = v.trim(); visionPrefs.edit().putString("vision_model", v.trim()).apply()
    }

    /** 图片消息 id → 「[用户发送了一张图片+VL描述]」占位（仅进程内），供 buildLlmHistory 使用。 */
    private val imagePlaceholders = mutableMapOf<String, String>()

    /** 「+」点了但没配 Key：沿用 error→snackbar 提示风格。 */
    fun promptVisionNeedKey() {
        error = UiText(R.string.vision_need_key)
    }

    /** 语音条转文字（M4）：通话栈同款 SenseVoice，文件一次性解码。模型未配置返回 null。 */
    fun transcribeVoice(path: String): String? {
        val app = getApplication<Application>()
        val repo = dev.ygkali.vocalchat.AppSettingsRepository(app)
        val dir = repo.asrLocalModelDir
        if (dir.isBlank()) return null
        return dev.ygkali.vocalchat.chat.VoiceTranscriber.decodeM4aToText(app, path, dir, repo.asrTokensPath)
    }

    init {
        loadPersonas()
        loadStore()
        loadVisionPrefs()
        loadVoiceReplyPrefs()
        LlmRuntime.init(getApplication())
    }

    // ---- 会话管理 ----
    fun openSession(id: String) {
        activeSessionId = id
        messages.clear()
        messages.addAll(loadMessages(id))
        maybeProactiveGreeting(id)
        maybeAutoDiary(id)
    }

    /**
     * M12 借鉴 Yume Companion「角色日记 + 后台 agent 维护」（Diary only 模式）：
     * 进入会话时若今天还没写过这篇角色的日记，后台静默补一篇——角色像真实的人一样
     * 在你看不见的时候生活、记事。不弹任何 UI、不打断聊天；失败完全静默。
     * 解锁规则不变（仍按 assistant 消息数），后台补写沿用当天计数。
     */
    private fun maybeAutoDiary(sid: String) {
        val session = sessions.firstOrNull { it.id == sid } ?: return
        if (session.isGroup) return
        val personaId = session.characterIds.first()
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val today = SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date())
                if (DiaryStore.load(ctx, personaId).any { it.title.startsWith(today) }) return@launch
                val persona = persona(personaId)
                val entry = DiaryGenerator.generate(
                    context = ctx,
                    personaId = personaId,
                    personaName = persona.name,
                    personaPrompt = persona.systemPrompt,
                    memories = memoriesOf(personaId).map { it.text },
                    recentTopics = messages.takeLast(10).mapNotNull { it.text }.joinToString("；").take(300).ifBlank { null },
                    assistantMsgCount = messages.count { !it.isMine },
                )
                entry?.let { DiaryStore.add(ctx, it) }
            } catch (_: Throwable) {
                // 后台日记失败完全静默
            }
        }
    }

    /**
     * M10 主动问候（借鉴 Open-LLM-VTuber proactive_speak_prompt）：进入会话时，
     * 若超过 3 小时没说过话且不在回复中，角色主动发一条关心/搭话消息。
     * 仅对非群聊生效（群聊多角色抢话很怪）；问候本身也走情感标签+可选语音链路。
     */
    private fun maybeProactiveGreeting(sid: String) {
        if (isReplying) return
        val session = sessions.firstOrNull { it.id == sid } ?: return
        if (session.isGroup) return
        val persona = persona(session.characterIds.first())
        val lastTs = messages.lastOrNull()?.timestamp ?: return
        val gapMs = System.currentTimeMillis() - lastTs
        if (gapMs < PROACTIVE_GAP_MS) return
        val gapHours = (gapMs / 3_600_000L).coerceAtMost(72)
        isReplying = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // M19：先把超出窗口的旧消息折叠成前情提要，再构建上下文
                val s = refreshSummary(session)
                val history = buildLlmHistory(s, persona, "[用户刚回到对话，距上次聊天约 $gapHours 小时；以你的口吻主动搭话或关心一句]")
                val reply = replyLocalFirst(history) ?: replyCloud(history)
                val (cleanReply, emotion) = Emotion.parseAndStrip(reply)
                withContext(Dispatchers.Main) {
                    append(ChatMessage(newId(), sid, persona.id, false, cleanReply.ifEmpty { "…好久不见" }, null, 0,
                        System.currentTimeMillis(), emotion = emotion?.raw))
                    saveMessages(sid)
                }
                if (voiceReplyEnabled && replySynth != null) {
                    speakReply(Emotion.forSpeech(cleanReply) ?: cleanReply, persona.id, emotion)
                }
            } catch (_: Throwable) {
                // 主动问候失败不影响进入会话
            } finally {
                withContext(Dispatchers.Main) { isReplying = false }
            }
        }
    }

    fun backToList() { activeSessionId = null }

    fun newGroup(characterIds: List<String>) {
        val s = Session(
            id = "g" + System.currentTimeMillis(),
            title = characterIds.joinToString("·") { persona(it).name },
            isGroup = true,
            characterIds = characterIds,
        )
        sessions.add(0, s)
        saveStore()
        openSession(s.id)
        personas.filter { it.id in characterIds }.forEach { p ->
            append(ChatMessage(id = newId(), sessionId = s.id, senderId = p.id, isMine = false,
                text = p.greeting, voicePath = null, voiceDurationSec = 0, timestamp = System.currentTimeMillis()))
        }
        saveStore()
        saveMessages(s.id)
    }

    /** M5 任务 C：新建单聊（isGroup=false，characterIds 只有一个角色），插入问候语。逻辑复用 newGroup。 */
    fun newSingle(personaId: String) {
        val s = Session(
            id = "s" + System.currentTimeMillis(),
            title = persona(personaId).name,
            isGroup = false,
            characterIds = listOf(personaId),
        )
        sessions.add(0, s)
        saveStore()
        openSession(s.id)
        val p = persona(personaId)
        append(ChatMessage(id = newId(), sessionId = s.id, senderId = p.id, isMine = false,
            text = p.greeting, voicePath = null, voiceDurationSec = 0, timestamp = System.currentTimeMillis()))
        saveStore()
        saveMessages(s.id)
    }

    /** M5 任务 C：删除整条会话（store 移除 + 删消息文件 + 写回）。 */
    fun deleteSession(id: String) {
        val idx = sessions.indexOfFirst { it.id == id }
        if (idx < 0) return
        sessions.removeAt(idx)
        runCatching { messageFile(id).delete() }
        if (activeSessionId == id) {
            activeSessionId = null
            messages.clear()
        }
        saveStore()
    }

    /** M20：把某个会话导出成 Markdown 对话记录（文本），找不到会话返回 null。 */
    fun exportSession(sid: String): String? {
        val session = sessions.firstOrNull { it.id == sid } ?: return null
        return ChatExporter.markdown(session, personas.toList(), messages.filter { it.sessionId == sid })
    }

    /** App 内一键下载本地模型（ModelScope 国内 CDN，断点续传）。 */
    fun downloadModel() {
        if (isDownloading) return
        isDownloading = true
        downloadProgress = 0f
        viewModelScope.launch {
            try {
                val dir = File(getApplication<Application>().filesDir, "models")
                ModelDownloader.download(dir) { p -> downloadProgress = p }
                downloadProgress = 1f
                error = UiText.literal("本地模型已就绪，接下来发消息走本地推理")
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                error = UiText.literal("下载失败：${t.message?.take(120) ?: t.javaClass.simpleName}")
            } finally {
                isDownloading = false
            }
        }
    }

    // ---- 消息 ----
    fun sendText(text: String) {
        val sid = activeSessionId ?: return
        val body = text.trim()
        if (body.isEmpty() || isReplying) return
        val mine = ChatMessage(newId(), sid, "me", true, body, null, 0, System.currentTimeMillis())
        append(mine)
        saveMessages(sid)
        requestReplies(sid, body)
    }

    /**
     * M13 重新生成（借鉴 Yume Companion「message menu: regenerate」）：
     * 删掉该条角色消息及其后的所有消息，以剩下历史里最后一条用户消息重发。
     * 复用 requestReplies 全链路（情感标签/语音/记忆提炼），isReplying 期间拒绝。
     */
    fun regenerateFrom(messageId: String) {
        val sid = activeSessionId ?: return
        if (isReplying) return
        val idx = messages.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        val m = messages[idx]
        if (m.isMine) return                    // 只对角色消息生效
        val lastUser = messages.subList(0, idx).lastOrNull { it.isMine }?.text ?: return
        while (messages.size > idx) messages.removeAt(idx)
        saveMessages(sid)
        requestReplies(sid, lastUser)
    }

    /** M13 复制文本：气泡长按菜单用（Yume Companion 同款 message menu 项）。 */
    fun copyText(messageId: String): String? = messages.firstOrNull { it.id == messageId }?.text

    /**
     * M15 编辑消息（借鉴 Yume Companion message menu 的 edit）：
     * 只允许改自己的文本消息（角色的话不该由用户改写）；改完立即落盘。
     */
    fun editMessage(messageId: String, newText: String) {
        val body = newText.trim()
        if (body.isEmpty()) return
        val idx = messages.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        val m = messages[idx]
        if (!m.isMine || m.voicePath != null) return
        messages[idx] = m.copy(text = body)
        activeSessionId?.let { saveMessages(it) }
    }

    fun sendVoice(path: String, durationSec: Int) {
        val sid = activeSessionId ?: return
        if (isReplying) return
        append(ChatMessage(newId(), sid, "me", true, null, path, durationSec, System.currentTimeMillis()))
        saveMessages(sid)
        // M4：语音条本地转文字（SenseVoice），有文字就走完整回复链路（本地LLM优先）
        viewModelScope.launch(Dispatchers.IO) {
            val text = runCatching { transcribeVoice(path) }.getOrNull()
            if (!text.isNullOrBlank()) {
                withContext(Dispatchers.Main) {
                    append(ChatMessage(newId(), sid, "me", true, "🎤 $text", null, 0, System.currentTimeMillis()))
                    saveMessages(sid)
                    requestReplies(sid, text)
                }
            }
        }
    }

    /**
     * 看图发图（M5 任务 D）：压缩落盘 → 带图用户消息（气泡缩略图+可选附言）→ 云端 VL 请求
     * → 角色回复进对话流（回复同样走 Emotion.parseAndStrip，Live2D 可挂情感）。
     * caption 为选图时输入框已输入的文字（可空）；VL 第一段图片描述存占位，供后续 LLM 历史使用。
     */
    fun sendImage(uriString: String, caption: String) {
        val sid = activeSessionId ?: return
        if (isReplying || !visionConfigured) return
        val session = sessions.firstOrNull { it.id == sid } ?: return
        val persona = if (session.isGroup)
            persona(session.characterIds.random())
        else persona(session.characterIds.first())
        isReplying = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val compressed = VisionClient.compressAndStore(getApplication(), Uri.parse(uriString))
                if (compressed == null) {
                    withContext(Dispatchers.Main) {
                        isReplying = false
                        error = UiText(R.string.vision_decode_failed)
                    }
                    return@launch
                }
                val (base64, path) = compressed
                val userMsgId = newId()
                withContext(Dispatchers.Main) {
                    append(ChatMessage(userMsgId, sid, "me", true,
                        caption.takeIf { it.isNotBlank() }, null, 0,
                        System.currentTimeMillis(), imageUri = path))
                    saveMessages(sid)
                }
                val reply = VisionClient(visionBaseUrl, visionApiKey, visionModel)
                    .describe(base64, persona.name, persona.systemPrompt, caption)
                // 与 requestReplies 同链路：剥情感标签，Live2D 可订阅 speakingEmotion
                val (cleanReply, emotion) = Emotion.parseAndStrip(reply.reply)
                withContext(Dispatchers.Main) {
                    if (!reply.description.isNullOrBlank()) {
                        imagePlaceholders[userMsgId] = "[用户发送了一张图片：${reply.description}]"
                    }
                    append(ChatMessage(newId(), sid, persona.id, false,
                        cleanReply.ifEmpty { "…" }, null, 0, System.currentTimeMillis(),
                        emotion = emotion?.raw))
                    saveMessages(sid)
                    isReplying = false
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                withContext(Dispatchers.Main) {
                    isReplying = false
                    error = UiText(R.string.vision_send_failed, t.message?.take(120) ?: t.javaClass.simpleName)
                }
            }
        }
    }

    fun deleteMessage(id: String) {
        messages.removeAll { it.id == id }
        activeSessionId?.let { saveMessages(it) }
    }

    /**
     * 群聊挑一个角色回复：M16 加权轮换（借鉴 Open-LLM-VTuber group_conversation_prompt 的
     * 「多人聊天室各角色轮流参与」思想）——连续发言的角色权重减半，发言间隔越久权重越高，
     * 再叠加随机因子；单聊固定角色。
     */
    private fun pickGroupPersona(session: Session): CharacterPersona {
        val ids = session.characterIds
        if (ids.size <= 1) return persona(ids.first())
        val now = System.currentTimeMillis()
        val weights = ids.map { id ->
            val last = messages.lastOrNull { it.senderId == id && !it.isMine }?.timestamp ?: 0L
            val gapMin = ((now - last) / 60_000L).coerceAtLeast(0)
            // 基础 1.0 + 每 10 分钟未发言加 0.5 权重，封顶 4；久未发言的角色更容易被选中
            (1.0 + (gapMin / 10.0)).coerceAtMost(4.0)
        }
        var r = Math.random() * weights.sum()
        for (i in ids.indices) {
            r -= weights[i]
            if (r <= 0) return persona(ids[i])
        }
        return persona(ids.last())
    }

    /** 群聊加权轮换挑角色回复；单聊固定角色。 */
    private fun requestReplies(sid: String, userText: String) {
        val session = sessions.firstOrNull { it.id == sid } ?: return
        val persona = if (session.isGroup) pickGroupPersona(session)
        else persona(session.characterIds.first())
        isReplying = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // M19：先把超出窗口的旧消息折叠成前情提要，再构建上下文；异常静默回退原会话
                val s = refreshSummary(session)
                val history = buildLlmHistory(s, persona, userText)
                val reply = replyLocalFirst(history) ?: replyCloud(history)
                // M5 情感链路：剥标签必须在进入消息列表之前完成，用户界面只显示干净文本
                val (cleanReply, emotion) = Emotion.parseAndStrip(reply)
                withContext(Dispatchers.Main) {
                    append(ChatMessage(newId(), sid, persona.id, false, cleanReply.ifEmpty { "…" }, null, 0,
                        System.currentTimeMillis(), emotion = emotion?.raw))
                    saveMessages(sid)
                }
                // M8a：角色语音回复——开关节流，合成/播放失败一律静默（不影响文字）
                if (voiceReplyEnabled && replySynth != null) {
                    // M9b：合成前清洗舞台指令（*笑*、（微笑）等），显示文本不动
                    speakReply(Emotion.forSpeech(cleanReply) ?: cleanReply, persona.id, emotion)
                }
                // M5 任务 B：回复成功后异步提炼长期记忆（失败静默）
                launchMemoryExtraction(sid, persona)
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    error = UiText.literal("回复失败：${t.message?.take(120) ?: t.javaClass.simpleName}")
                }
            } finally {
                withContext(Dispatchers.Main) { isReplying = false }
            }
        }
    }

    /** M8a：异步合成并播放角色语音回复；任何失败静默（不影响文字回复）。 */
    /** 用户开始说话（录音）时打断正在播放的角色语音回复。 */
    fun interruptReply() {
        if (replySpeaking) {
            voicePlayer?.stop()
            replySpeaking = false
            endSpeaking()
        }
    }

    private fun speakReply(text: String, personaId: String, emotion: Emotion?) {
        val synth = replySynth ?: return
        val speed = chatSpeed.toDouble()
        viewModelScope.launch(Dispatchers.IO) {
            val file = runCatching { synth(personaId, text, speed) }.getOrNull() ?: return@launch
            val track = runCatching { computeMouthTrack(file) }.getOrNull() ?: emptyList()
            withContext(Dispatchers.Main) {
                val player = voicePlayer ?: return@withContext
                mouthTrack = track
                beginSpeaking(emotion?.raw)
                replySpeaking = true
                player.play(file.absolutePath) {
                    replySpeaking = false
                    endSpeaking()
                }
            }
        }
    }

    /** 从合成音频离线算口型包络：16k 单声道解码 → 每 [mouthFrameMs] ms 一帧 RMS → 峰值归一 0..1。 */
    private fun computeMouthTrack(file: File): List<Float> {
        val pcm = AudioFileDecoder.decodeTo16kMono(file.absolutePath)
        val frame = (mouthFrameMs * 16).toInt() // 50ms × 16kHz = 800 样本
        if (pcm.size < frame) return listOf(0f)
        val amps = ArrayList<Float>(pcm.size / frame + 1)
        var i = 0
        while (i < pcm.size) {
            val end = minOf(i + frame, pcm.size)
            var sum = 0.0
            for (j in i until end) { val s = pcm[j]; sum += s * s }
            amps.add(sqrt(sum / (end - i)).toFloat())
            i = end
        }
        val peak = amps.maxOrNull() ?: 0f
        if (peak <= 0f) return amps
        // 平方根压缩：安静音节也能看到口型开合，峰值处保持 1.0
        return amps.map { v -> sqrt(v / peak) }
    }

    /** 本地模型优先；模型未就绪或推理失败返回 null。 */
    private fun replyLocalFirst(history: List<Pair<String, String>>): String? {
        if (!LlmRuntime.isModelReady()) return null
        val system = history.firstOrNull { it.first == "system" }?.second.orEmpty()
        val user = history.filter { it.first == "user" }.joinToString("\n") { it.second }
        return LlmRuntime.chat(system, user)
    }

    /** 云端 LLM 兜底；未配置抛出（交给 catch 转成友好提示）。 */
    private fun replyCloud(history: List<Pair<String, String>>): String {
        if (llmUrl.isBlank()) throw IllegalStateException("未配置云端 LLM，且本地模型尚未下载")
        return LlmClient(llmUrl, llmKey, llmModel).chat(history)
    }

    // ---- M19 对话历史滚动摘要：长聊把旧消息折叠成前情提要，避免上下文只留最近 24 条的断层。 ----

    /**
     * 若历史超出 [SUMMARY_RECENT_WINDOW]，把窗口之外的旧消息增量折叠进会话前情提要并写回；
     * 返回携带最新摘要的会话对象（供 buildLlmHistory 注入）。任何异常静默，回退原会话。
     */
    private suspend fun refreshSummary(session: Session): Session {
        if (messages.size <= SUMMARY_RECENT_WINDOW) return session
        val oldCount = messages.size - SUMMARY_RECENT_WINDOW       // 窗口之外的旧消息条数
        val fresh = messages.take(oldCount).drop(session.summarizedCount) // 自上次摘要后新增的旧消息
        // 新素材不足一批时不动（省 LLM 调用；这几条最旧的消息暂时不注入，损失忽略不计）
        if (fresh.size < SUMMARY_BATCH_MIN) return session
        return try {
            val merged = summarizeIncrement(session, fresh)
            val updated = session.copy(summary = merged, summarizedCount = oldCount)
            withContext(Dispatchers.Main) {
                val idx = sessions.indexOfFirst { it.id == session.id }
                if (idx >= 0) sessions[idx] = updated
                saveStore()
            }
            updated
        } catch (_: Throwable) {
            session
        }
    }

    /** 用 LLM 把新增旧消息整合进既有前情提要；本地优先、云端兜底，返回新摘要文本。 */
    private suspend fun summarizeIncrement(session: Session, batch: List<ChatMessage>): String {
        val newDialog = batch
            .filter { !it.text.isNullOrBlank() }
            .joinToString("\n") { m ->
                val who = if (m.isMine) "用户" else persona(m.senderId).name
                "[$who] ${m.text!!.trim()}"
            }
        if (newDialog.isBlank()) return session.summary
        val previous = session.summary.ifBlank { "无" }
        val dialog = "已有前情提要：$previous\n\n新增对话内容：\n$newDialog"

        val raw: String? = if (LlmRuntime.isModelReady()) {
            LlmRuntime.chat(SUMMARY_PROMPT, dialog)
        } else if (llmUrl.isNotBlank()) {
            runCatching { LlmClient(llmUrl, llmKey, llmModel).chat(listOf("system" to SUMMARY_PROMPT, "user" to dialog)) }
                .getOrNull()
        } else null

        return raw?.trim()?.takeIf { it.isNotBlank() } ?: session.summary
    }

    /** M5 任务 B：回复成功后异步提炼记忆——最近 12 条（含刚生成的回复），全部异常静默。 */
    private fun launchMemoryExtraction(sid: String, persona: CharacterPersona) {
        val extractor = memoryExtractor ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val recent = loadMessages(sid).takeLast(12)
                val facts = extractor.extract(persona, recent)
                facts.filter { it.isNotBlank() }.forEach { memoryStore.add(persona.id, it) }
            } catch (_: Throwable) {
                // 记忆提炼失败不影响聊天主流程
            }
        }
    }

    /** 某角色的全部长期记忆（时间升序），供记忆管理页展示。 */
    fun memoriesOf(pid: String): List<MemoryEntry> = memoryStore.load(pid)

    /** 删除某角色的一条记忆。 */
    fun deleteMemory(pid: String, mid: String) { memoryStore.remove(pid, mid) }

    /** 清空某角色的全部长期记忆。 */
    fun clearMemories(pid: String) { memoryStore.clear(pid) }

    /** M9c：手动添加一条记忆（可带触发关键词，空=常驻）。 */
    fun addMemory(pid: String, text: String, keywords: List<String> = emptyList()) {
        memoryStore.add(pid, text, keywords)
    }

    private fun buildLlmHistory(session: Session, persona: CharacterPersona, userText: String):
        List<Pair<String, String>> {
        // M5 任务 B：system prompt 末尾追加该角色的长期记忆段
        // M9c 世界书机制：keywords 非空的条目仅当用户消息命中任一关键词才注入；空 = 常驻注入。
        // 命中扫描范围：本轮 userText + 最近 4 条用户消息（覆盖指代：「它/那个」所指的话题）。
        val allMemories = memoryStore.load(persona.id)
        val scanText = buildString {
            append(userText)
            messages.filter { it.isMine && !it.text.isNullOrBlank() }.takeLast(4)
                .forEach { append('\n'); append(it.text) }
        }
        val triggered = allMemories.filter { me ->
            me.keywords.isEmpty() || me.keywords.any { k -> scanText.contains(k, ignoreCase = true) }
        }
        val memorySection = triggered.takeIf { it.isNotEmpty() }
            ?.joinToString("\n", prefix = "\n\n[你对用户的长期记忆]\n") { "- ${it.text}" }
            .orEmpty()
        // M5 情感链路：仅当明显有情感时，在回复最开头输出一个情感标签（随后会被剥除，不展示给用户）
        val emotionRule =
            "\n\n[情感标注规则] 仅当这条回复明显带有情绪时，在回复最开头、任何文字之前输出且只输出一个情感标签：" +
            "一组方括号内大写英文，只能从 [HAPPY]/[SURPRISED]/[ANGRY]/[MOTIVATED]/[EMPATHY]/[POLITE] 里选；" +
            "平静中性就完全不输出标签。标签只允许出现在回复最开头一次，之后的正文里禁止再出现任何形如 [大写英文] 的" +
            "标签字样；正文直接用中文自然地说给用户听，不要解释标签本身。"
        // M11 内心戏：鼓励用括号写动作/内心活动（显示为浅色斜体，TTS 不读）
        val stageDirRule =
            "\n\n[表达规则] 适当时，用圆括号包住动作或内心活动（如（歪头笑）（心里有点紧张）），" +
            "每条回复至多一两个、每个不超过二十字；说出口的台词不要放进括号。"
        // M19 滚动摘要：把超出窗口的旧对话折叠成「前情提要」，注入 system 保证长聊上下文连贯。
        val summarySection = session.summary.takeIf { it.isNotBlank() }
            ?.let { "\n\n[近期对话前情提要（旧对话已折叠，供你衔接上下文）]\n$it" }
            .orEmpty()
        // M24 回复风格预设：当前选中的风格指令拼在 system prompt 尾部（natural 空串自动跳过）。
        val styleSection = replyStyle.suffixPrompt.takeIf { it.isNotBlank() }
            ?.let { "\n\n[回复风格]\n$it" }
            .orEmpty()
        val out = mutableListOf<Pair<String, String>>(
            "system" to (persona.systemPrompt + if (session.isGroup)
                GROUP_CONVO_PROMPT.replace(
                    "{names}",
                    session.characterIds.filter { it != persona.id }.map { persona(it).name }.joinToString("、")
                ) else "") + summarySection + memorySection + emotionRule + stageDirRule + styleSection
        )
        messages.takeLast(24).forEach { m ->
            if (m.voicePath != null) return@forEach // 语音消息暂不进上下文（M4 补转录）
            val who = when {
                m.isMine -> "用户"
                session.isGroup -> persona(m.senderId).name
                else -> persona.name
            }
            if (m.imageUri != null) {
                // M5 任务 D：图片消息进 LLM 历史用「[用户发送了一张图片+VL描述]」占位，保证上下文连贯
                val placeholder = imagePlaceholders[m.id] ?: "[用户发送了一张图片]"
                out += "user" to "[$who] $placeholder${m.text?.let { "：$it" }.orEmpty()}"
                return@forEach
            }
            out += "user" to "[$who] ${m.text}"
        }
        out += "user" to userText
        return out
    }

    private fun append(m: ChatMessage) { messages.add(m) }

    private companion object {
        /** M10：距上次消息超过该间隔，进会话时触发主动问候（3 小时）。 */
        const val PROACTIVE_GAP_MS = 3 * 3_600_000L

        /**
         * M16 群聊插话规则（借鉴 Open-LLM-VTuber group_conversation_prompt）：
         * 明确各自的发言上下文与他人存在，鼓励简短、不重复别人刚说过的内容。
         */
        val GROUP_CONVO_PROMPT = " 你在多人聊天室里和用户以及其他角色一起聊天。" +
            "聊天室里还有：{names}。只以你自己的口吻说一小段话（一两句为宜），" +
            "不要替别人发言，不要复述别人刚说过的内容，可以自然接话或吐槽。"

        /** M19：buildLlmHistory 保留的最近完整消息条数上限（超出的旧消息折叠进前情提要）。 */
        const val SUMMARY_RECENT_WINDOW = 24

        /** M19：至少新增这么多个旧消息才触发一次摘要 LLM 调用（避免每条消息都摘要、省 token）。 */
        const val SUMMARY_BATCH_MIN = 4

        /** M19：滚动摘要 prompt——把新增旧对话整合进既有前情提要，第三人称客观、只记事实。 */
        val SUMMARY_PROMPT = "你是对话记忆整理助手。请把下面「新增对话内容」整合进「已有前情提要」，" +
            "输出一段新的前情提要（中文，不超过 180 字，第三人称客观叙述，只记关键事实、称呼、事件与未竟话题，" +
            "不要抒发、不要逐句复述）。若已有前情提要为“无”，则只根据新增内容归纳。直接输出摘要正文，不要任何前缀或引号。"
    }

    private fun newId() = System.currentTimeMillis().toString() + "-" + (0..999).random()

    // ---- 持久化（files/chat_store.json + files/chat/<sid>.json） ----
    private fun loadStore() {
        runCatching {
            val f = store
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    sessions.add(Session(o.getString("id"), o.getString("title"),
                        o.getBoolean("isGroup"),
                        o.getJSONArray("characterIds").let { a -> List(a.length()) { a.getString(it) } },
                        o.optString("summary", ""),
                        o.optInt("summarizedCount", 0)))
                }
            }
        }
        if (sessions.isEmpty()) {
            // 首启 seed：三个角色各建一个单聊会话
            personas.forEach { p ->
                sessions.add(Session(p.id, p.name, false, listOf(p.id)))
            }
            saveStore()
        } else {
            // M5 任务 A：清掉引用已删角色的会话；characterIds 空的会话整条删除
            var changed = false
            sessions.toList().forEach { s ->
                val kept = s.characterIds.filter { cid -> personas.any { it.id == cid } }
                val idx = sessions.indexOfFirst { it.id == s.id }
                if (idx < 0) return@forEach
                if (kept.isEmpty()) {
                    sessions.removeAt(idx)
                    runCatching { messageFile(s.id).delete() }
                    changed = true
                } else if (kept != s.characterIds) {
                    sessions[idx] = s.copy(characterIds = kept)
                    changed = true
                }
            }
            if (changed) saveStore()
        }
    }

    private fun saveStore() {
        runCatching {
            val arr = JSONArray()
            sessions.forEach { s ->
                arr.put(JSONObject().put("id", s.id).put("title", s.title).put("isGroup", s.isGroup)
                    .put("characterIds", JSONArray(s.characterIds))
                    .put("summary", s.summary).put("summarizedCount", s.summarizedCount))
            }
            store.writeText(arr.toString())
        }
    }

    private fun messageFile(sid: String): File =
        File(getApplication<Application>().filesDir, "chat/$sid.json").apply { parentFile?.mkdirs() }

    private fun loadMessages(sid: String): List<ChatMessage> {
        val f = messageFile(sid)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ChatMessage(o.getString("id"), o.getString("sessionId"), o.getString("senderId"),
                    o.getBoolean("isMine"), if (o.isNull("text")) null else o.getString("text"),
                    if (o.isNull("voicePath")) null else o.getString("voicePath"),
                    o.getInt("voiceDurationSec"), o.getLong("timestamp"),
                    o.optString("emotion").takeIf { it.isNotBlank() },
                    if (o.has("imageUri") && !o.isNull("imageUri")) o.getString("imageUri") else null)
            }
        }.getOrDefault(emptyList())
    }

    private fun saveMessages(sid: String) {
        runCatching {
            val arr = JSONArray()
            messages.forEach { m ->
                arr.put(JSONObject()
                    .put("id", m.id).put("sessionId", m.sessionId).put("senderId", m.senderId)
                    .put("isMine", m.isMine)
                    .put("text", JSONObject.wrap(m.text))
                    .put("voicePath", JSONObject.wrap(m.voicePath))
                    .put("voiceDurationSec", m.voiceDurationSec)
                    .put("timestamp", m.timestamp)
                    .put("emotion", JSONObject.wrap(m.emotion))
                    .put("imageUri", JSONObject.wrap(m.imageUri)))
            }
            messageFile(sid).writeText(arr.toString())
        }
    }
}
