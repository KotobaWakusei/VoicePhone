package dev.ygkali.vocalchat.chat

/**
 * M5 情感链路：情感枚举（借鉴 MikuChat backend/tts_service.py 的 EMOTION_MAP）。
 * raw 值即 LLM 输出的标签文字（[HAPPY] 等），也是 emotions.json / 合成请求 emotion 参数的取值。
 */
enum class Emotion(val raw: String) {
    NORMAL("NORMAL"),
    HAPPY("HAPPY"),
    SURPRISED("SURPRISED"),
    ANGRY("ANGRY"),
    MOTIVATED("MOTIVATED"),
    EMPATHY("EMPATHY"),
    POLITE("POLITE");

    companion object {
        private val byRaw = entries.associateBy { it.raw }

        /** 大小写不敏感解析；空/未知返回 null（调用方回退 NORMAL）。 */
        fun fromRaw(raw: String?): Emotion? =
            raw?.trim()?.uppercase()?.let(byRaw::get)

        /** 回复开头的情感标签：可选空白 + [ASCII字母] + 可选空白。 */
        private val leadingTag = Regex("""^\s*\[([A-Za-z]+)\]\s*""")

        /**
         * 从回复开头解析情感标签并剥除（剥标签必须在文本进入消息列表之前完成，
         * 用户界面只显示干净文本）。未识别的标签同样剥除，但 emotion 返回 null。
         */
        fun parseAndStrip(text: String): Pair<String, Emotion?> {
            val m = leadingTag.find(text) ?: return text to null
            val clean = text.substring(m.value.length)
            return clean to fromRaw(m.groupValues[1])
        }

        // ---- M9b：TTS 台词清洗（显示不动，只在合成前调用） ----

        /** 舞台指令：*动作*、**强调**、（表情）、(动作)、【动作】、～装饰波浪等。 */
        private val stageDirections = listOf(
            Regex("""\*[^*\n]{1,30}\*"""),          // *笑* / **强调**
            Regex("""[(（][^)）\n]{1,20}[)）]"""),   // （微笑）(动作)
            Regex("""【[^】\n]{1,20}】"""),          // 【小声】
            Regex("""^[ \t]*[#>*\-•]+[ \t]*"""),    // 行首 markdown 符号
            Regex("""[*_`~#>|]{1,}"""),             // 残余符号串
        )

        /** 压缩空白；行间合并为空格，句末标点保证收尾。 */
        private val wsRun = Regex("""\s+""")

        /**
         * 为 TTS 合成清洗台词：剥舞台指令与 markdown 记号，压空白；
         * 空结果返回 null（调用方跳过合成）。显示文本不做此处理。
         */
        fun forSpeech(text: String): String? {
            var s = text
            for (r in stageDirections) s = s.replace(r, " ")
            s = s.replace(wsRun, " ").trim()
            if (s.isEmpty()) return null
            // 清洗吞掉句末标点时补一个句号，避免语音戛然而止
            if (!s.last().let { it in "。！？!?…，,、；;：" } ) s += "。"
            return s
        }
    }
}

/** emotions.json 里一条情感参考：wav 文件名 + 参考文本。 */
data class EmotionRef(val wav: String, val text: String)

/**
 * assets/voices/miku/emotion/emotions.json 的读取器（带进程内缓存）。
 * 键为 Emotion.raw（大小写不敏感归一）；解析失败返回空 map，调用方回退用户单参考。
 */
object EmotionRefs {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Map<String, EmotionRef>>()

    fun load(context: android.content.Context): Map<String, EmotionRef> = cache.getOrPut("miku") {
        runCatching {
            val txt = context.assets.open("voices/miku/emotion/emotions.json")
                .bufferedReader().use { it.readText() }
            val obj = org.json.JSONObject(txt)
            buildMap {
                for (key in obj.keys()) {
                    val e = obj.optJSONObject(key) ?: continue
                    val wav = e.optString("wav").trim()
                    val text = e.optString("text").trim()
                    if (wav.isNotEmpty() && text.isNotEmpty()) put(key.trim().uppercase(), EmotionRef(wav, text))
                }
            }
        }.getOrDefault(emptyMap())
    }
}
