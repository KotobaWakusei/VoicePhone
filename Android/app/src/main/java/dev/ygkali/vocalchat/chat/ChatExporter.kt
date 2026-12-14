package dev.ygkali.vocalchat.chat

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 会话导出器：把会话 + 角色人设 + 消息列表渲染成完整 Markdown 对话记录。
 *
 * 仅依赖 Kotlin 标准库 + java.text / java.util，无任何新增三方依赖。
 * 依赖数据类（ChatContract.kt）：Session / CharacterPersona / ChatMessage，字段名勿改。
 */
object ChatExporter {

    private const val TIME_PATTERN = "yyyy-MM-dd HH:mm"
    private const val ME_ID = "me"

    /**
     * @param session  待导出的会话
     * @param personas 会话涉及的角色人设列表（按 id 解析显示名）
     * @param messages 该会话的消息列表（顺序不限，内部按 timestamp 升序排序）
     * @return 完整 Markdown 记录
     */
    fun markdown(session: Session, personas: List<CharacterPersona>, messages: List<ChatMessage>): String {
        val formatter = SimpleDateFormat(TIME_PATTERN, Locale.CHINA)
        val nameByPersonaId = personas.associateBy { it.id }

        val sb = StringBuilder()
        sb.append("# ").append(session.title).append('\n')
        sb.append('\n')
        sb.append("导出时间：").append(formatter.format(Date())).append('\n')
        sb.append('\n')

        messages.sortedBy { it.timestamp }.forEach { msg ->
            val speaker = when (msg.senderId) {
                ME_ID -> "我"
                else -> nameByPersonaId[msg.senderId]?.name ?: msg.senderId
            }

            val parts = mutableListOf<String>()
            msg.text?.let { if (it.isNotEmpty()) parts.add(it) }
            if (msg.voicePath != null) parts.add("[语音 ${msg.voiceDurationSec}s]")
            if (msg.imageUri != null) parts.add("[图片]")
            val body = parts.joinToString(" ")

            sb.append('[')
                .append(formatter.format(Date(msg.timestamp)))
                .append("] [")
                .append(speaker)
                .append("] ")
                .append(body)
                .append('\n')
        }

        return sb.toString()
    }
}