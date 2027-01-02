#pragma once

#include <atomic>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

#include "llama.h"

namespace hydra {

/** Owns one loaded GGUF model and one decoding context. Not thread-safe: one caller at a time. */
class Engine {
public:
    struct LoadOptions {
        int32_t contextTokens = 4096;
        int32_t threads = 4;
        int32_t batchTokens = 512;
    };

    struct SampleOptions {
        float temperature = 0.7f;
        float topP = 0.9f;
        int32_t topK = 40;
        int32_t maxNewTokens = 768;
        uint32_t seed = 0;
        // Mild repeat penalty; small models otherwise fall into loops. 1.0 disables it.
        float repetitionPenalty = 1.1f;
        int32_t repetitionWindow = 64;
    };

    Engine() = default;
    ~Engine();

    Engine(const Engine&) = delete;
    Engine& operator=(const Engine&) = delete;

    /** Returns empty string on success, otherwise a human-readable reason. */
    std::string load(const std::string& path, const LoadOptions& opts);

    /**
     * Feeds a chat-formatted prompt and streams raw UTF-8 pieces through [onPiece] as
     * (data, length). Bytes rather than strings: a code point can be split across two tokens,
     * and NewStringUTF would mangle or reject a partial sequence. The caller reassembles them.
     * Returning false cancels generation. Returns the reason it stopped.
     */
    std::string generate(const std::string& prompt, const SampleOptions& opts,
                         const std::function<bool(const char*, size_t)>& onPiece);

    void cancel() { cancelled_.store(true); }
    void release();
    bool isLoaded() const { return model_ != nullptr; }

private:
    llama_model* model_ = nullptr;
    llama_context* ctx_ = nullptr;
    std::atomic<bool> cancelled_{false};
    int32_t contextTokens_ = 0;
};

}  // namespace hydra
