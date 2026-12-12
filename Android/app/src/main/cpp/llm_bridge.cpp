// VocalChat 本地 LLM JNI 桥接 —— llama.cpp C API 封装。
// 参考官方 examples/simple/simple.cpp，改用 llama_process + llama_batch_ext（最新 API）。
#include <jni.h>
#include <string>
#include <vector>
#include <cstring>

#include "llama.h"

struct LlamaInstance {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_sampler * smpl = nullptr;
    int n_ctx = 4096;
};

static std::string g_last_error;

// 用 llama_batch_ext 填一批 tokens（pos 从 0 连续，只输出最后一个 token 的 logits）
static void fill_batch(llama_batch_ext * batch, const llama_token * tokens, int n_tokens, llama_pos pos_0) {
    llama_batch_ext_clear(batch);
    for (int i = 0; i < n_tokens; ++i) {
        const int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
        llama_pos p = pos_0 + i;
        llama_batch_ext_set_pos(batch, idx, &p);
    }
    llama_batch_ext_set_output_logits(batch, n_tokens - 1, true);
}

// Qwen2.5 系列 chat 模板（手工拼接，后续可换成 llama_model_chat_template 读取模型内置模板）
static std::string build_qwen_prompt(const std::string & system, const std::string & user) {
    std::string prompt;
    if (!system.empty()) {
        prompt += "<|im_start|>system\n";
        prompt += system;
        prompt += "<|im_end|>\n";
    }
    prompt += "<|im_start|>user\n";
    prompt += user;
    prompt += "<|im_end|>\n";
    prompt += "<|im_start|>assistant\n";
    return prompt;
}

// ==================== 创建实例 ====================
extern "C" JNIEXPORT jlong JNICALL
Java_dev_ygkali_vocalchat_llm_LlamaEngine_nativeCreate(
        JNIEnv * env, jobject, jstring j_model_path, jint n_ctx, jint n_threads, jfloat temp) {
    const char * path = env->GetStringUTFChars(j_model_path, nullptr);
    if (!path) { g_last_error = "null model path"; return 0; }

    auto * inst = new LlamaInstance();
    if (n_ctx > 0) inst->n_ctx = n_ctx;
    const int nthreads = n_threads > 0 ? n_threads : 4;
    const float temperature = (temp > 0.0f && temp <= 2.0f) ? temp : 0.8f;

    llama_backend_init();

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0; // 纯 CPU
    inst->model = llama_model_load_from_file(path, mparams);
    env->ReleaseStringUTFChars(j_model_path, path);
    if (!inst->model) { g_last_error = "model load failed"; delete inst; return 0; }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = inst->n_ctx;
    cparams.n_batch = 512;
    cparams.n_threads = nthreads;
    cparams.n_threads_batch = nthreads;
    cparams.no_perf = true;
    inst->ctx = llama_init_from_model(inst->model, cparams);
    if (!inst->ctx) {
        g_last_error = "context init failed";
        llama_model_free(inst->model);
        delete inst;
        return 0;
    }

    inst->vocab = llama_model_get_vocab(inst->model);

    // 采样链：top_k(40) → top_p(0.95) → temp → dist(随机种子)
    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    sparams.no_perf = true;
    inst->smpl = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(inst->smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(inst->smpl, llama_sampler_init_top_p(0.95f, 1));
    llama_sampler_chain_add(inst->smpl, llama_sampler_init_temp(temperature));
    llama_sampler_chain_add(inst->smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    return reinterpret_cast<jlong>(inst);
}

// ==================== 单轮对话 ====================
extern "C" JNIEXPORT jstring JNICALL
Java_dev_ygkali_vocalchat_llm_LlamaEngine_nativeChat(
        JNIEnv * env, jobject, jlong ptr, jstring j_system, jstring j_user, jint max_tokens) {
    auto * inst = reinterpret_cast<LlamaInstance *>(ptr);
    if (!inst || !inst->ctx) return env->NewStringUTF("");

    const char * system = env->GetStringUTFChars(j_system, nullptr);
    const char * user = env->GetStringUTFChars(j_user, nullptr);
    std::string prompt = build_qwen_prompt(system ? system : "", user ? user : "");
    env->ReleaseStringUTFChars(j_system, system);
    env->ReleaseStringUTFChars(j_user, user);

    // tokenize：先问尺寸，再正式切
    const int n_prompt = -llama_tokenize(inst->vocab, prompt.c_str(), (int) prompt.size(),
                                         nullptr, 0, true, true);
    if (n_prompt <= 0) return env->NewStringUTF("");
    std::vector<llama_token> prompt_tokens((size_t) n_prompt);
    if (llama_tokenize(inst->vocab, prompt.c_str(), (int) prompt.size(),
                       prompt_tokens.data(), n_prompt, true, true) < 0) {
        return env->NewStringUTF("");
    }

    const int n_predict = max_tokens > 0 ? max_tokens : 512;

    llama_batch_ext * batch = llama_batch_ext_init(inst->ctx);
    int cur_n = n_prompt;
    fill_batch(batch, prompt_tokens.data(), n_prompt, 0);

    std::string result;
    for (int step = 0; step < n_predict; ++step) {
        if (llama_process(inst->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            g_last_error = "decode failed";
            break;
        }

        const llama_token id = llama_sampler_sample(inst->smpl, inst->ctx, -1);
        if (llama_vocab_is_eog(inst->vocab, id)) break;

        char buf[256];
        const int m = llama_token_to_piece(inst->vocab, id, buf, sizeof(buf), 0, true);
        if (m > 0) result.append(buf, m);

        fill_batch(batch, &id, 1, cur_n);
        cur_n++;
    }

    llama_batch_ext_free(batch);
    return env->NewStringUTF(result.c_str());
}

// ==================== 释放 ====================
extern "C" JNIEXPORT void JNICALL
Java_dev_ygkali_vocalchat_llm_LlamaEngine_nativeRelease(JNIEnv *, jobject, jlong ptr) {
    auto * inst = reinterpret_cast<LlamaInstance *>(ptr);
    if (!inst) return;
    if (inst->smpl) llama_sampler_free(inst->smpl);
    if (inst->ctx) llama_free(inst->ctx);
    if (inst->model) llama_model_free(inst->model);
    delete inst;
}