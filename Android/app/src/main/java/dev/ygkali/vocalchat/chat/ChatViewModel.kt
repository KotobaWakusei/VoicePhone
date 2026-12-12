package dev.ygkali.vocalchat.chat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ygkali.vocalchat.R
import dev.ygkali.vocalchat.core.i18n.UiText
import dev.ygkali.vocalchat.llm.LlmClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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

    // ---- 角色人设卡（内置 seed，M5 再做自定义） ----
    val personas: List<CharacterPersona> = listOf(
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

    fun persona(id: String): CharacterPersona = personas.first { it.id == id }

    // ---- 状态 ----
    val sessions = mutableStateListOf<Session>()
    var activeSessionId by mutableStateOf<String?>(null)
        private set
    val messages = mutableStateListOf<ChatMessage>()
    var isReplying by mutableStateOf(false)
        private set
    var error by mutableStateOf<UiText?>(null)
        private set

    private val store: File get() = File(getApplication<Application>().filesDir, "chat_store.json")

    // 主人的 LLM 配置（与通话共用），由 MainActivity 装配后设置
    internal var llmUrl: String = ""
    internal var llmKey: String = ""
    internal var llmModel: String = ""

    private val dir: File get() = File(getApplication<Application>().filesDir, "chat_voices").apply { mkdirs() }
    internal var voiceRecorder: ChatVoiceRecorder? = null
    internal var voicePlayer: ChatVoicePlayer? = null

    init { loadStore() }

    // ---- 会话管理 ----
    fun openSession(id: String) {
        activeSessionId = id
        messages.clear()
        messages.addAll(loadMessages(id))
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

    fun sendVoice(path: String, durationSec: Int) {
        val sid = activeSessionId ?: return
        if (isReplying) return
        append(ChatMessage(newId(), sid, "me", true, null, path, durationSec, System.currentTimeMillis()))
        saveMessages(sid)
        // M3 先做语音条收发展示；语音转文字进 LLM 的链路在 M4 接 SenseVoice
    }

    fun deleteMessage(id: String) {
        messages.removeAll { it.id == id }
        activeSessionId?.let { saveMessages(it) }
    }

    /** 群聊随机挑一个角色回复；单聊固定角色。 */
    private fun requestReplies(sid: String, userText: String) {
        val session = sessions.firstOrNull { it.id == sid } ?: return
        val persona = if (session.isGroup)
            persona(session.characterIds.random())
        else persona(session.characterIds.first())
        val history = buildLlmHistory(session, persona, userText)
        isReplying = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val client = LlmClient(llmUrl, llmKey, llmModel)
                val reply = client.chat(history)
                withContext(Dispatchers.Main) {
                    append(ChatMessage(newId(), sid, persona.id, false, reply.ifEmpty { "…" }, null, 0,
                        System.currentTimeMillis()))
                    saveMessages(sid)
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    error = UiText.literal("回复失败：${t.message?.take(120) ?: t.javaClass.simpleName}")
                }
            } finally {
                withContext(Dispatchers.Main) { isReplying = false }
            }
        }
    }

    private fun buildLlmHistory(session: Session, persona: CharacterPersona, userText: String):
        List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>(
            "system" to (persona.systemPrompt + if (session.isGroup) " 你在多人聊天室里，按自己人设自然插话。" else "")
        )
        messages.takeLast(24).forEach { m ->
            if (m.voicePath != null) return@forEach // 语音消息暂不进上下文（M4 补转录）
            val who = when {
                m.isMine -> "用户"
                session.isGroup -> persona(m.senderId).name
                else -> persona.name
            }
            out += "user" to "[$who] ${m.text}"
        }
        out += "user" to userText
        return out
    }

    private fun append(m: ChatMessage) { messages.add(m) }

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
                        o.getJSONArray("characterIds").let { a -> List(a.length()) { a.getString(it) } }))
                }
            }
        }
        if (sessions.isEmpty()) {
            // 首启 seed：三个角色各建一个单聊会话
            personas.forEach { p ->
                sessions.add(Session(p.id, p.name, false, listOf(p.id)))
            }
            saveStore()
        }
    }

    private fun saveStore() {
        runCatching {
            val arr = JSONArray()
            sessions.forEach { s ->
                arr.put(JSONObject().put("id", s.id).put("title", s.title).put("isGroup", s.isGroup)
                    .put("characterIds", JSONArray(s.characterIds)))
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
                    o.getInt("voiceDurationSec"), o.getLong("timestamp"))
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
                    .put("timestamp", m.timestamp))
            }
            messageFile(sid).writeText(arr.toString())
        }
    }
}
