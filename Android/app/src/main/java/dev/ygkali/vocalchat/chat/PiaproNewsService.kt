package dev.ygkali.vocalchat.chat

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/** 单条新闻：标题 / 已格式化的日期 / 原文链接。 */
data class MikuNewsItem(val title: String, val date: String, val url: String)

/**
 * Piapro 官方动态抓取：抓初音ミク公式ブログ RSS（https://blog.piapro.net/feed），
 * 逻辑照抄 MikuChat 后端 news_service.py 的 _get_piapro_news——正则抽 item 的
 * title/link/pubDate，去 CDATA，RFC822 日期转「yyyy-MM-dd HH:mm」。
 * 请求带浏览器 UA 与 10s 超时；网络/HTTP 失败抛异常，由页面转成错误态。
 */
object PiaproNewsService {
    /** 抓取失败/空列表时的兜底外链：Piapro 官方博客首页。 */
    const val PIAPRO_HOME = "https://blog.piapro.net/"

    private const val FEED_URL = "https://blog.piapro.net/feed"
    private val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val itemRegex = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
    private val titleRegex = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
    private val linkRegex = Regex("<link>(.*?)</link>", RegexOption.DOT_MATCHES_ALL)
    private val dateRegex = Regex("<pubDate>(.*?)</pubDate>", RegexOption.DOT_MATCHES_ALL)

    /** 抓取并解析；失败抛异常。 */
    suspend fun fetchNews(): List<MikuNewsItem> = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(FEED_URL).header("User-Agent", USER_AGENT).build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
        parseFeed(body)
    }

    /** RSS XML → 列表；title 为空的条目跳过。 */
    fun parseFeed(xml: String): List<MikuNewsItem> = itemRegex.findAll(xml).mapNotNull { match ->
        val item = match.groupValues[1]
        val title = titleRegex.find(item)?.groupValues?.get(1)?.trim()
            ?.removePrefix("<![CDATA[")?.removeSuffix("]]>")?.trim().orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val link = linkRegex.find(item)?.groupValues?.get(1)?.trim()
            ?.removePrefix("<![CDATA[")?.removeSuffix("]]>").orEmpty()
        val rawDate = dateRegex.find(item)?.groupValues?.get(1)?.trim().orEmpty()
        MikuNewsItem(unescape(title), formatDate(rawDate).ifBlank { rawDate }, link)
    }.toList()

    // "Fri, 11 Dec 2026 09:30:46 +0000" → "2026-12-11 09:30"；解析失败返回空串，外层回退原文。
    private fun formatDate(rfc822: String): String = runCatching {
        val parsed = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).parse(rfc822)
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(parsed)
    }.getOrDefault("")

    private fun unescape(text: String): String = text
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}

/**
 * Miku News 开关：不动 AppSettingsRepository（并行代理共改风险），照它的风格直接写同一个
 * SharedPreferences（voicebox_settings），key 用下划线命名，默认关。
 */
object MikuNewsPrefs {
    private const val PREFS_NAME = "voicebox_settings"
    private const val KEY_NEWS_ENABLED = "news_enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NEWS_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_NEWS_ENABLED, enabled).apply()
    }
}
