#include <jni.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <cstdio>
#include <unistd.h>
#include <string>
#include <thread>
#include <vector>
#include "llama.h"

namespace {
std::atomic<bool> cancelled{false};
std::once_flag backend_once;
// All model ownership changes are serialized by the Java executor.
std::unique_ptr<llama_model, decltype(&llama_model_free)> cached_model(nullptr, llama_model_free);
void quiet_log(enum ggml_log_level, const char *, void *) {}
bool stop_decode(void *) { return cancelled.load(); }
bool continue_loading(float, void *) { return !cancelled.load(); }
// A token limit can end in the middle of a UTF-8 code point.
void trim_incomplete_utf8_suffix(std::string &text) {
    size_t start = text.size();
    while (start > 0 && (static_cast<unsigned char>(text[start - 1]) & 0xc0) == 0x80) --start;
    if (start == 0) { text.clear(); return; }
    --start;
    unsigned char lead = static_cast<unsigned char>(text[start]);
    size_t expected = lead < 0x80 ? 1 : (lead >= 0xc2 && lead <= 0xdf ? 2 :
        (lead >= 0xe0 && lead <= 0xef ? 3 : (lead >= 0xf0 && lead <= 0xf4 ? 4 : 1)));
    if (text.size() - start < expected) text.resize(start);
}
void fail(JNIEnv *env, const char *message) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), message);
}
}

extern "C" JNIEXPORT void JNICALL
Java_app_kairos_productivity_KairosLocalModelPlugin_resetNative(JNIEnv *, jclass) {
    cancelled.store(false);
}

extern "C" JNIEXPORT void JNICALL
Java_app_kairos_productivity_KairosLocalModelPlugin_cancelNative(JNIEnv *, jclass) {
    cancelled.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_app_kairos_productivity_KairosLocalModelPlugin_releaseNative(JNIEnv *, jclass) {
    cached_model.reset();
}

// Single worker on the Java side owns the entire lifetime. No app data, files or
// model output is logged, no network transport or tool execution is implemented.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_kairos_productivity_KairosLocalModelPlugin_generateNative(
        JNIEnv *env, jclass, jint assetFd, jlong assetOffset, jbyteArray promptBytes) {
    std::call_once(backend_once, [] { llama_log_set(quiet_log, nullptr); llama_backend_init(); });
    const jsize length = env->GetArrayLength(promptBytes);
    if (length < 1 || length > 12000) { fail(env, "prompt_size_error"); return nullptr; }
    std::string prompt(static_cast<size_t>(length), '\0');
    env->GetByteArrayRegion(promptBytes, 0, length, reinterpret_cast<jbyte *>(&prompt[0]));
    if (env->ExceptionCheck()) return nullptr;

    if (!cached_model) {
        int file_descriptor = dup(assetFd);
        if (file_descriptor < 0) { fail(env, "model_open_failed"); return nullptr; }
        std::unique_ptr<FILE, decltype(&fclose)> file(fdopen(file_descriptor, "rb"), fclose);
        if (!file) { close(file_descriptor); fail(env, "model_open_failed"); return nullptr; }
        if (fseeko(file.get(), static_cast<off_t>(assetOffset), SEEK_SET) != 0) {
            fail(env, "model_seek_failed"); return nullptr;
        }
        auto mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.load_mode = LLAMA_LOAD_MODE_MMAP;
        mp.progress_callback = continue_loading;
        std::unique_ptr<llama_model, decltype(&llama_model_free)> loaded(
            llama_model_load_from_file_ptr(file.get(), mp), llama_model_free);
        // Some APKs do not align the asset for mmap; fall back to loading in RAM.
        if (!loaded && !cancelled && fseeko(file.get(), static_cast<off_t>(assetOffset), SEEK_SET) == 0) {
            mp.load_mode = LLAMA_LOAD_MODE_NONE;
            loaded.reset(llama_model_load_from_file_ptr(file.get(), mp));
        }
        if (!loaded || cancelled) { fail(env, cancelled ? "cancelled" : "model_load_failed"); return nullptr; }
        cached_model = std::move(loaded);
    }
    const llama_vocab *vocab = llama_model_get_vocab(cached_model.get());
    int threads = std::max(1u, std::min(4u, std::thread::hardware_concurrency()));
    auto cp = llama_context_default_params();
    cp.n_ctx = 1536; cp.n_batch = 256; cp.n_ubatch = 256;
    cp.n_threads = threads; cp.n_threads_batch = threads;
    cp.abort_callback = stop_decode;
    std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(cached_model.get(), cp), llama_free);
    if (!ctx) { fail(env, "context_create_failed"); return nullptr; }
    int n = -llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()), nullptr, 0, true, true);
    if (n <= 0 || n > 1200) { fail(env, "prompt_token_limit"); return nullptr; }
    std::vector<llama_token> tokens(static_cast<size_t>(n));
    n = llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()), tokens.data(), n, true, true);
    if (n <= 0) { fail(env, "tokenization_failed"); return nullptr; }
    for (int pos = 0; pos < n; pos += 256) {
        int batch = std::min(256, n - pos);
        if (llama_decode(ctx.get(), llama_batch_get_one(tokens.data() + pos, batch)) != 0) {
            fail(env, cancelled ? "cancelled" : "prompt_decode_failed"); return nullptr;
        }
    }
    auto sampler_params = llama_sampler_chain_default_params();
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sampler_params), llama_sampler_free);
    if (!sampler) { fail(env, "sampler_failed"); return nullptr; }
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 128, 1.12f, 0.0f, 0.0f));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_k(20));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_p(0.8f, 1));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    std::string output;
    for (int i = 0; i < 180 && !cancelled; ++i) {
        llama_token token = llama_sampler_sample(sampler.get(), ctx.get(), -1);
        // llama_sampler_sample already accepts the token into the sampler chain.
        if (llama_vocab_is_eog(vocab, token)) break;
        char small[256];
        int piece = llama_token_to_piece(vocab, token, small, sizeof(small), 0, false);
        if (piece < 0) {
            std::vector<char> big(static_cast<size_t>(-piece));
            piece = llama_token_to_piece(vocab, token, big.data(), static_cast<int>(big.size()), 0, false);
            if (piece > 0) output.append(big.data(), static_cast<size_t>(piece));
        } else if (piece > 0) output.append(small, static_cast<size_t>(piece));
        if (llama_decode(ctx.get(), llama_batch_get_one(&token, 1)) != 0) {
            fail(env, cancelled ? "cancelled" : "generation_failed"); return nullptr;
        }
    }
    if (cancelled) { fail(env, "cancelled"); return nullptr; }
    trim_incomplete_utf8_suffix(output);
    if (output.empty()) { fail(env, "empty_response"); return nullptr; }
    jbyteArray result = env->NewByteArray(static_cast<jsize>(output.size()));
    if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(output.size()), reinterpret_cast<const jbyte *>(output.data()));
    return result;
}
