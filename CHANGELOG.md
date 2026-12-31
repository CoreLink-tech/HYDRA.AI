# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project aims to follow [Semantic Versioning](https://semver.org/).

## [0.5.0] – 2027-01-01

Nine models: three tiers, three specialties each, with per-model prompt formatting.

### Added
- Catalogue grows from three models to nine — Fast / Balanced / Advanced, each with a chat, a coding
  and a research specialty. Every URL, byte size and SHA-256 was read from Hugging Face LFS metadata
  for the exact Q4_K_M file, not estimated.
- Per-specialty system prompts and temperatures: coding 0.2, long documents 0.3, research 0.4,
  chat 0.7. Every prompt states that the model runs offline, cannot browse, and should say when it
  is unsure. Today's date is injected.
- Mild repetition penalty (1.1 over the last 64 tokens) via `llama_sampler_init_penalties`.
- Model picker grouped by tier, showing each specialty, the licence, and any licence condition.
  Recommendation and the download button are gated per model on RAM, not per tier: the 7B coder
  needs 11.5 GB while its Advanced siblings need 7.5 GB.
- `minRamMb` set to 2560 / 5632 / 7680 / 11776 for the 2.5 / 5.5 / 7.5 / 11.5 GB classes.

### Fixed
- **One ChatML template was used for every model.** Phi-3.5 does not use ChatML at all. Each family
  now renders its own stored template: Qwen3.5, Qwen2.5, LFM2, SmolLM3 and Phi-3.5, reproduced from
  the `tokenizer.chat_template` read out of each GGUF. Thinking is disabled for Qwen3.5 and SmolLM3
  by pre-filling an empty think block, exactly as their templates do.
- **Stop tokens were implicit.** Phi-3.5 ends a turn with `<|end|>`, which is not its EOS token, so
  generation ran on into an invented next turn. Added per-family stop strings and a streaming
  matcher that catches a stop split across chunks without leaking any of it to the UI.
- Failed and blank replies are no longer written to chat history, and are excluded from the prompt
  context, so a failure is not fed back to the model as if it were an answer.

### Compatibility
- Phi-3.5 keeps its id, URL, size and hash, so an existing download stays valid.
- The two Qwen2.5 **Instruct** entries were replaced by **Coder** files: different bytes and hashes,
  so they are deliberately not remapped. Their ids are recorded as retired and their file names
  exposed for cleanup rather than silently reusing a different model.
- llama.cpp stays pinned at b10232: it already knows `qwen35`, `qwen2`, `lfm2`, `smollm3` and `phi3`.

### Licensing
- All nine models are free for now; Pro gating is unchanged and unused.
- LFM2.5 carries LFM Open License v1.0, whose section 5 limits commercial use to entities under
  US$10M annual revenue. The condition is shown in the picker and documented in LICENSING.md.

## [0.4.0] – 2027-01-01

Chat history is reachable, and the first reply stops paying for model load.

### Fixed
- **Saved chats were unreachable.** Every message was written to the database, but the chat screen
  always opened with `initialChatId = null`, so the app started blank and nothing listed the stored
  conversations — history looked unsaved. The screen now reopens the conversation you were last in,
  and the drawer lists recent chats (title + message count) to jump back into.
- **Switching models kept answering from the old one.** `LlamaEngine.isLoaded` did not record *which*
  model was resident, so picking a different model still generated from the previous one. The engine
  now tracks `loadedModelPath` and reloads when it differs.

### Added
- **Model preload and warm-up.** Opening the chat screen loads the model in the background and runs a
  four-token throwaway generation, so the first real message does not pay for reading a ~500 MB file
  off flash and spinning up the thread pool. Preload is quiet: a fresh install with no model does not
  open on a "pick a model" banner.
- **Prompt history budget** (`ChatPromptBudget`): the newest turns are kept and older ones dropped, so
  prefill — and therefore time-to-first-token — stays flat instead of growing with chat length. The
  newest message is never dropped.
- `Settings.lastChatId`, persisted so the right conversation comes back after a restart.
- `ChatPromptBudgetTest` (oldest-first dropping, oversized newest message, chronological order).

### Notes
- The model stays resident for the life of the app process, so the second and later chats in a session
  are already warm.

## [0.3.0] – 2027-01-01

Generation was effectively unusable on device: replies never appeared. Two independent causes, plus
in-app updates.

### Fixed
- **Inference compiled without optimisation.** AGP passes `CMAKE_BUILD_TYPE=Debug` for debuggable
  builds, so llama.cpp and ggml were built `-O0` — tens of times slower, which looked exactly like a
  spinner that never produced a token. `core/llama/build.gradle.kts` now requests
  `RelWithDebInfo`, and `CMakeLists.txt` forces it so a stray build-type flag cannot undo it.
- **Emoji and split characters could be mangled.** `hydra_llama_jni.cpp` passed each token piece to
  `NewStringUTF`, but a multi-byte character routinely straddles two tokens, and modified-UTF-8
  conversion of a half-written sequence corrupts it. Native now delivers raw bytes;
  `Utf8StreamDecoder` reassembles them and emits only complete characters, flushing at the end.
  A failing token sink is now caught at the JNI boundary instead of unwinding through native frames.

### Added
- **Timing logs in logcat** under `HydraLlama`: model load, context setup, prefill duration,
  time-to-first-token, and total tokens — so a slow device is distinguishable from a hang.
- **In-app updates for debug builds.** Settings gains a debug-only "Check for update" that lists this
  repository's GitHub Releases (pre-releases included), downloads the newest APK, verifies its
  published `sha256`, and opens Android's installer. `REQUEST_INSTALL_PACKAGES` and the `FileProvider`
  live in `app/src/debug/AndroidManifest.xml`, so release builds contain neither.
- **A committed test-only debug keystore** (`app/debug/debug.keystore`, alias `androiddebugkey`) used
  by the debug signingConfig only, so CI builds share one signer and updates install over the old app
  instead of demanding an uninstall. Release signing still uses gitignored `keystore.properties`.
  Documented and risk-assessed in SECURITY.md.
- `versionCode = 100 + GITHUB_RUN_NUMBER` on CI, and release assets are named
  `hydra-<tag>-vc<code>-debug.apk` so the updater can compare builds.
- Tests: `Utf8StreamDecoderTest` (characters split across tokens, byte-at-a-time streams, invalid
  bytes, buffers smaller than the input), `LlamaEngineStreamTest`, `UpdateInfoTest`.

### Notes
- Builds published before the committed debug key cannot be updated in place: uninstall once first.

## [0.2.0] – 2026-12-31

Model downloads no longer sit silently at 0%, and the user is asked which network to spend.

### Fixed
- **Stuck at 0% (Wi-Fi-only):** `wifiOnlyDownloads` defaulted to `true`, so a download started on
  mobile data was enqueued with an `UNMETERED` WorkManager constraint it could never satisfy. The job
  sat blocked, emitted no progress, and both the onboarding and Models screens showed a bare 0%.
- **Stuck at 0% (stale constraint):** `ExistingWorkPolicy.KEEP` meant the *first* queued request won
  forever. Re-tapping Download after changing the setting reused the old `UNMETERED` job, so the
  download could not recover even on Wi-Fi. Now `REPLACE` re-applies the chosen mode; the partial
  file on disk is kept and resumed via the existing `Range` path.
- **Progress was invisible:** nothing ever wrote the model record (`ModelRepository.save` had no
  caller), so a completed download still showed "Not downloaded", `ChatViewModel.ensureModelLoaded`
  could never find `localPath`, and any screen opened after the download started saw 0%. Progress,
  `VERIFYING`, `INSTALLED`, `PAUSED` and `FAILED` are now persisted from the worker.
- **Progress was lost on navigation:** `DownloadBus.events` is a replay-less hot stream, so leaving
  the Models screen discarded all live progress. Added `DownloadBus.snapshots`, a retained
  per-model state map that late collectors read.

### Added
- **Network choice before every download.** Tapping Download now asks first: *Wi-Fi only*,
  *Mobile data only*, or *Wi-Fi or mobile data*, with the file size and a metered-data warning.
  Applies to both the Models screen and onboarding. The choice is remembered as the next preselection
  but the question is never skipped.
- `DownloadNetworkMode` (with migration from the legacy `wifi_only_downloads` flag) and
  `NetworkPolicy.decide(mode, onWifi, onCellular)`, which is now actually used instead of being
  dead code behind a boolean.
- `DownloadBus` retained snapshots + `DownloadRecordStore` hook, so the download layer stays free of
  a `:core:database` dependency while the app wires persistence in.
- A queued job whose network is unavailable reports "Waiting for Wi-Fi / mobile data" on screen
  instead of showing a stalled progress bar.
- `HydraChoiceDialog` in the design system.
- Unit tests: `NetworkPolicyTest`, `DownloadBusTest`, `DownloadNetworkModesTest`, plus expanded
  Models/onboarding/fetcher coverage (verified progress, verifying callback, cancel keeps partial).

### Changed
- `Settings` → the Wi-Fi-only switch became a three-way connection preference.
- `HttpModelFetcher.fetch` is now `suspend` so progress writes are ordered before the terminal result,
  and reports the checksum phase through `onVerifying`.
- Version code 1 → 2, version name 0.1.0 → 0.2.0.

## [0.1.0] – 2026-11-05

### Build artifacts

Debug APK tags `debug-build-1` … `debug-build-10` publish `hydra-debug.apk` via the Build debug APK workflow (see `.github/workflows/build-apk.yml`). Those tags are CI binary snapshots, not product version bumps.


Engineering alpha suitable for technical review and licensing discussion. Not a production Play Store release.

### Added
- On-device LLM chat architecture (Kotlin, Jetpack Compose, llama.cpp JNI)
- Modular Gradle project: `app`, `core/*`, `feature/*`, `web/`
- SQLCipher-encrypted local database with Android Keystore-wrapped passphrase
- Resumable model downloads with SHA-256 integrity checks (WorkManager)
- End-to-end encrypted share design (AES-256-GCM; key in URL fragment only)
- Free vs Pro entitlement policy (offline chat never gated)
- Mock billing gateway for development; Play Billing client scaffold
- `AppContainer` composition-root interface; Nearby NoOp + Play skeleton
- Consent-gated crash reporter (noop backend until DSN configured)
- `ModelCatalogSource` abstraction for future network catalogue refresh
- Unit tests for routing, crypto, integrity, entitlement, planners, catalogue
- Instrumented smoke test + Compose UI tests for offline banner copy
- Next.js relay / auth / billing verification / admin scaffold under `web/`
- Business Source License 1.1 + LICENSING.md
- SECURITY.md, CONTRIBUTING.md, ARCHITECTURE.md, RELEASE.md, CI workflow
- Optional release signing via `keystore.properties` (never committed)
- Detekt static analysis (alpha: `ignoreFailures=true` + baseline path)

### Known limitations
- `USE_MOCK_BILLING=true` by default; Play products not configured
- Model catalogue still points at public Hugging Face URLs for development
- Share relay and R2 model hosting not deployed
- Full UI not verified on physical devices in CI
- Native llama.cpp sources must be vendored: `bash scripts/vendor-llama.sh`
- Nearby Share and production crash reporting are scaffolds, not production backends

## [0.1.0-alpha] – 2026-11-05

Pre-tag engineering snapshot (superseded by 0.1.0 documentation polish).

## [Unreleased]

### Fixed
- Load SQLCipher's native libraries before Room opens the encrypted database, preventing startup crashes with `UnsatisfiedLinkError`.

### Changed
- Refreshed the Android chat screen with an OLED-black, minimal layout, a navigation drawer, and a compact local-first composer.
- Updated the shared Android palette and system bars to grayscale black while leaving the existing app logo untouched.

### Planned
- Production R2 model hosting and catalogue API
- Play Console products and server-side verification
- Deployed share relay
- Full Play Nearby ConnectionsClient on device
- Production crash backend (Sentry or Crashlytics)
- Detekt baseline enforcement (`ignoreFailures=false`)

[0.1.0]: https://github.com/CoreLink-tech/HYDRA.AI/releases/tag/v0.1.0
[0.1.0-alpha]: https://github.com/CoreLink-tech/HYDRA.AI/releases/tag/v0.1.0-alpha
