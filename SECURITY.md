# Security Policy

## Supported Versions

| Version | Supported          |
|---------|--------------------|
| main    | :white_check_mark: |
| < 0.1   | :x:                |

This project is pre-release. Security fixes are applied on the `main` branch.

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for security vulnerabilities.

1. Email the repository owner (see the GitHub profile or commit author email) with a clear description.
2. Include steps to reproduce, affected components, and (if possible) a suggested fix.
3. Allow reasonable time for a response before any public disclosure.

We will acknowledge receipt and work with you on a coordinated disclosure timeline.

## Security Design Highlights

- Local database uses SQLCipher with a passphrase wrapped by an Android Keystore AES-GCM key.
- Conversation sharing uses AES-256-GCM; the key never leaves the device except inside the URL fragment.
- Cleartext HTTP traffic is disabled (`network_security_config.xml`).
- `android:allowBackup="false"`.
- Crash / monitoring path is designed never to transmit user prompts or message content.
- No production secrets, API keys, or private keys are committed to this repository.

## License and disclosure

This project is licensed under Business Source License 1.1 (see LICENSE). Security reports are welcome regardless of license questions.

## Scope

In-scope: Android app modules, native llama.cpp integration, `web/` API and share relay.

Out-of-scope (for now): third-party model weights hosted on Hugging Face, Play Console configuration, production deployment infrastructure that is not present in this repository.


## Dependency and security-update policy

- Android dependencies are centralized in `gradle/libs.versions.toml`.
- Prefer official AndroidX, Google Play, and well-known libraries (OkHttp, SQLCipher).
- Review dependency upgrades in pull requests; run `./gradlew testDebugUnitTest` after bumps.
- Do not commit API keys, real keystores, or `.env` files. Use GitHub Secrets for CI credentials.
  The single committed exception is documented below: `app/debug/debug.keystore` is a test-only key.
- Report vulnerable dependencies the same way as other security issues (private report to the repository owner).

## Test-only debug keystore and in-app updates

`app/debug/debug.keystore` **is committed on purpose**. It is not a secret and must never be used
for anything but the debug build type.

**Why it exists.** Android refuses to install an APK over an existing one unless both are signed by
the same key. CI runners generate a fresh `~/.android/debug.keystore` on every run, so each published
debug APK had a different signer and could only be installed after uninstalling — which also deleted
the encrypted chat database and the downloaded model. One committed key makes updates install in
place and keep app data.

**Scope, enforced in code rather than by convention.**

- `app/build.gradle.kts` reads it only inside `signingConfigs { create("hydraDebug") … }`, which is
  attached to `buildTypes.debug`. The `release` build type is wired exclusively to
  `keystore.properties`, which stays gitignored.
- Debug builds use `applicationIdSuffix = ".debug"`, so the test app is a different package from any
  release build and cannot overwrite one.
- `build-apk.yml` fails the build if the APK's certificate does not match this keystore, so a build
  that silently fell back to a runner-generated key cannot be published.
- `.gitignore` keeps `*.jks`, `*.keystore`, `*.p12` and `*.pem` ignored, with a single negation for
  this exact path. No other keystore may ever be committed.

**What this key does not grant.** It cannot sign a release build, cannot publish to Play, and cannot
update a release-signed install of Hydra.

**Accepted risk, stated plainly.** Anyone with the repository can build an APK signed with this key
that installs over someone's **debug** build (`com.zenlink.hydra.debug`) and read that install's chats
and model files. That is inherent to shipping a shared debug key and is accepted for test builds only.
Mitigations: debug builds are labelled `-debug`, carry a distinct applicationId, are never linked from
the website as the normal download, and release signing never uses this key. If a debug install ever
holds data worth protecting, do not ship a shared debug key — move it to a CI secret instead.

**In-app updates are debug-only.** `REQUEST_INSTALL_PACKAGES` and the `FileProvider` are declared in
`app/src/debug/AndroidManifest.xml`, so they are merged into debug builds only; the release APK
contains neither the permission nor the provider, and the "Check for update" section is not rendered
(`BuildConfig.DEBUG` gates it, and release builds pass a null update service). The updater fetches
`https://api.github.com/repos/CoreLink-tech/HYDRA.AI/releases` over HTTPS, verifies the asset's
published `sha256` digest before offering the file to the installer, and hands off to Android's own
installer — the app never installs anything itself.
