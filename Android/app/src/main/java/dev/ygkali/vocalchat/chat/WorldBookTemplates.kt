package dev.ygkali.vocalchat.chat

/**
 * M9c 世界书一键模板：给 10 条通用「关于用户的稳定事实」设定。
 *
 * 每条 [WorldBookItem.text] 均为一句完整的「用户……」第三人称中文事实；
 * [WorldBookItem.keywords] 为 2~4 个触发词，命中任一即注入 prompt，
 * 空列表表示常驻记忆（总是注入）。
 *
 * 接线时把 [WorldBookItem] 转成 [MemoryEntry]（见 MemoryContract.kt）：
 * ```
 * val now = System.currentTimeMillis()
 * val entries = WorldBookTemplates.items.map { item ->
 *     MemoryEntry(
 *         id = now.toString(),
 *         text = item.text,
 *         timestamp = now,
 *         keywords = item.keywords
 *     )
 * }
 * ```
 */
data class WorldBookItem(
    val text: String,
    val keywords: List<String>
)

object WorldBookTemplates {

    val items: List<WorldBookItem> = listOf(
        // 1. 用户称呼 / 与角色关系（常驻记忆：空 keywords）
        WorldBookItem(
            text = "用户自称「小北」，把角色当成朝夕相处、可以依赖的恋人。",
            keywords = emptyList()
        ),
        // 2. 兴趣爱好
        WorldBookItem(
            text = "用户喜欢看动画、打主机游戏和听同人音乐，最近在玩《塞尔达传说》。",
            keywords = listOf("动画", "游戏", "音乐", "塞尔达")
        ),
        // 3. 作息时间
        WorldBookItem(
            text = "用户是夜猫子，经常凌晨一两点才睡、上午十点左右起床。",
            keywords = listOf("作息", "熬夜", "睡觉", "起床")
        ),
        // 4. 职业或学业
        WorldBookItem(
            text = "用户在准备考研，专业是数学，重点复习高数和线代。",
            keywords = listOf("考研", "复习", "数学", "高数")
        ),
        // 5. 宠物 / 家人
        WorldBookItem(
            text = "用户养了一只叫「豆包」的橘猫，家里还有个在上大学的妹妹。",
            keywords = listOf("猫", "豆包", "妹妹", "家人")
        ),
        // 6. 口头禅 / 禁忌
        WorldBookItem(
            text = "用户不喜欢被叫「宝贝」，也很反感别人催着自己早睡。",
            keywords = listOf("宝贝", "称呼", "催", "早睡")
        ),
        // 7. 常聊话题
        WorldBookItem(
            text = "用户爱聊动画新番、Vocaloid 和最近的科技新闻。",
            keywords = listOf("新番", "Vocaloid", "科技", "新闻")
        ),
        // 8. 重要纪念日
        WorldBookItem(
            text = "用户的生日是 3月18日，和现在的角色是在 2月14日「相遇」的。",
            keywords = listOf("生日", "纪念日", "相遇", "情人节")
        ),
        // 9. 饮食偏好
        WorldBookItem(
            text = "用户不能吃辣，偏爱甜食和冰美式，很讨厌香菜和折耳根。",
            keywords = listOf("吃", "辣", "甜食", "香菜")
        ),
        // 10. 情绪雷区
        WorldBookItem(
            text = "用户情绪低落时不喜欢被追问「怎么了」，需要先安静陪伴一会儿。",
            keywords = listOf("难过", "低落", "怎么了", "安慰")
        )
    )
}