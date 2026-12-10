package dev.ygkali.voicephone.llm

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Minimal OpenAI-compatible chat-completions client
 * (POST {base}/v1/chat/completions, Bearer key, non-streaming).
 */
class LlmClient(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Blocking; call from a worker thread. Returns the assistant reply text. */
    fun chat(messages: List<Pair<String, String>>): String {
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                messages.forEach { (role, content) ->
                    put(JSONObject().put("role", role).put("content", content))
                }
            })
        }
        val request = Request.Builder()
            .url(chatUrl())
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("LLM HTTP ${response.code}: ${body.take(300)}")
            val json = JSONObject(body)
            return json.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content").orEmpty().trim()
        }
    }

    private fun chatUrl(): String {
        val base = baseUrl.trimEnd('/')
        return if (base.endsWith("/v1")) "$base/chat/completions" else "$base/v1/chat/completions"
    }

    companion object {
        /** Settings-page connectivity probe: send a trivial ping, return the reply. */
        fun testEndpoint(baseUrl: String, apiKey: String, model: String): String =
            LlmClient(baseUrl, apiKey, model)
                .chat(listOf("user" to "ping"))

        fun from(url: String, key: String, model: String) = LlmClient(url, key, model)
    }
}
