# Hydra.AI

[![CI](https://github.com/CoreLink-tech/HYDRA.AI/actions/workflows/ci.yml/badge.svg)](https://github.com/CoreLink-tech/HYDRA.AI/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/CoreLink-tech/HYDRA.AI?include_prereleases)](https://github.com/CoreLink-tech/HYDRA.AI/releases)
[![License](https://img.shields.io/badge/license-BSL%201.1-blue.svg)](LICENSE)

**Private, on-device AI chat for Android, Windows, and macOS.**

Hydra.AI runs language models locally through llama.cpp. Android runs the model on your phone. Hydra Desktop runs it on Windows and macOS through a local llama.cpp runtime. Provide a compatible GGUF model; model files are not included in the app installers. Optional Android conversation sharing uses end-to-end encryption: the key is generated on-device and travels only in the link fragment, so the relay stores ciphertext it cannot read.

> **Status: engineering alpha and desktop preview.**
> The Android debug APK and five desktop architecture builds are available as GitHub prereleases.
> Production model hosting, Play Billing products, the share relay deployment, and full on-device UI verification are **not** complete. See [Known limitations](#known-limitations).

## Downloads

- [Android debug APK — Build 13](https://github.com/CoreLink-tech/HYDRA.AI/releases/download/debug-build-13/app-debug.apk) ([release notes](https://github.com/CoreLink-tech/HYDRA.AI/releases/tag/debug-build-13)). This debug prerelease includes the SQLCipher startup fix and is not a production-signed Play Store build.
- [Hydra Desktop for Windows and macOS](https://github.com/CoreLink-tech/HYDRA.AI/releases/tag/desktop-v0.1.0-preview.1). The release contains the installers listed below.

Choose the desktop download that matches your computer:

- **Windows x86:** 32-bit Intel/AMD Windows. Choose the `.msi` or `-setup.exe` installer.
- **Windows x64:** 64-bit Intel/AMD Windows; the usual choice for Intel/AMD Windows laptops. Choose the `.msi` or `-setup.exe` installer.
- **Windows ARM64:** ARM-based Windows laptops and devices. Choose the `.msi` or `-setup.exe` installer.
- **macOS Intel:** `Hydra-Desktop-macOS-Intel.dmg`.
- **macOS Apple Silicon:** `Hydra-Desktop-macOS-Apple-Silicon.dmg` for M-series Macs.

On Windows, open the matching installer and follow its prompts, then launch Hydra Desktop from the Start menu. On macOS, open the matching DMG, drag Hydra Desktop into Applications, and launch it from there. These are preview builds: Windows packages are unsigned, and macOS packages are not notarized. The operating system may show security warnings. Install only if you trust the source and accept these preview-build limitations.

Hydra Desktop does not include a model. Download a compatible GGUF model separately and select one that fits your device's memory and storage. The app installers were built successfully in GitHub Actions, but have not been tested on every laptop or hardware configuration.

## Quick verification (fresh clone)

```bash
git clone https://github.com/CoreLink-tech/HYDRA.AI.git
cd HYDRA.AI

# Android pure unit tests — no NDK, no device (CI runs the same task list)
./gradlew :core:model:testDebugUnitTest :core:billing:testDebugUnitTest \
  :core:sharing:testDebugUnitTest :core:download:testDebugUnitTest \
  :core:monitoring:testDebugUnitTest :feature:chat:testDebugUnitTest

# Optional coverage gate for core modules that have tests
./gradlew :core:model:koverVerify :core:billing:koverVerify :core:sharing:koverVerify

# Web (no Turso/Play cloud accounts required)
cd web
cp .env.example .env.local   # AUTH_SECRET + TURSO_DATABASE_URL=file:local.db + USE_MOCK_PLAY=true
npm ci
npm test
npm run typecheck
cd ..

# Optional full web stack in Docker
docker compose up -d
```

For a full Android debug APK (needs SDK/NDK): `bash scripts/vendor-llama.sh && ./gradlew assembleDebug`.

Hydra Desktop is developed separately under [`desktop/`](desktop/README.md). Its GitHub Actions release matrix targets Windows x86, x64, and ARM64, plus macOS Intel and Apple Silicon. Every release asset identifies its operating system and architecture.

## Key features

- Fully offline chat after one model download
- Curated quantized GGUF models (Fast / Balanced / Advanced)
- Device-aware model recommendation (RAM, storage, thermal, ABI)
- Resumable downloads with SHA-256 verification
- End-to-end encrypted conversation sharing (AES-256-GCM design)
- Free vs Pro entitlement policy (**offline chat is never gated**)
- Encrypted local database (SQLCipher + Android Keystore)

## Architecture overview

Modular Gradle project approximating Clean Architecture:

| Layer | Role |
|-------|------|
| `:app` | Composition root (`HydraApp` / `AppContainer`), navigation |
| `:core:model` | Pure domain types (no Android) |
| `:core:*` | Infrastructure (DB, llama, download, billing, sharing, …) |
| `:feature:*` | Compose screens + ViewModels |
| `web/` | Next.js relay, auth, billing verification, admin (separate Node app) |

See [ARCHITECTURE.md](ARCHITECTURE.md) for data flows and security boundaries.

## Module map

| Module | Purpose |
|--------|---------|
| `app` | Navigation, onboarding gate, `HydraApp` |
| `core/model` | Entitlement, ModelDescriptor, ModelCatalog, ModelCatalogSource |
| `core/database` | Room + SQLCipher + KeyProvider + repositories |
| `core/llama` | JNI + LlamaEngine (streaming generation) |
| `core/download` | OkHttp Range + WorkManager + Integrity |
| `core/billing` | BillingGateway, Mock, Play scaffold, EntitlementPolicy |
| `core/sharing` | ShareCrypto, ShareService, HttpShareRelay, Nearby transports |
| `core/device` | DeviceChecker + TierRecommender |
| `core/monitoring` | Consent-gated crash reporting (noop backend until DSN) |
| `core/designsystem` | Material 3 dark theme |
| `feature/*` | Onboarding, Chat, Models, Settings |
| `web` | Next.js 16 + Turso + Drizzle API |

## Technology stack

- Kotlin 2.0, AGP 8.7, Compose BOM 2024.12, Room 2.6, SQLCipher, OkHttp, WorkManager, Play Billing
- llama.cpp (vendored at tag b10232 via script; **not** committed)
- Next.js 16, React 19, Drizzle ORM, Turso/libsql
- Hydra Desktop: Tauri 2, React, Rust, and a per-platform llama.cpp local runtime

## Prerequisites

- JDK 17
- Android SDK platform 35
- NDK 27.0.12077973 (Side-by-side)
- CMake 3.22.1
- Node.js ≥ 20.9 (for `web/` only)

## Local development – Android

```bash
git clone https://github.com/CoreLink-tech/HYDRA.AI.git
cd HYDRA.AI

# Required once: fetch llama.cpp sources (not committed)
bash scripts/vendor-llama.sh

# Unit tests (no device or NDK required)
./gradlew testDebugUnitTest

# Optional debug APK (requires NDK + CMake after vendoring)
./gradlew assembleDebug
```

Open the project root in Android Studio and let Gradle sync.

## Local development – Web

```bash
cd web
cp .env.example .env.local   # fill required vars — never commit real values
npm install
npm run db:migrate
npm run dev
```

## Environment variables

See [`web/.env.example`](web/.env.example). Never commit `.env.local`, keystores, or service-account JSON.  
Signing template: [`keystore.properties.example`](keystore.properties.example).

## Dependency locks (Gradle)

Dependency locking is enabled. On a machine with the Android SDK:

```bash
./gradlew dependencies --write-locks
git add **/gradle.lockfile
```

## Test & quality commands

| Goal | Command |
|------|---------|
| Unit tests | `./gradlew testDebugUnitTest` |
| Debug APK | `./gradlew assembleDebug` |
| Release APK/AAB | `./gradlew assembleRelease` / `bundleRelease` (needs `keystore.properties`) |
| Detekt | `./gradlew detekt` |
| Web typecheck | `cd web && npm run typecheck` |
| Web build | `cd web && npm run build` |

Instrumented / Compose UI tests require a device or emulator:

```bash
./gradlew connectedDebugAndroidTest
```

## Security notes

- Database passphrase is random, Keystore-wrapped (AES-GCM), never leaves the device
- Share keys exist only in the URL fragment by design
- Cleartext HTTP disabled (`network_security_config.xml`)
- `allowBackup="false"`
- Monitoring deliberately strips prompt/response/title content
- Report vulnerabilities per [SECURITY.md](SECURITY.md)

## Known limitations (honest)

| Area | State |
|------|--------|
| Billing | **Mocked** (`USE_MOCK_BILLING=true`). Play products not configured |
| Crash reporting | **No-op** backend until a Sentry/Crashlytics DSN is configured |
| Nearby Share | **No-op** default; Play Services skeleton is fail-closed |
| Model downloads | Catalogue includes public Hugging Face URLs for development; production R2 not configured |
| Share relay | Web API exists in-repo; **not deployed** |
| Native inference | llama.cpp sources must be vendored manually; full device UI not verified in CI |
| Detekt | Runs in CI with `ignoreFailures=true` (alpha style debt deferred via baseline path) |

Details: [NOTES.md](NOTES.md).

## Release

See [RELEASE.md](RELEASE.md) and [CHANGELOG.md](CHANGELOG.md).  
Available builds: [Android debug build 13](https://github.com/CoreLink-tech/HYDRA.AI/releases/tag/debug-build-13) and [Hydra Desktop preview 0.1.0](https://github.com/CoreLink-tech/HYDRA.AI/releases/tag/desktop-v0.1.0-preview.1).

## Roadmap

- [x] Engineering alpha foundation (docs, CI, LICENSE, modular core)
- [ ] Production R2 model hosting + catalogue API
- [ ] Play Billing products + server verification
- [ ] Deployed share relay
- [ ] Full Play Nearby on device
- [ ] Production crash backend
- [ ] Closed testing on Play

## License

**Business Source License 1.1 (BSL-1.1)** — full text in [LICENSE](LICENSE), summary in [LICENSING.md](LICENSING.md).

- **Copyright (c) 2026 David Ashe.** Original code and documentation ownership is retained by the author.
- Repository is published under the GitHub account **CoreLink-tech**.
- BSL-1.1 allows non-production use as stated in the license; a competing commercial product substantially similar to Hydra.AI requires a separate commercial license.
- Four years after publication of a given version, that version becomes available under Apache License 2.0.
- Commercial and data-collaboration inquiries: contact the repository owner via GitHub.

GitHub may display the license as “Other” because BSL is not always auto-classified like MIT/Apache; the binding text remains `LICENSE`.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).
