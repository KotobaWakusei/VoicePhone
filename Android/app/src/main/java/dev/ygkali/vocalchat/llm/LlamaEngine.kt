package dev.ygkali.vocalchat.llm

/**
 * 本地 LLM 推理引擎（llama.cpp JNI 绑定，见 cpp/llm_bridge.cpp）。
 *
 * 线程约定：load() / chat() / release() 均须在后台线程调用（内部无锁），
 * 由调用方（ChatViewModel 的 Executor）保证单线程串行。
 */
class LlamaEngine(private val modelPath: String) {

    companion object {
        init {
            System.loadLibrary("vocalchat-llm")
        }
    }

    private external fun nativeCreate(modelPath: String, nCtx: Int, nThreads: Int, temp: Float): Long
    private external fun nativeChat(ptr: Long, system: String, user: String, maxTokens: Int): String
    private external fun nativeRelease(ptr: Long)

    private var ptr: Long = 0
    private var released = false

    /** 阻塞加载模型。返回是否加载成功。 */
    fun load(nCtx: Int = 4096, nThreads: Int = 4, temp: Float = 0.8f): Boolean {
        if (released) return false
        if (ptr != 0L) return true
        ptr = nativeCreate(modelPath, nCtx, nThreads, temp)
        return ptr != 0L
    }

    fun isLoaded(): Boolean = ptr != 0L

    /** 阻塞推理一次，返回模型回复文本。 */
    fun chat(system: String, user: String, maxTokens: Int = 512): String {
        if (ptr == 0L) return ""
        return nativeChat(ptr, system, user, maxTokens)
    }

    fun release() {
        if (released) return
        released = true
        if (ptr != 0L) {
            nativeRelease(ptr)
            ptr = 0L
        }
    }
}