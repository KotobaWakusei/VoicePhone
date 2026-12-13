package dev.ygkali.vocalchat.chat

import android.graphics.Bitmap
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.CRC32

/**
 * SillyTavern 角色卡 PNG 导入/导出（M9）。
 *
 * 格式（社区事实标准，V2 spec chara_card_v2）：
 * - PNG tEXt chunk，keyword = "chara"，text = Base64(UTF-8 JSON)
 * - 顶层：{ spec: "chara_card_v2", spec_version: "2.0", data: {...} }
 * - data 常用字段：name / description / personality / scenario / first_mes / greeting /
 *   alternate_greetings / system_prompt / post_history_instructions / tags / creator / character_version
 * - 兼容 V1（无 spec 字段）：字段直接在顶层（name/first_mes/…）。
 *
 * 参考：SillyTavern/SillyTavern 公开实现 + 社区 spec。V3（chara_card_v3）字段为 V2 超集，
 * 同样从 data（或顶层）取子集，本类只读通用字段，天然兼容。
 */
object CharacterCardPng {

    private const val TAG = "CharacterCardPng"
    const val KEYWORD = "chara"

    /** 解析结果：够建 CharacterPersona 的最小子集 + 原始卡（供未来扩展）。 */
    data class Parsed(
        val name: String,
        val description: String,   // 人设主体 → systemPrompt
        val personality: String,
        val scenario: String,
        val greeting: String,      // first_mes / greeting 任一
        val raw: String            // 原始 JSON 文本
    )

    /** 从 PNG 文件解析角色卡；无 chara 块或结构非法抛 IllegalArgumentException。 */
    fun parse(file: File): Parsed = parse(file.readBytes())

    fun parse(bytes: ByteArray): Parsed {
        val json = readCharaChunk(bytes)
            ?: throw IllegalArgumentException("不是角色卡 PNG（缺少 chara 数据块）")
        val root = runCatching { org.json.JSONObject(json) }
            .getOrElse { throw IllegalArgumentException("角色卡 JSON 损坏：${it.message}") }
        // V2/V3 在 data，V1 在顶层
        val d = root.optJSONObject("data") ?: root
        val name = d.optString("name").ifBlank { "未命名角色" }
        val desc = d.optString("description")
        val personality = d.optString("personality")
        val scenario = d.optString("scenario")
        val greeting = d.optString("first_mes").ifBlank { d.optString("greeting") }
        return Parsed(name, desc, personality, scenario, greeting, json)
    }

    /** Parsed → CharacterPersona 字段组装（人设卡创建用）。 */
    fun toPersonaFields(p: Parsed): Triple<String, String, String> {
        // systemPrompt = 描述 + 性格 + 情景（有的填，无的跳过）
        val sb = StringBuilder()
        if (p.description.isNotBlank()) sb.append(p.description.trim())
        if (p.personality.isNotBlank()) sb.append("\n\n性格：").append(p.personality.trim())
        if (p.scenario.isNotBlank()) sb.append("\n\n场景：").append(p.scenario.trim())
        return Triple(p.name, sb.toString().trim(), p.greeting.trim())
    }

    /**
     * 把一张普通 PNG 打成角色卡（导出分享用）：保留原图像素，追加 tEXt(chara) 块。
     * 返回新 PNG 字节；写文件由调用方负责。
     */
    fun embed(sourcePng: File, persona: CharacterPersona): ByteArray {
        val src = sourcePng.readBytes()
        val json = cardJson(persona)
        val b64 = Base64.getEncoder().encodeToString(json.toByteArray(Charsets.UTF_8))
        val chunk = textChunk(KEYWORD.toByteArray(Charsets.US_ASCII), b64.toByteArray(Charsets.US_ASCII))
        // 追加在 IHDR 之后（第一个 chunk 后），保持 tEXt 靠前、IDAT/IEND 顺序不变
        require(src.size >= 8 + 25 && src.sliceArray(0..7).contentEquals(SIGNATURE)) { "不是合法 PNG" }
        val firstLen = ((src[8].toInt() and 0xFF) shl 24) or ((src[9].toInt() and 0xFF) shl 16) or
            ((src[10].toInt() and 0xFF) shl 8) or (src[11].toInt() and 0xFF)
        val insertAt = 8 + 12 + firstLen // 签名 + IHDR chunk 总长
        val out = ByteArrayOutputStream(src.size + chunk.size)
        out.write(src, 0, insertAt)
        out.write(chunk)
        out.write(src, insertAt, src.size - insertAt)
        return out.toByteArray()
    }

    // ---- 内部：PNG chunk 级操作 ----

    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    /** 顺序遍历 chunk，找 keyword=="chara" 的 tEXt，返回 base64 解码后的 JSON 文本。 */
    private fun readCharaChunk(bytes: ByteArray): String? {
        if (bytes.size < 8 || !bytes.sliceArray(0..7).contentEquals(SIGNATURE)) return null
        var pos = 8
        while (pos + 8 <= bytes.size) {
            val length = ((bytes[pos].toInt() and 0xFF) shl 24) or ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or (bytes[pos + 3].toInt() and 0xFF)
            val tag = String(bytes, pos + 4, 4, Charsets.US_ASCII)
            val dataStart = pos + 8
            if (dataStart + length + 4 > bytes.size) return null
            if (tag == "tEXt") {
                val payload = bytes.sliceArray(dataStart until dataStart + length)
                val nul = payload.indexOf(0)
                if (nul > 0) {
                    val keyword = String(payload, 0, nul, Charsets.US_ASCII)
                    if (keyword == KEYWORD) {
                        val text = String(payload, nul + 1, payload.size - nul - 1, Charsets.US_ASCII)
                        return runCatching {
                            String(Base64.getDecoder().decode(text.trim()), Charsets.UTF_8)
                        }.getOrElse { Log.w(TAG, "chara base64 解码失败: ${it.message}"); null }
                    }
                }
            }
            if (tag == "IEND") return null // chara 必在 IEND 前
            pos = dataStart + length + 4 // +CRC
        }
        return null
    }

    /** 构造 tEXt chunk：len + "tEXt" + keyword 0x00 text + crc32。 */
    private fun textChunk(keyword: ByteArray, text: ByteArray): ByteArray {
        val data = keyword + 0 + text
        val crc = CRC32().apply { update(data) }
        val head = ByteArray(8)
        writeInt(head, 0, data.size)
        head[4] = 0x74; head[5] = 0x45; head[6] = 0x58; head[7] = 0x54 // tEXt
        val out = ByteArrayOutputStream(12 + data.size)
        out.write(head)
        out.write(data)
        val crcB = ByteArray(4)
        writeInt(crcB, 0, crc.value.toInt())
        out.write(crcB)
        return out.toByteArray()
    }

    private fun writeInt(b: ByteArray, off: Int, v: Int) {
        b[off] = (v ushr 24).toByte(); b[off + 1] = (v ushr 16).toByte()
        b[off + 2] = (v ushr 8).toByte(); b[off + 3] = v.toByte()
    }

    /** persona → V2 卡 JSON（data + spec 顶层，社区工具可反向导入）。 */
    private fun cardJson(p: CharacterPersona): String {
        val data = org.json.JSONObject()
            .put("name", p.name)
            .put("description", p.systemPrompt) // 导出语义：systemPrompt 即人设描述
            .put("personality", "")
            .put("scenario", "")
            .put("first_mes", p.greeting)
        return org.json.JSONObject()
            .put("spec", "chara_card_v2")
            .put("spec_version", "2.0")
            .put("data", data)
            .toString()
    }
}
