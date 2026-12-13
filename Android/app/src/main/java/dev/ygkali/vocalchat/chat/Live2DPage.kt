package dev.ygkali.vocalchat.chat

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.delay

/**
 * Live2D 立绘页：WebView 承载 pixi + pixi-live2d-display + Cubism Core，
 * 页面与胶水 JS 位于 assets/live2d/（index.html + live2d-glue.js）。
 *
 * 数据流：
 * - 情感：订阅 [ChatViewModel.speakingEmotion]（与 A 代理约定的接口），值变化即
 *   evaluateJavascript 调 window.Live2D.setEmotion(name)；
 * - 说话：轮询 [ChatViewModel.voicePlayer].playingPath（与 ChatThreadPage 同款近似判断，
 *   正在播任一语音即视为说话中），变化即调 window.Live2D.setSpeaking(bool)。
 *   TODO(口型): 后续接播放振幅/进度驱动真实口型，替换 JS 侧假口型正弦。
 *
 * 生命周期：AnimatedVisibility 隐藏即离开组合，WebView 随之销毁；再次显示会重载页面，
 * 初始情感/说话状态由下方就绪轮询重推，不丢状态。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Live2DPage(chat: ChatViewModel, modifier: Modifier = Modifier) {
    val emotion by chat.speakingEmotion.collectAsState()
    var speaking by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }

    // 说话中检测：playingPath 非空即在播（近似；不改 A 的文件，留 TODO 接振幅口型）
    LaunchedEffect(Unit) {
        while (true) {
            speaking = chat.voicePlayer?.playingPath != null
            delay(200)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                // 模型 moc3/动作经 XHR、贴图经 Image 加载 file:// 资产，必须放开 file 域访问。
                // 页面只加载内置 assets，不渲染任何外部内容，风险可控。
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = true
                settings.mediaPlaybackRequiresUserGesture = false
                setBackgroundColor(Color.TRANSPARENT) // 透明：聊天背景透出
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        // 兜底：装载期间的下发会被胶水层 window.Live2D 守卫吞掉，
                        // 就绪轮询（下方 LaunchedEffect）会重推当前状态。
                    }
                }
                web = this
                loadUrl("file:///android_asset/live2d/index.html")
            }
        },
    )

    // 离开组合即销毁（AnimatedVisibility 隐藏后触发）
    DisposableEffect(Unit) {
        onDispose {
            web?.apply {
                stopLoading()
                loadUrl("about:blank") // 释放 GL 上下文
                destroy()
            }
            web = null
        }
    }

    // 就绪后重推一次当前状态：JS 脚本同步执行，就绪前 evaluateJavascript 调用是空操作
    LaunchedEffect(Unit) {
        val w = web ?: return@LaunchedEffect
        repeat(50) { // 最多等 ~5s
            val r = suspendCoroutine { c ->
                w.evaluateJavascript("window.Live2D&&Live2D.isReady()?1:0") { c.resume(it) }
            }
            if (r?.contains("1") == true) {
                w.evaluateJavascript(
                    "window.Live2D&&Live2D.setEmotion(${jsQuote(emotion)});Live2D.setSpeaking($speaking)",
                    null,
                )
                return@LaunchedEffect
            }
            delay(100)
        }
    }

    // 情感变化 -> setEmotion（首组合也会推一次，与就绪重推幂等）
    LaunchedEffect(emotion) {
        web?.evaluateJavascript("window.Live2D&&Live2D.setEmotion(${jsQuote(emotion)})", null)
    }

    // 说话变化 -> setSpeaking
    LaunchedEffect(speaking) {
        web?.evaluateJavascript("window.Live2D&&Live2D.setSpeaking($speaking)", null)
    }

    // 真实口型：振幅包络变化 -> setMouthTrack(数组, 帧长 ms)
    LaunchedEffect(chat.mouthTrack) {
        val json = chat.mouthTrack.joinToString(",") { it.toString() }
        web?.evaluateJavascript(
            "window.Live2D&&Live2D.setMouthTrack([$json],${chat.mouthFrameMs})",
            null,
        )
    }
}

/** 情感名只含大写字母/下划线（Emotion.raw），防御性再转义一次引号反斜杠。 */
private fun jsQuote(s: String): String =
    "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
