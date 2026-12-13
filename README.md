# ConvoCraft

**ConvoCraft** is an Android AI conversation coach that helps you craft better real-life replies across four contexts:

- **Professional / Workplace**: colleagues, managers, clients, and HR
- **Business & Negotiations**: pricing, vendors, partnerships, and deals
- **Formal & Casual Emails**: structured, send-ready drafts
- **Flirtatious / Dating**: playful, respectful, consent-aware replies

ConvoCraft accepts **pasted/typed messages, chat screenshots, photos, PDFs, and long reports**. It analyzes the context and generates three ready-to-send reply options with tone labels, strategy notes, and risk flags.

Built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, and **NVIDIA NIM**.

- **Website**: [rauell1.github.io/convocraft](https://rauell1.github.io/convocraft/)
- **Latest Download (v1.1.0)**: [arm64-v8a APK](https://github.com/rauell1/convocraft/releases/download/v1.1.0/ConvoCraft-v1.1.0-arm64-v8a.apk) (most phones) | [Release notes and all files](https://github.com/rauell1/convocraft/releases/tag/v1.1.0) | [All releases](https://github.com/rauell1/convocraft/releases)

---

## Features

- **Personal coaching chat**: after the first read, ConvoCraft becomes a back-and-forth chat with your coach. Paste their next text, ask "what does this mean?", answer the coach's questions, or tap a suggested next move ("Make it funnier", "Suggest a date").
- **Vibe meter**: every turn shows a live read of the other person (for example "🙂 Warming up 52% ↓") with a trend arrow versus the previous turn.
- **Sounds like you**: an "About you" profile (name, how you text, things to avoid, real messages you have sent) shapes every draft. Replies you copy or 👍 teach the coach your voice; 👎 steers it away.
- **People with memory**: save who you are talking to. Each person gets their own persisted thread, and the coach automatically remembers new facts it learns about them.
- **Voice input**: dictate what is going on instead of typing.
- **4 conversation modes** with mode-specific coaching and tone presets.
- **Multimodal input**: paste text, attach screenshots/photos, or share PDFs/reports.
- **Smart model routing**:
  - Text-only drafts use a fast text model (configurable in Settings).
  - Screenshots, images, PDFs, and reports use a multimodal vision model (configurable in Settings).
- **3 reply variants per generation** (safer, balanced, and bolder angles) with:
  - one-tap copy and share actions
  - refine actions: *Shorter*, *Bolder*, *Softer*, and more
  - "Why this works" strategy note
  - risk and assumption flags
- **Tone controls**: preset selector plus warmth, directness, length, and playfulness sliders.
- **PDF + report support**:
  - on-device text extraction (PDFBox-Android)
  - native page rendering (Android `PdfRenderer`) for scanned or visual PDFs
  - hybrid text + vision analysis
- **Local history** (Room): saved sessions, favorites, search, and continue-thread.
- **Privacy controls**: optional local PII redaction (emails, phone numbers, card numbers, common IDs) before sending text to the model.
- **Secure key storage**: NVIDIA API keys (both per-model keys and a global default fallback key) are stored locally with AndroidX Security Crypto (`EncryptedSharedPreferences` backed by Android Keystore).
- **Android Share Sheet support**: share text, images, or PDFs directly into ConvoCraft from any app.
- **In-app updater**: automatically checks GitHub Releases (and supports manual checks in Settings), picks the right ABI APK for your device, downloads it with progress tracking, and launches Android package install.
- **CI/CD**: GitHub Actions builds and tests debug APKs on push/PR, publishes signed release APKs on `v*` tags, and deploys the GitHub Pages site from `docs/`.

---

## Tech stack

| Layer | Choice |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3 |
| Navigation | Navigation Compose (3-tab bottom nav) |
| Local DB | Room (sessions, replies, personas) |
| Preferences | DataStore Preferences |
| Secret storage | AndroidX Security Crypto (`EncryptedSharedPreferences`) |
| Networking | OkHttp |
| JSON | Kotlinx Serialization |
| AI API | NVIDIA NIM OpenAI-compatible Chat Completions (`/v1/chat/completions`) |
| Image loading | Coil |
| PDF text extraction | PDFBox-Android (`com.tom-roush:pdfbox-android`) |
| PDF rendering | Android `PdfRenderer` |
| Min SDK | 26 (Android 8.0) |
| Target / Compile SDK | 35 |
| Java | 17 |

---

## Project structure

```text
convocraft/
├── .github/workflows/
│   ├── ci.yml                      # Builds & tests Debug APK on every push/PR
│   ├── pages.yml                   # Deploys the static site in docs/ to GitHub Pages
│   └── release.yml                 # Builds signed APKs + SHA256SUMS + publishes GitHub Release
├── docs/
│   ├── index.html                  # GitHub Pages landing & live release download page
│   ├── styles.css
│   └── .nojekyll
├── gradle/
│   └── libs.versions.toml          # Centralized dependency version catalog
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── res/
│       │   │   ├── drawable/                # Vector launcher icons (no binary PNGs)
│       │   │   ├── mipmap-anydpi-v26/       # Adaptive icon XMLs
│       │   │   ├── values/                  # strings.xml, themes.xml
│       │   │   └── xml/                     # file_paths.xml, backup rules
│       │   └── java/com/convocraft/app/
│       │       ├── ConvoCraftApp.kt
│       │       ├── MainActivity.kt
│       │       ├── data/
│       │       │   ├── db/                  # Room entities, DAOs, database
│       │       │   ├── prefs/               # DataStore + secure API key storage
│       │       │   └── model/               # ConversationMode, AttachmentItem, ReplyOption
│       │       ├── ai/
│       │       │   ├── NvidiaApiClient.kt   # NVIDIA NIM chat completions client
│       │       │   ├── ModelRouter.kt       # Text vs vision model routing
│       │       │   ├── PromptBuilder.kt     # Mode-specific prompts + JSON schema
│       │       │   └── DocumentProcessor.kt # Image/PDF processing
│       │       ├── privacy/
│       │       │   └── PiiRedactor.kt       # Local regex PII redaction
│       │       ├── updater/
│       │       │   └── GitHubReleaseUpdater.kt
│       │       ├── ui/
│       │       │   ├── theme/
│       │       │   ├── navigation/
│       │       │   ├── screens/
│       │       │   └── components/
│       │       └── viewmodel/
│       └── test/
│           └── java/com/convocraft/app/
│               └── updater/GitHubReleaseUpdaterTest.kt
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── LICENSE
└── README.md
```

---

## Getting started

### 1. Download and install

1. Download the latest APK (v1.1.0) from [rauell1.github.io/convocraft](https://rauell1.github.io/convocraft/) or directly:
   - [`ConvoCraft-v1.1.0-arm64-v8a.apk`](https://github.com/rauell1/convocraft/releases/download/v1.1.0/ConvoCraft-v1.1.0-arm64-v8a.apk) (recommended for most modern Android phones)
   - [`ConvoCraft-v1.1.0-armeabi-v7a.apk`](https://github.com/rauell1/convocraft/releases/download/v1.1.0/ConvoCraft-v1.1.0-armeabi-v7a.apk) (for older 32-bit ARM devices)
   - [`ConvoCraft-v1.1.0-universal.apk`](https://github.com/rauell1/convocraft/releases/download/v1.1.0/ConvoCraft-v1.1.0-universal.apk) (works on all supported ABIs)
   - [`SHA256SUMS.txt`](https://github.com/rauell1/convocraft/releases/download/v1.1.0/SHA256SUMS.txt) (checksums to verify your download)
2. Install the APK on Android 8.0 (API 26) or newer.

### 2. Get an NVIDIA API key

1. Create or sign in at [build.nvidia.com](https://build.nvidia.com).
2. Generate an API key (`nvapi-...`).
3. Open ConvoCraft, go to **Settings**, paste your key, tap **Save**, and tap **Test connection**.

The key is stored locally in encrypted storage on your device.

### 3. Updating to future releases

ConvoCraft checks GitHub Releases automatically once per day on launch, and you can also check manually at any time under **Settings > App updates**.

When a newer version is published:
1. ConvoCraft shows the update dialog with release notes.
2. Tap **Download & install** to fetch the matching ABI APK directly from GitHub Releases.
3. Grant "Install unknown apps" permission if prompted by Android, then confirm the update.

---

## Building locally

Prerequisites:
- Android Studio (Ladybug or newer recommended) or Android SDK + JDK 17
- Gradle 8.10.2 (or the Gradle installation managed by your IDE)

```bash
# Debug build
gradle :app:assembleDebug

# Unit tests
gradle :app:testDebugUnitTest

# Release build (signed with debug key unless keystore.properties is provided)
gradle :app:assembleRelease
```

> This repository intentionally does **not** commit `gradle-wrapper.jar` (binary-free policy). GitHub Actions installs Gradle via `gradle/actions/setup-gradle@v4`.

---

## Releases & CI/CD

- **CI** (`.github/workflows/ci.yml`): runs on push and PR, builds debug APKs, runs unit tests, and uploads debug APK artifacts.
- **Release** (`.github/workflows/release.yml`): runs on `v*` tags (or manual dispatch), derives a monotonic SemVer `versionCode`, builds signed release APKs (`arm64-v8a`, `armeabi-v7a`, `universal`), generates `SHA256SUMS.txt`, and publishes a GitHub Release marked as Latest.
- **Pages** (`.github/workflows/pages.yml`): deploys `docs/` to GitHub Pages whenever `docs/` changes on `main`.

### Release signing secrets

For seamless in-place APK updates across releases, the repository uses a persistent signing keystore stored in GitHub Actions secrets:

| Secret | Description |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded `.jks` release keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Key alias |
| `ANDROID_KEY_PASSWORD` | Key password |

### Publishing a new release

```bash
git tag v1.2.0
git push origin v1.2.0
```

The release workflow automatically builds and attaches:
- `ConvoCraft-v1.2.0-arm64-v8a.apk`
- `ConvoCraft-v1.2.0-armeabi-v7a.apk`
- `ConvoCraft-v1.2.0-universal.apk`
- `SHA256SUMS.txt`

---

## Configuration

`gradle.properties` contains repository and version defaults that can be overridden at build time:

```properties
versionName=1.0.1
versionCode=10001
githubOwner=rauell1
githubRepo=convocraft
```

GitHub Actions passes owner, repo, version name, and version code automatically during builds.

Default NVIDIA NIM model IDs (configurable in-app under **Settings**, with quick-select presets and side-by-side per-model API key assignment):

- Text model: `nvidia/nemotron-3.5-lightning-30b-a3b`
- Vision model: `nvidia/nemotron-3.5-super-vl-120b-a12b`
- Fallback text model: `nvidia/nemotron-3.5-bolt-e4b`
- Additional built-in presets: `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning`, `mistralai/mistral-large-4-1t-a52b`

---

## Privacy notes

- Your NVIDIA API key is stored locally using AndroidX Security Crypto.
- Conversation history is stored locally in Room on your device.
- When PII redaction is enabled, ConvoCraft masks common sensitive patterns (emails, phone numbers, card numbers, and ID/IBAN-like values) in text before sending.
- Images and rendered PDF pages are sent to the selected vision model when visual analysis is needed.
- No analytics SDKs or third-party tracking are included.

---

## No-binary policy

This repository is intentionally text-only:

- No `gradle-wrapper.jar`
- No PNG/WebP launcher icons (adaptive vector drawables only)
- No binary fonts
- No committed keystores

---

## License

MIT License. See [LICENSE](LICENSE) for details.
