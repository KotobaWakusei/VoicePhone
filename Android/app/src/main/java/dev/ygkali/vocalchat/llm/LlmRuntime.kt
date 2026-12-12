package dev.ygkali.vocalchat.llm

import android.content.Context
import java.io.File

/**
 * 本地 LLM 运行时：单例持有 [LlamaEngine]，线程安全串行化 chat 调用。
 *
 * 职责边界：这里只管「引擎生命周期 + 推理 + 模型文件是否就绪」；
 * 模型下载在 [ModelDownloader]，进度/续传在那里。
 */
object LlmRuntime {

    const val MODEL_FILE_NAME = "qwen2.5-1.5b-instruct-q4_k_m.gguf"
    const val MODEL_BYTES = 1_117_320_736L   // Qwen2.5-1.5B-Instruct Q4_K_M（ModelScope 实测）
    const val MODEL_URL =
        "https://modelscope.cn/api/v1/models/Qwen/Qwen2.5-1.5B-Instruct-GGUF/repo" +
        "?Revision=master&FilePath=$MODEL_FILE_NAME"

    private val lock = Any()
    private var engine: LlamaEngine? = null
    private var modelsDir: File? = null

    fun init(context: Context) {
        modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    }

    fun modelFile(): File? = modelsDir?.let { File(it, MODEL_FILE_NAME) }

    fun isModelReady(): Boolean =
        modelFile()?.let { it.exists() && it.length() >= MODEL_BYTES } == true

    /** 串行推理；模型未就绪或推理失败返回 null（由调用方降级到云端）。 */
    fun chat(system: String, user: String, maxTokens: Int = 512): String? = synchronized(lock) {
        val file = modelFile() ?: return null
        if (!file.exists()) return null
        val eng = engine ?: run {
            val e = LlamaEngine(file.absolutePath)
            if (!e.load()) { e.release(); return null }
            engine = e
            e
        }
        val out = eng.chat(system, user, maxTokens)
        out.ifEmpty { null }
    }

    /** 释放引擎，下一次 chat 时按需重新加载（例如下载完新模型后调用）。 */
    fun release() = synchronized(lock) {
        engine?.release()
        engine = null
    }
}