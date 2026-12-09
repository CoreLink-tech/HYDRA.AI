# Hydra Desktop

Hydra Desktop is a Windows and macOS client for private, local-first AI chat. It opens a GGUF model from the user's computer, runs the bundled `llama-server` on `127.0.0.1`, and stores conversation history encrypted with a key held in the operating system's secure credential store. The desktop client does not send prompts to a remote service.

## First run

1. Install Hydra Desktop for the CPU architecture that matches the computer.
2. Obtain a compatible GGUF model and select **Choose local model** in Hydra. Models are not bundled in the application installer because they are large and have separate distribution and licensing terms.
3. Wait for the local runtime to become ready, then chat. The selected model file stays where the user saved it.

The first desktop milestone supports one local conversation history, encrypted at rest. It does not yet include the Android app's Play Billing, Nearby sharing, or cloud-relay features.

## Downloads and architecture labels

Desktop release tags use `desktop-v*`. Each GitHub Release uses distinct OS/CPU names so users can identify the correct package:

- `Hydra-Desktop-Windows-x86.msi` and `Hydra-Desktop-Windows-x86-setup.exe` — 32-bit Intel/AMD Windows.
- `Hydra-Desktop-Windows-x64.msi` and `Hydra-Desktop-Windows-x64-setup.exe` — 64-bit Intel/AMD Windows.
- `Hydra-Desktop-Windows-ARM64.msi` and `Hydra-Desktop-Windows-ARM64-setup.exe` — ARM64 Windows devices.
- `Hydra-Desktop-macOS-Intel.dmg` — Intel Mac.
- `Hydra-Desktop-macOS-Apple-Silicon.dmg` — Apple Silicon Mac (M-series).

The release notes also map each asset to its intended processor. Windows x86 builds run on compatible 32-bit Windows installations; users on modern Windows PCs should normally choose x64, while Windows-on-ARM users should choose ARM64.

## Build locally

Prerequisites: Node.js 22 or later, Rust stable, CMake, and the native build prerequisites listed in the [Tauri setup guide](https://v2.tauri.app/start/prerequisites/).

```bash
cd desktop
npm ci
npm run build
npm run tauri dev
```

The packaged application expects a target-specific `llama-server` sidecar at `src-tauri/binaries/llama-server-<Rust-target>` (append `.exe` on Windows). The release workflow checks out the pinned llama.cpp revision, builds that sidecar for each matrix target, and only then packages the desktop client.

## Build and release through GitHub

The repository workflow `.github/workflows/release-desktop.yml` builds five CPU-specific packages on Windows and macOS runners. Pull requests run the platform build matrix for validation. Pushing a `desktop-v*` tag builds the same assets and publishes a clearly labeled GitHub prerelease.

These are preview installers. Windows packages are not code-signed and may show a SmartScreen warning. macOS bundles use ad-hoc signing, not an Apple Developer ID, and are not notarized; macOS can still require users to approve the app in Privacy & Security. Public distribution without those warnings requires Apple signing and notarization credentials.
