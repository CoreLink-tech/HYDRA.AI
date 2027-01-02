#include "engine.h"

#include <android/log.h>

#include <algorithm>
#include <chrono>
#include <cstring>
#include <functional>

#define LOG_TAG "HydraLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace hydra {
namespace {

using Clock = std::chrono::steady_clock;

int64_t ElapsedMs(const Clock::time_point& since) {
    return std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now() - since).count();
}

}  // namespace

Engine::~Engine() { release(); }

void Engine::release() {
    if (ctx_) {
        llama_free(ctx_);
        ctx_ = nullptr;
    }
    if (model_) {
        llama_model_free(model_);
        model_ = nullptr;
    }
}

std::string Engine::load(const std::string& path, const LoadOptions& opts) {
    release();
    cancelled_.store(false);

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;  // CPU only: GPU offload is not reliable across Android devices.
    const auto tModel = Clock::now();
    model_ = llama_model_load_from_file(path.c_str(), mparams);
    if (!model_) {
        LOGW("model load failed after %lld ms", static_cast<long long>(ElapsedMs(tModel)));
        return "could not open the model file";
    }
    LOGI("model loaded in %lld ms", static_cast<long long>(ElapsedMs(tModel)));

    const auto tCtx = Clock::now();
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(opts.contextTokens);
    cparams.n_batch = static_cast<uint32_t>(opts.batchTokens);
    cparams.n_threads = opts.threads;
    cparams.n_threads_batch = opts.threads;
    ctx_ = llama_init_from_model(model_, cparams);
    if (!ctx_) {
        release();
        return "not enough memory to create the context";
    }
    LOGI("context ready n_ctx=%u n_batch=%u threads=%d in %lld ms", cparams.n_ctx, cparams.n_batch,
         opts.threads, static_cast<long long>(ElapsedMs(tCtx)));
    contextTokens_ = opts.contextTokens;
    return "";
}

namespace {

std::vector<llama_token> tokenize(const llama_vocab* vocab, const std::string& text, bool addSpecial) {
    int32_t needed = -llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                                     nullptr, 0, addSpecial, true);
    std::vector<llama_token> out(static_cast<size_t>(needed));
    int32_t n = llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                               out.data(), needed, addSpecial, true);
    out.resize(static_cast<size_t>(std::max(n, 0)));
    return out;
}

std::string pieceOf(const llama_vocab* vocab, llama_token token) {
    char buf[256];
    int32_t n = llama_token_to_piece(vocab, token, buf, sizeof(buf), 0, true);
    if (n < 0) return std::string();
    return std::string(buf, static_cast<size_t>(n));
}

}  // namespace

std::string Engine::generate(const std::string& prompt, const SampleOptions& opts,
                             const std::function<bool(const char*, size_t)>& onPiece) {
    if (!ctx_ || !model_) return "model not loaded";
    cancelled_.store(false);
    const llama_vocab* vocab = llama_model_get_vocab(model_);

    const auto tStart = Clock::now();
    std::vector<llama_token> tokens = tokenize(vocab, prompt, true);
    if (tokens.empty()) return "empty prompt";
    if (static_cast<int32_t>(tokens.size()) >= contextTokens_) return "prompt is longer than the context window";

    llama_memory_clear(llama_get_memory(ctx_), true);

    // Prefill the whole prompt in batch-sized chunks. Timed: this is the first thing a user waits
    // on, and an unoptimised (-O0) build shows up here as dozens of seconds of empty spinner.
    const int32_t batchMax = static_cast<int32_t>(llama_n_batch(ctx_));
    const auto tPrefill = Clock::now();
    for (size_t i = 0; i < tokens.size(); i += static_cast<size_t>(batchMax)) {
        int32_t n = static_cast<int32_t>(std::min<size_t>(batchMax, tokens.size() - i));
        llama_batch batch = llama_batch_get_one(tokens.data() + i, n);
        if (llama_decode(ctx_, batch) != 0) {
            LOGW("prefill decode failed at offset %zu of %zu (batch %d)", i, tokens.size(), batchMax);
            return "decode failed while reading the prompt";
        }
        if (cancelled_.load()) return "cancelled";
    }
    const int64_t prefillMs = ElapsedMs(tPrefill);
    LOGI("prefill tokens=%d batch=%d ms=%lld", static_cast<int>(tokens.size()), batchMax,
         static_cast<long long>(prefillMs));

    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    llama_sampler* chain = llama_sampler_chain_init(sparams);
    // Penalties first, matching llama.cpp's own ordering: they reshape logits before sampling.
    if (opts.repetitionPenalty > 1.0f && opts.repetitionWindow != 0) {
        llama_sampler_chain_add(chain, llama_sampler_init_penalties(
                                           opts.repetitionWindow, opts.repetitionPenalty, 0.0f, 0.0f));
    }
    llama_sampler_chain_add(chain, llama_sampler_init_top_k(opts.topK));
    llama_sampler_chain_add(chain, llama_sampler_init_top_p(opts.topP, 1));
    llama_sampler_chain_add(chain, llama_sampler_init_temp(opts.temperature));
    llama_sampler_chain_add(chain, llama_sampler_init_dist(opts.seed));

    std::string stop = "stopped";
    int32_t produced = 0;
    int64_t firstTokenMs = -1;
    const auto tLoop = Clock::now();
    while (produced < opts.maxNewTokens) {
        if (cancelled_.load()) {
            stop = "cancelled";
            break;
        }
        llama_token id = llama_sampler_sample(chain, ctx_, -1);
        if (llama_vocab_is_eog(vocab, id)) {
            stop = "end";
            break;
        }
        std::string piece = pieceOf(vocab, id);
        if (!piece.empty()) {
            if (firstTokenMs < 0) {
                firstTokenMs = ElapsedMs(tLoop);
                LOGI("first token ms=%lld (prefill %lld ms)", static_cast<long long>(firstTokenMs),
                     static_cast<long long>(prefillMs));
            }
            if (!onPiece(piece.data(), piece.size())) {
                stop = "cancelled";
                break;
            }
        }
        llama_batch next = llama_batch_get_one(&id, 1);
        if (llama_decode(ctx_, next) != 0) {
            LOGW("decode failed after %d tokens", produced);
            stop = "decode failed";
            break;
        }
        produced++;
    }
    if (produced >= opts.maxNewTokens && stop == "stopped") stop = "length";

    llama_sampler_free(chain);
    const int64_t totalMs = ElapsedMs(tStart);
    LOGI("generate done stop=%s tokens=%d total_ms=%lld decode_ms=%lld", stop.c_str(), produced,
         static_cast<long long>(totalMs), static_cast<long long>(ElapsedMs(tLoop)));
    return stop;
}

}  // namespace hydra
