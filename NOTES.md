Copyright (c) 2026 David Ashe. See LICENSE.

## Status

**v0.1.0 engineering alpha** — in-repo foundation complete. External ops (R2, Play products, staging relay, real DSN, upload keystore) remain outside this repository.

# Engineering Log – Hydra.AI

## Decisions

- Offline chat with a downloaded model is **never** gated by subscription (`EntitlementPolicy`).
- Share keys live only in the URL fragment (`#k=...`); the relay is zero-knowledge.
- Local database uses SQLCipher with a passphrase wrapped by an Android Keystore AES-GCM key.
- Manual composition root in `HydraApp` (Hilt deferred to a later phase).
- Model catalogue ships in the app binary for offline first-run; can later be refreshed from the web API.
- Billing defaults to `MockBillingGateway` while `BuildConfig.USE_MOCK_BILLING` is true so Settings can observe a live entitlement flow without Play Console products.
- Release signing is optional and driven by a local `keystore.properties` file that is never committed.

## Phase progress

### Phase 1 (done)
- LICENSE (BSL 1.1), rewritten README, SECURITY.md, CONTRIBUTING.md, ARCHITECTURE.md
- GitHub Actions CI (unit tests + web typecheck)
- Repository description + topics

### Phase 2 (done for in-repo scope)
- `HydraApp.billing` + Settings observes live entitlement / share capacity
- Additional unit tests and instrumented smoke scaffold
- Remaining: real Play Activity provider, Compose journeys, server catalogue

### Phase 3 (done for in-repo scope)
- Expanded ARCHITECTURE.md, CHANGELOG.md, RELEASE.md, keystore template, alpha version, GitHub Release
- External remaining: R2, Play Console, staging deploy, real upload keystore

### Phase 4 (advanced – in-repo foundation done)
- **Done:** `AppContainer` interface; `HydraApp` implements it (path toward Hilt)
- **Done:** Nearby NoOp + Play skeleton + unit test
- **Done:** Consent-gated crash reporter in composition root
- **Done:** `ModelCatalogSource` abstraction
- **Done:** Detekt config + CI job (`ignoreFailures=true` for alpha; tighten later with a baseline)
- **Done:** Compose UI tests for offline banner (`AppRouterComposeTest`)
- **Still open:** full Play Nearby ConnectionsClient, Sentry/Crashlytics DSN, full Hilt factory migration

## Known limitations / stubs

Nothing below is fully configured for a production release. Each item must be completed before a public release build works end-to-end.

### Play Billing and Play Console
- Play service account credentials (`GOOGLE_PLAY_SERVICE_ACCOUNT_*`) are not set (see `web/.env.example`).
- Package name and subscription product IDs are not created in Play Console.
- `core:billing` uses a mock gateway in dev builds (`USE_MOCK_BILLING=true`).
- Server-side purchase verification lives under `web /api/v1/billing`.
- When flipping `USE_MOCK_BILLING` to false, supply a real `PlayBillingGateway` with an Activity provider for the purchase sheet.

### R2 / object storage
- `R2_PUBLIC_BASE_URL` is not set. `core:download` cannot fetch production models until it is configured and checksums are filled in.

### Relay
- Online share relay (`web/src/app/api/v1/shares`) is not deployed.
- `NEXT_PUBLIC_SITE_URL` and the app's `RELAY_BASE_URL` are empty (offline-only builds).
- Nearby: `NoOpNearbyShareTransport` is default; `PlayNearbyShareTransport` is a fail-closed skeleton until on-device verification.
- Settings share capacity currently reports `0 of N` live shares until the relay can list them.

### Email / auth
- Account email verification is not wired. No mail provider is configured.
- `AUTH_SECRET` is required by the web auth layer.

### RTDN
- Real-time developer notifications route needs `PLAY_RTDN_SECRET` (or preferably Pub/Sub OIDC verification).

### Crash reporting
- `core:monitoring` has no backend DSN. Opt-in reports currently go nowhere.

### Models and prompt formatting
- The catalogue holds nine models: three tiers, three specialties each. Sizes and SHA-256 values are
  taken from Hugging Face LFS metadata for the exact Q4_K_M file and verified by the downloader.
- Each family renders its own chat template (`ChatTemplates`), reproduced from the
  `tokenizer.chat_template` stored in that GGUF. `llama_chat_apply_template` is explicitly *not* a
  Jinja parser, so it cannot be relied on for the Qwen3.5 / SmolLM3 / LFM2 templates.
- Thinking is disabled for Qwen3.5 and SmolLM3 by pre-filling an empty think block, which is how
  their own templates express "off". Reasoning on a phone costs seconds before any answer appears.
- Stop strings are per family and matched on the stream. Phi-3.5 ends a turn with `<|end|>`, which
  is not its EOS token, so relying on end-of-generation alone let it run into an invented next turn.
- Context is capped at 4096 tokens for every model regardless of what the weights support; the limit
  is KV-cache memory on a phone.
- llama.cpp stays pinned at b10232, which already knows `qwen35`, `qwen2`, `lfm2`, `smollm3`, `phi3`.
- LFM2.5 is under LFM Open License v1.0, whose section 5 limits commercial use to entities below
  US$10M annual revenue. See LICENSING.md; the picker shows the condition before download.

### Feature modules and app wiring
- Feature screens exist and unit-test their pure logic; the UI itself has not been fully verified on a physical device.
- Full `assembleDebug` requires `bash scripts/vendor-llama.sh` first (native sources are not committed).
- The native engine is always built `RelWithDebInfo`, never `Debug`: AGP would otherwise hand CMake
  `CMAKE_BUILD_TYPE=Debug` for debuggable builds and compile llama.cpp/ggml at `-O0`, which is tens of
  times slower and presents as a reply that never arrives. `CMakeLists.txt` forces the build type.
- Token pieces cross JNI as raw bytes and are decoded incrementally (`Utf8StreamDecoder`), because a
  multi-byte character can be split across two llama.cpp tokens.
- Downloads ask which connection they may use (Wi-Fi only / mobile data only / either). Each maps to a
  WorkManager constraint: `UNMETERED`, `METERED`, `CONNECTED`. A job whose network is not present stays
  queued and says so on screen; `ExistingWorkPolicy.REPLACE` lets a changed choice take effect.

### Downloads
- `core:download` has a real OkHttp resumable fetcher, SHA-256 verification, and a WorkManager worker.
  The worker writes the model record (`DOWNLOADING` / `VERIFYING` / `INSTALLED` / `PAUSED` / `FAILED`)
  through `DownloadBus.recordStore`, installed by `HydraApp`, so progress survives navigation, a screen
  that opens late, and an app restart — and so chat can resolve the file path.
  It still needs a production base URL and real checksums before models can be downloaded end-to-end against R2.

### Signing
- Release signing activates only when `keystore.properties` exists locally. See `keystore.properties.example` and `RELEASE.md`.

## Technical debt

- Model catalogue still points at Hugging Face URLs for development
- Full Compose UI journeys beyond offline-banner tests
- RTDN still uses a shared-secret query parameter (TODO for OIDC)
- ViewModel factories still manual (AppContainer ready for Hilt)
- `USE_MOCK_BILLING=false` path still falls back to mock until Activity provider is wired

## Future work

- Optional full Hilt migration of ViewModel factories
- Complete Play Nearby on-device implementation
- Production crash backend (Sentry or Crashlytics) behind existing consent + Scrubber
- External ops: R2, Play Console, staging/production web deploy
