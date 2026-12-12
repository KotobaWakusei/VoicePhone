package dev.ygkali.vocalchat.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * M5 任务 D：看图能力（云端 VL）。
 * OpenAI 兼容 chat/completions 多模态请求，请求格式抄 MikuChat gallery_service.py 的调用方式
 * （messages.content 数组：[{type:"text"...},{type:"image_url", image_url:{url:"data:image/jpeg;base64,..."}}]）。
 * provider 抽象：baseUrl + model 都可配——默认 SiliconFlow Qwen3-VL，可切智谱 (…/api/paas/v4 + glm-4v-flash)。
 * 阻塞式请求，调用方须在 IO 线程。
 */
class VisionClient(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
) {
    /** VL 一次请求的两个产物：图片客观描述（进 LLM 历史占位）+ 角色口吻回复（进对话流）。 */
    data class VisionReply(
        val description: String?,
        val reply: String,
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Blocking; call from a worker thread. */
    fun describe(imageBase64Jpeg: String, personaName: String, personaPrompt: String, userText: String): VisionReply {
        val prompt = buildString {
            append("用户在聊天里发来一张图片")
            if (userText.isNotBlank()) append("，并附言：「").append(userText).append("」")
            append("。请严格分两段回复：\n")
            append("第一段：只用一行、不超过30字，客观描述这张图的内容（不要角色口吻，不要前缀）。\n")
            append("第二段：以「").append(personaName)
            append("」的身份和口吻回应这张图片和用户，简短口语化，不要任何前缀。\n")
            append("角色设定：").append(personaPrompt)
        }
        val payload = JSONObject().apply {
            put("model", model)
            put("max_tokens", 400)
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", JSONArray()
                    .put(JSONObject().put("type", "text").put("text", prompt))
                    .put(JSONObject().put("type", "image_url").put(
                        "image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64Jpeg"))))
            }))
        }
        val request = Request.Builder()
            .url(chatUrl())
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("VL HTTP ${response.code}: ${body.take(300)}")
            val content = JSONObject(body).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content").orEmpty().trim()
            return splitDescription(content)
        }
    }

    /** 约定第一行是图片描述、其余是角色回复；解析不出就整段当回复（描述为 null，占位退化为通用文案）。 */
    private fun splitDescription(content: String): VisionReply {
        val idx = content.indexOf('\n')
        if (idx <= 0) return VisionReply(null, content)
        val first = content.substring(0, idx).trim()
            .removePrefix("[图片描述]").trim()
            .removeSuffix("：").removeSuffix(":").trim()
        val rest = content.substring(idx + 1).trim()
        return if (rest.isNotEmpty()) VisionReply(first.ifEmpty { null }, rest) else VisionReply(null, content)
    }

    /** 与 LlmClient 同规则；兼容 /v1（SiliconFlow）与 /v4（智谱）结尾。 */
    private fun chatUrl(): String {
        val base = baseUrl.trimEnd('/')
        return if (base.endsWith("/v1") || base.endsWith("/v4")) "$base/chat/completions"
        else "$base/v1/chat/completions"
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.siliconflow.cn/v1"
        const val DEFAULT_MODEL = "Qwen/Qwen3-VL-235B-A22B-Instruct"

        /**
         * 选图 → 压缩：EXIF 旋转 → 最长边 1024 → JPEG q80 → base64。
         * 同时把压缩后 jpg 落盘 files/chat_images/（气泡缩略图与消息持久化共用），返回 (base64, 本地路径)。
         */
        fun compressAndStore(context: Context, uri: Uri): Pair<String, String>? {
            val bytes = readDownscaled(context, uri, MAX_EDGE) ?: return null
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val dir = File(context.filesDir, "chat_images").apply { mkdirs() }
            val f = File(dir, "img_${System.currentTimeMillis()}.jpg")
            runCatching { f.writeBytes(bytes) }
            return b64 to f.absolutePath
        }

        private const val MAX_EDGE = 1024

        private fun readDownscaled(context: Context, uri: Uri, maxEdge: Int): ByteArray? {
            return runCatching {
                val resolver = context.contentResolver
                // 1) 量尺寸，算 inSampleSize
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxEdge || bounds.outHeight / (sample * 2) >= maxEdge) sample *= 2
                // 2) 解码
                val raw = resolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return null
                // 3) EXIF 方向矫正（框架 ExifInterface，免加依赖）
                val rotation = runCatching {
                    resolver.openInputStream(uri)?.use { stream ->
                        when (ExifInterface(stream).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                            else -> 0f
                        }
                    } ?: 0f
                }.getOrDefault(0f)
                var bmp = if (rotation != 0f) {
                    val m = Matrix().apply { postRotate(rotation) }
                    Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                } else raw
                // 4) 仍超长边则整体缩放
                val longest = maxOf(bmp.width, bmp.height)
                if (longest > maxEdge) {
                    val scale = maxEdge.toFloat() / longest
                    bmp = Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * scale).toInt().coerceAtLeast(1),
                        (bmp.height * scale).toInt().coerceAtLeast(1),
                        true,
                    )
                }
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
                out.toByteArray()
            }.getOrNull()
        }

        /** 气泡缩略图：从落盘 jpg 按需解码小图（默认长边约 240px），避免整图驻留内存。 */
        fun loadThumb(path: String, maxEdge: Int = 240): Bitmap? {
            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
}
