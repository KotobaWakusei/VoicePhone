package dev.ygkali.vocalchat.chat

import android.app.Application
import org.json.JSONObject
import java.io.File

/**
 * 消息 emoji 反应（message reactions）的单用户本地存储。
 *
 * 借鉴 Yume Companion / SillyTavern 的 message reactions：每条消息（由 messageId 唯一标识）
 * 可以挂若干 emoji，每个 emoji 记录一个计数。数据持久化到 files/chat_reactions.json，
 * 结构为一层 messageId -> 一层 emoji -> 计数（Int）。
 *
 * 用法：
 * ```
 * // 在 ChatViewModel（或任何持有 Application 的地方）构造一次：
 * private val reactionStore = ReactionStore(app)   // 构造即从磁盘读回
 *
 * // 读取某条消息当前的反应（emoji -> 计数；无反应返回空 Map）：
 * val reactions: Map<String, Int> = reactionStore.reactionsOf(message.id)
 *
 * // 用户点一下某个 emoji：加一；再点同一个 emoji：减一（减到 0 移除该 emoji）。
 * // 返回更新后该消息的反应；每次 toggle 都会立刻落盘：
 * val updated: Map<String, Int> = reactionStore.toggle(message.id, "👍")
 * ```
 *
 * 线程说明：本类面向单线程 UI 场景，字段读写不做同步；若需后台线程访问，请自行加锁。
 * 只依赖 Kotlin 标准库 + org.json + java.io。
 */
class ReactionStore(private val app: Application) {

    /** messageId -> (emoji -> 计数)。 */
    private val reactions: MutableMap<String, MutableMap<String, Int>> = mutableMapOf()

    /** 持久化文件：<filesDir>/chat_reactions.json。 */
    private val file: File = File(app.filesDir, "chat_reactions.json")

    init {
        load()
    }

    /**
     * 返回某条消息当前的反应映射（emoji -> 计数）。
     * 无任何反应时返回空 Map（不是 null）。
     */
    fun reactionsOf(messageId: String): Map<String, Int> =
        reactions[messageId]?.toMap() ?: emptyMap()

    /**
     * 切换某条消息上的一个 emoji 反应：
     * - 该 emoji 当前无计数 → 加一（计数 = 1）；
     * - 已有计数 → 减一；减到 0 时移除该 emoji 条目（若该消息已无任何反应，
     *   连同整条 messageId 条目一并清掉）。
     *
     * 每次调用后立即 save() 落盘，并返回更新后该消息的反应映射。
     */
    fun toggle(messageId: String, emoji: String): Map<String, Int> {
        val emojiMap = reactions.getOrPut(messageId) { mutableMapOf() }
        val count = emojiMap[emoji] ?: 0

        if (count <= 0) {
            emojiMap[emoji] = 1
        } else {
            val next = count - 1
            if (next <= 0) {
                emojiMap.remove(emoji)
            } else {
                emojiMap[emoji] = next
            }
        }

        if (emojiMap.isEmpty()) {
            reactions.remove(messageId)
        }

        save()
        return reactionsOf(messageId)
    }

    /**
     * 从 files/chat_reactions.json 读回整张 reaction map。
     * 容错：文件不存在 / JSON 非法 / 字段类型异常时，静默回退为空 map，不抛异常。
     */
    private fun load() {
        reactions.clear()
        if (!file.exists()) return
        runCatching {
            val root = JSONObject(file.readText())
            for (messageId in root.keys()) {
                val emojiObj = root.optJSONObject(messageId) ?: continue
                val emojiMap = mutableMapOf<String, Int>()
                for (emoji in emojiObj.keys()) {
                    emojiMap[emoji] = emojiObj.optInt(emoji)
                }
                if (emojiMap.isNotEmpty()) {
                    reactions[messageId] = emojiMap
                }
            }
        }
    }

    /**
     * 把整张 reaction map 写成 files/chat_reactions.json。
     * 用 JSONObject 嵌套（messageId -> { emoji -> 计数 }），键的排序无所谓，能读回即可。
     */
    private fun save() {
        val root = JSONObject()
        reactions.forEach { (messageId, emojiMap) ->
            val emojiObj = JSONObject()
            emojiMap.forEach { (emoji, count) -> emojiObj.put(emoji, count) }
            root.put(messageId, emojiObj)
        }
        file.writeText(root.toString())
    }
}