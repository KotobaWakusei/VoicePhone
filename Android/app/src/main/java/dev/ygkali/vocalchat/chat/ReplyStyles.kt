package dev.ygkali.vocalchat.chat

/**
 * 回复风格预设。
 *
 * 借鉴 SillyTavern 的 Instruct / 风格后缀与 Open-LLM-VTuber 的 prompt 风格注入思路：
 * 每个风格持有一段完整、可直接拼接的 [suffixPrompt]，在构建 LLM 请求时追加到
 * system prompt 的尾部，用来改变 AI 的说话语气与风格。
 *
 * @property id   风格唯一标识（英文小写，稳定值）
 * @property name 展示用中文名
 * @property desc 一句话说明
 * @property suffixPrompt 注入到 system prompt 尾部的指令句（可直接拼接）
 */
data class ReplyStyle(
    val id: String,
    val name: String,
    val desc: String,
    val suffixPrompt: String,
)

/**
 * 内置回复风格的注册表与查询入口。
 */
object ReplyStyles {

    /** 默认风格 id，也是 [byId] 找不到目标时的回退项。 */
    const val DEFAULT_ID = "natural"

    /** 全部内置风格，按展示顺序排列，第一项为默认的自然风格。 */
    val styles: List<ReplyStyle> = listOf(
        ReplyStyle(
            id = "natural",
            name = "自然",
            desc = "平时的语气",
            suffixPrompt = "",
        ),
        ReplyStyle(
            id = "short",
            name = "简短",
            desc = "言简意赅，不啰嗦",
            suffixPrompt = "回复务必简短，尽量一句话以内，不展开。",
        ),
        ReplyStyle(
            id = "polite",
            name = "敬语",
            desc = "谦恭有礼，多用敬称",
            suffixPrompt = "全程用敬语，语气谦恭有礼，多用「您」「请」「失礼了」。",
        ),
        ReplyStyle(
            id = "playful",
            name = "俏皮",
            desc = "活泼调皮，爱用颜文字",
            suffixPrompt = "语气俏皮，爱用语气词和颜文字，时不时皮一下。",
        ),
        ReplyStyle(
            id = "emoji",
            name = "表情富",
            desc = "爱用 emoji 渲染情绪",
            suffixPrompt = "回复里多用 emoji 表情和颜文字渲染情绪。",
        ),
        ReplyStyle(
            id = "cyber",
            name = "赛博",
            desc = "冷静精准，偶发冷幽默",
            suffixPrompt = "像冷静的赛博 AI 那样说话，克制精准，偶发冷幽默，句末可带简短状态标记。",
        ),
        ReplyStyle(
            id = "literary",
            name = "文艺",
            desc = "带文学性的叙述口吻",
            suffixPrompt = "用带一点文学性的叙述口吻，遣词讲究但不掉书袋。",
        ),
        ReplyStyle(
            id = "tsundere",
            name = "傲娇",
            desc = "嘴上不饶人，心里在意",
            suffixPrompt = "用傲娇语气：心里在意嘴上不饶人，常「哼」一声，被戳穿先否认再小声补真心话。",
        ),
    )

    /** [id] 到 [ReplyStyle] 的缓存索引，保证 O(1) 查询。 */
    private val byIdCache: Map<String, ReplyStyle> =
        styles.associateBy(ReplyStyle::id)

    /**
     * 按 [id] 查找回复风格。
     *
     * 回退规则：找不到 [id] 对应的风格时，返回 [DEFAULT_ID]（即 "natural" 自然风格）；
     * 若连默认项也不存在（正常情况下不会发生），则回退到 [styles] 的第一项。
     * 因此该函数永远返回非空结果。
     */
    fun byId(id: String): ReplyStyle =
        byIdCache[id] ?: byIdCache.getValue(DEFAULT_ID)
}