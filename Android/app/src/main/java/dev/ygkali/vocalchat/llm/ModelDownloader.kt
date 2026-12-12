package dev.ygkali.vocalchat.llm

import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 模型下载器：ModelScope 国内 CDN，断点续传（Range），进度回调（IO 线程、每 1% 节流）。
 * 目标路径 context.filesDir/models/<MODEL_FILE_NAME>。
 */
object ModelDownloader {

    /** 下载模型；返回最终 .gguf 文件。失败抛异常；onProgress ∈ [0,1]，在 IO 线程回调（每 1% 一次）。 */
    suspend fun download(
        modelsDir: File,
        onProgress: (Float) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        modelsDir.mkdirs()
        val target = File(modelsDir, LlmRuntime.MODEL_FILE_NAME)
        if (target.exists() && target.length() >= LlmRuntime.MODEL_BYTES) {
            onProgress(1f)
            return@withContext target
        }

        val part = File(modelsDir, LlmRuntime.MODEL_FILE_NAME + ".part")
        val startFrom = if (part.exists()) part.length() else 0L

        val conn = URL(LlmRuntime.MODEL_URL).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 20_000
            conn.readTimeout = 120_000
            conn.instanceFollowRedirects = true
            if (startFrom > 0) conn.setRequestProperty("Range", "bytes=$startFrom-")

            val code = conn.responseCode
            require(code == 200 || code == 206) { "模型下载 HTTP $code" }

            val total = LlmRuntime.MODEL_BYTES
            var lastPct = -1
            RandomAccessFile(part, "rw").use { raf ->
                raf.seek(startFrom)
                conn.inputStream.use { input ->
                    val buf = ByteArray(256 * 1024)
                    var downloaded = startFrom
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        downloaded += n
                        val pct = (downloaded * 100 / total).toInt()
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct / 100f)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }

        require(part.length() >= LlmRuntime.MODEL_BYTES) {
            "下载不完整（${part.length()}/${LlmRuntime.MODEL_BYTES}），请重试续传"
        }
        check(part.renameTo(target)) { "下载完成但重命名失败" }
        LlmRuntime.release() // 释放旧引擎（若有），下次推理按新模型重新加载
        onProgress(1f)
        target
    }
}