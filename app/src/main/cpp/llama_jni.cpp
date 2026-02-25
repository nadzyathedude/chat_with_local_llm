#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <mutex>
#include <atomic>

#include "llama.h"
#include "common.h"

#define TAG "LlamaJNI"
#define LOG_I(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOG_E(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static llama_sampler * g_sampler = nullptr;
static const llama_vocab * g_vocab = nullptr;
static std::mutex g_mutex;
static std::atomic<bool> g_stop_generation{false};

static void llama_log_callback(enum ggml_log_level level, const char * text, void * /*user_data*/) {
    if (level == GGML_LOG_LEVEL_ERROR) {
        LOG_E("%s", text);
    } else {
        LOG_I("%s", text);
    }
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_myapplication_inference_LlamaBridge_loadModel(
        JNIEnv *env, jobject /*thiz*/,
        jstring model_path, jint n_ctx, jint n_threads) {
    std::lock_guard<std::mutex> lock(g_mutex);

    // Clean up previous state
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_vocab = nullptr;

    llama_log_set(llama_log_callback, nullptr);
    llama_backend_init();

    const char *path = env->GetStringUTFChars(model_path, nullptr);
    LOG_I("Loading model: %s", path);

    // Load model
    auto model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0; // CPU only on Android
    g_model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(model_path, path);

    if (!g_model) {
        LOG_E("Failed to load model");
        return JNI_FALSE;
    }

    g_vocab = llama_model_get_vocab(g_model);

    // Create context
    auto ctx_params = llama_context_default_params();
    ctx_params.n_ctx = n_ctx > 0 ? n_ctx : 2048;
    ctx_params.n_threads = n_threads > 0 ? n_threads : 4;
    ctx_params.n_threads_batch = ctx_params.n_threads;
    ctx_params.n_batch = 512;
    ctx_params.flash_attn = true;
    ctx_params.no_perf = true;

    g_ctx = llama_init_from_model(g_model, ctx_params);
    if (!g_ctx) {
        LOG_E("Failed to create context");
        llama_model_free(g_model);
        g_model = nullptr;
        g_vocab = nullptr;
        return JNI_FALSE;
    }

    // Create sampler chain
    auto sparams = llama_sampler_chain_default_params();
    g_sampler = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(g_sampler, llama_sampler_init_min_p(0.05f, 1));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    LOG_I("Model loaded successfully");
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_example_myapplication_inference_LlamaBridge_startCompletion(
        JNIEnv *env, jobject /*thiz*/, jstring prompt) {
    std::lock_guard<std::mutex> lock(g_mutex);

    if (!g_ctx || !g_model || !g_vocab) {
        LOG_E("Model not loaded");
        return -1;
    }

    g_stop_generation = false;
    llama_kv_cache_clear(g_ctx);

    const char *prompt_cstr = env->GetStringUTFChars(prompt, nullptr);
    std::string prompt_str(prompt_cstr);
    env->ReleaseStringUTFChars(prompt, prompt_cstr);

    // Tokenize the prompt
    int n_prompt_max = prompt_str.length() + 128;
    std::vector<llama_token> tokens(n_prompt_max);
    int n_tokens = llama_tokenize(g_vocab, prompt_str.c_str(), prompt_str.length(),
                                   tokens.data(), n_prompt_max, true, true);
    if (n_tokens < 0) {
        tokens.resize(-n_tokens);
        n_tokens = llama_tokenize(g_vocab, prompt_str.c_str(), prompt_str.length(),
                                   tokens.data(), -n_tokens, true, true);
    }
    tokens.resize(n_tokens);

    LOG_I("Prompt tokenized: %d tokens", n_tokens);

    // Decode prompt
    llama_batch batch = llama_batch_get_one(tokens.data(), tokens.size());
    if (llama_decode(g_ctx, batch) != 0) {
        LOG_E("Failed to decode prompt");
        return -1;
    }

    return n_tokens;
}

JNIEXPORT jstring JNICALL
Java_com_example_myapplication_inference_LlamaBridge_completionLoop(
        JNIEnv *env, jobject /*thiz*/) {
    if (!g_ctx || !g_model || !g_sampler || !g_vocab) {
        return env->NewStringUTF("");
    }

    if (g_stop_generation) {
        return nullptr;
    }

    // Sample next token
    llama_token new_token = llama_sampler_sample(g_sampler, g_ctx, -1);
    llama_sampler_accept(g_sampler, new_token);

    // Check for end-of-generation
    if (llama_vocab_is_eog(g_vocab, new_token)) {
        return nullptr;
    }

    // Convert token to text
    char buf[256];
    int n = llama_token_to_piece(g_vocab, new_token, buf, sizeof(buf), 0, true);
    if (n < 0) {
        return env->NewStringUTF("");
    }

    std::string piece(buf, n);

    // Decode the new token for next iteration
    llama_batch batch = llama_batch_get_one(&new_token, 1);
    if (llama_decode(g_ctx, batch) != 0) {
        LOG_E("Failed to decode token");
        return nullptr;
    }

    return env->NewStringUTF(piece.c_str());
}

JNIEXPORT void JNICALL
Java_com_example_myapplication_inference_LlamaBridge_stopGeneration(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    g_stop_generation = true;
}

JNIEXPORT void JNICALL
Java_com_example_myapplication_inference_LlamaBridge_release(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_vocab = nullptr;

    llama_backend_free();
    LOG_I("Resources released");
}

JNIEXPORT jboolean JNICALL
Java_com_example_myapplication_inference_LlamaBridge_isModelLoaded(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    return (g_model != nullptr && g_ctx != nullptr) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_myapplication_inference_LlamaBridge_applyChatTemplate(
        JNIEnv *env, jobject /*thiz*/,
        jobjectArray roles, jobjectArray contents) {
    if (!g_model) {
        return env->NewStringUTF("");
    }

    int n_msg = env->GetArrayLength(roles);
    std::vector<llama_chat_message> messages(n_msg);
    std::vector<std::string> role_strs(n_msg);
    std::vector<std::string> content_strs(n_msg);

    for (int i = 0; i < n_msg; i++) {
        auto jrole = (jstring) env->GetObjectArrayElement(roles, i);
        auto jcontent = (jstring) env->GetObjectArrayElement(contents, i);
        const char *r = env->GetStringUTFChars(jrole, nullptr);
        const char *c = env->GetStringUTFChars(jcontent, nullptr);
        role_strs[i] = r;
        content_strs[i] = c;
        env->ReleaseStringUTFChars(jrole, r);
        env->ReleaseStringUTFChars(jcontent, c);
        messages[i].role = role_strs[i].c_str();
        messages[i].content = content_strs[i].c_str();
    }

    // Try to get template from model metadata
    const char * tmpl = llama_model_chat_template(g_model, nullptr);

    // First call to get required buffer size
    int buf_size = llama_chat_apply_template(tmpl, messages.data(), messages.size(),
                                              true, nullptr, 0);
    if (buf_size < 0) {
        LOG_E("Failed to apply chat template");
        return env->NewStringUTF("");
    }

    std::vector<char> buf(buf_size + 1);
    llama_chat_apply_template(tmpl, messages.data(), messages.size(),
                               true, buf.data(), buf.size());

    return env->NewStringUTF(buf.data());
}

JNIEXPORT void JNICALL
Java_com_example_myapplication_inference_LlamaBridge_updateSamplerParams(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jfloat temperature, jint top_k, jfloat top_p, jfloat min_p) {
    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_sampler) {
        llama_sampler_free(g_sampler);
    }

    auto sparams = llama_sampler_chain_default_params();
    g_sampler = llama_sampler_chain_init(sparams);
    if (top_k > 0) {
        llama_sampler_chain_add(g_sampler, llama_sampler_init_top_k(top_k));
    }
    if (top_p > 0.0f && top_p < 1.0f) {
        llama_sampler_chain_add(g_sampler, llama_sampler_init_top_p(top_p, 1));
    }
    if (min_p > 0.0f) {
        llama_sampler_chain_add(g_sampler, llama_sampler_init_min_p(min_p, 1));
    }
    llama_sampler_chain_add(g_sampler, llama_sampler_init_temp(temperature));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
}

} // extern "C"
