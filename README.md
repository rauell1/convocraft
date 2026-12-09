# ConvoCraft

**ConvoCraft** is a production-ready Android app that helps you craft better real-life replies. It acts as an AI conversation coach across:

- **Professional / Workplace** — colleagues, managers, clients, HR
- **Business & Negotiations** — pricing, vendors, partnerships, deals
- **Formal & Casual Emails** — structured, send-ready drafts
- **Flirtatious / Dating** — playful, respectful, consent-aware replies

ConvoCraft accepts **pasted/typed messages, chat screenshots, photos, PDFs, and long reports**. It analyzes the context and generates three ready-to-send reply options with tone labels, strategy notes, and risk flags.

Built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, and **NVIDIA NIM**.

---

## Features

- **4 conversation modes** with mode-specific coaching and tone presets.
- **Multimodal input**: paste text, attach screenshots/photos, or share PDFs/reports.
- **Smart model routing**:
  - Text-only drafts → fast text model (Lightning 30B class, configurable).
  - Screenshots/images/PDFs/reports → multimodal vision model (Super VL 120B class, configurable).
- **3 reply variants per generation** (safer / balanced / bolder angles) with:
  - copy/share actions
  - refine actions: *Shorter*, *Bolder*, *Softer*, and more
  - "Why this works" strategy note
  - risk/assumption flags
- **Tone controls**: preset + warmth, directness, length, and playfulness sliders.
- **PDF + report support**:
  - on-device text extraction (PDFBox-Android)
  - native page rendering (Android `PdfRenderer`) for scanned/visual PDFs
  - hybrid text + vision analysis
- **Local history** (Room): saved sessions, favorites, search, continue-thread.
- **Privacy controls**: optional local PII redaction (emails, phone numbers, card numbers, common IDs) before sending text to the model.
- **Secure key storage**: NVIDIA API key stored with AndroidX Security Crypto (Keystore-backed encrypted storage).
- **Android Share Sheet support**: share text, images, or PDFs directly into ConvoCraft.
- **In-app updater**: checks GitHub Releases, downloads the right APK, and launches install.
- **CI/CD**: GitHub Actions builds debug APKs on push/PR and publishes signed release APKs on tags.

---

## Tech stack

| Layer | Choice |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3 |
| Navigation | Navigation Compose (3-tab bottom nav) |
| Local DB | Room (sessions, replies, personas) |
| Preferences | DataStore Preferences |
| Secret storage | AndroidX Security Crypto (EncryptedSharedPreferences) |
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
│   ├── ci.yml                      # Builds & verifies Debug APK on every push/PR
│   └── release.yml                 # Builds signed APKs + SHA256SUMS + publishes GitHub Release
├── gradle/
│   └── libs.versions.toml          # Centralized dependency version catalog
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/
│       │   ├── drawable/                # Vector launcher icons (no binary PNGs)
│       │   ├── mipmap-anydpi-v26/       # Adaptive icon XMLs
│       │   ├── values/                  # strings.xml, themes.xml
│       │   └── xml/                     # file_paths.xml, backup rules
│       └── java/com/convocraft/app/
│           ├── ConvoCraftApp.kt
│           ├── MainActivity.kt
│           ├── data/
│           │   ├── db/                  # Room entities, DAOs, database
│           │   ├── prefs/               # DataStore + secure API key storage
│           │   └── model/               # ConversationMode, AttachmentItem, ReplyOption
│           ├── ai/
│           │   ├── NvidiaApiClient.kt   # NVIDIA NIM chat completions client
│           │   ├── ModelRouter.kt       # Text vs vision model routing
│           │   ├── PromptBuilder.kt     # Mode-specific prompts + JSON schema
│           │   └── DocumentProcessor.kt # Image/PDF processing
│           ├── privacy/
│           │   └── PiiRedactor.kt       # Local regex PII redaction
│           ├── updater/
│           │   └── GitHubReleaseUpdater.kt
│           ├── ui/
│           │   ├── theme/
│           │   ├── navigation/
│           │   ├── screens/
│           │   └── components/
│           └── viewmodel/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
└── README.md
```

---

## Getting started

### 1. Get an NVIDIA API key

1. Create/sign in at [build.nvidia.com](https://build.nvidia.com).
2. Generate an API key (`nvapi-...`).
3. Open ConvoCraft → **Settings** → paste your key → **Save** → **Test connection**.

The key is stored locally in encrypted storage on your device.

### 2. Build locally

Prerequisites:
- Android Studio (Ladybug+ recommended) or Android SDK + JDK 17
- Gradle 8.10.2 (or use the system Gradle installed by your IDE)

```bash
# Debug build (uses the Gradle installed on your system)
gradle :app:assembleDebug

# Release build (signed with debug key unless keystore.properties is provided)
gradle :app:assembleRelease
```

> This repository intentionally does **not** commit `gradle-wrapper.jar` (binary-free policy). The GitHub Actions workflows install Gradle via `gradle/actions/setup-gradle@v4`.

### 3. GitHub Actions

- **CI** (`.github/workflows/ci.yml`): runs on push/PR, builds and uploads debug APKs.
- **Release** (`.github/workflows/release.yml`): runs on `v*` tags (or manual dispatch), builds signed APKs, generates `SHA256SUMS.txt`, and publishes a GitHub Release.

#### Release signing secrets (recommended)

For stable OTA updates, configure these repository secrets:

| Secret | Description |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded `.jks` keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Key alias |
| `ANDROID_KEY_PASSWORD` | Key password |

If secrets are not set, the release workflow generates a temporary CI keystore so the build still produces a signed APK (but updates won't be installable over previous CI-signed builds).

#### Create a release

```bash
git tag v1.0.0
git push origin v1.0.0
```

The workflow will publish:
- `ConvoCraft-v1.0.0-arm64-v8a.apk` (recommended for most phones)
- `ConvoCraft-v1.0.0-universal.apk`
- `SHA256SUMS.txt`

---

## Configuration

`gradle.properties` contains defaults that can be overridden at build time:

```properties
versionName=1.0.0
versionCode=1
githubOwner=YOUR_GITHUB_USERNAME
githubRepo=convocraft
```

GitHub Actions overrides owner/repo automatically:

```bash
-PgithubOwner=${{ github.repository_owner }} -PgithubRepo=${{ github.event.repository.name }}
```

Default model IDs (also configurable in-app under Settings):

- Text model: `nvidia/llama-3.3-nemotron-super-49b-v1`
- Vision model: `meta/llama-3.2-90b-vision-instruct`
- Fallback text model: `meta/llama-3.1-8b-instruct`

You can replace these with any compatible NVIDIA NIM model IDs available to your account.

---

## Privacy notes

- Your NVIDIA API key is stored locally using AndroidX Security Crypto.
- Conversation history is stored locally in Room on your device.
- When PII redaction is enabled, ConvoCraft masks common sensitive patterns (emails, phone numbers, card numbers, IDs/IBAN-like values) in text before sending.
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

Add your preferred license before distributing.
