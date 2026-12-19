# HustleLab Second Brain

**Package ID:** `nl.hustlelab.secondbrain`  
**Version:** `1.0.0`  
**Languages:** Dutch (`nl-NL`), English (`en-US`)

A private, offline-first AI knowledge vault built natively in Kotlin and Jetpack Compose (Material 3). Organize Markdown notes inside a nested folder tree, upload PDFs and photos (via zero-permission Android Photo Picker), import Markdown/TXT/PDF/photo folder archives via Android Storage Access Framework (SAF), search locally with hybrid FTS4 + TF-IDF cosine ranking, explore explicit cross-links vs. AI-suggested connections in an interactive knowledge graph, and query verified local sources using either 100% offline RAG or opt-in Cloud Gemini Deep Thinking.

---

## Architecture Overview

- **UI:** Jetpack Compose + Material 3 with custom local fonts (`Space Grotesk`, `Inter`, `JetBrains Mono`), dark/light/system themes, adaptive `NavigationBar` (phones) / `NavigationRail` (tablets), TalkBack `contentDescription`s, `testTag`s, and `enableEdgeToEdge()`.
- **State & Storage:** MVVM (`VaultViewModel` + `StateFlow`), Room/SQLite with FTS4 virtual search table (`notes_fts`), DataStore Preferences, and WorkManager (`VaultIndexWorker`) for incremental background indexing.
- **Security & Encryption:**
  - Note bodies, document chunks, and chat history are encrypted at rest with **Android Keystore AES-256-GCM** (`VaultCrypto`).
  - Automatic Android cloud backup is disabled (`allowBackup="false"`, `backup_rules.xml`, `data_extraction_rules.xml`).
  - Portable encrypted `.hlvault` backups use **PBKDF2WithHmacSHA256 (120,000 iterations) + AES-256-GCM**.
  - Optional Vault Lock uses **salted PBKDF2 PIN hashing (100,000 iterations)** and **AndroidX `BiometricPrompt`**.
  - Import boundary (`SafeImportValidator`) enforces file size caps (10 MB / file, 500 files / vault), path traversal sanitization, and prompt-injection neutralization before RAG context assembly.
- **Zero-Permission File & Photo Access:** PDF, TXT, Markdown, nested folder archives, ZIP exports, and `.hlvault` backups use Android Storage Access Framework (`OpenDocument`, `OpenDocumentTree`, `CreateDocument`). Photos use the zero-permission Android Photo Picker (`PickVisualMedia`) and are stored privately inside `filesDir/vault_media/` (EXIF-normalized, downscaled, excluded from auto-backup). Original files are never modified.
- **Database Migration:** Room v1 → v2 (`MIGRATION_1_2`) safely adds `mediaPath` without losing existing notes.
- **16 KB Page-Size Compliance:** Uses a pure-Kotlin PDF text extractor (`DocumentImporter`) with zero native `.so` dependencies.

---

## AI Modes & Explicit Consent

1. **Offline Local RAG (default — 0 network bytes):**
   - Extractive TF-IDF summarization, keyword/tag suggestions, semantic related-note discovery, and source-grounded extractive Q&A with explicit missing-evidence warnings.
   - Runtime check detects whether `com.google.android.aicore` is present on the device and degrades gracefully when absent.
2. **Gemini Hydrogen (opt-in only):**
   - Powered by Firebase AI Logic (`firebase-ai`) protected by **Firebase App Check** (no embedded API key).
   - Uses `gemini-4-hydrogen` (`ThinkingLevel.LOW`) with split-timeout failover to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`).
3. **Gemini 4 Carbon Deep Thinking (opt-in only):**
   - Uses `gemini-4-carbon` with `ThinkingLevel.HIGH` and **no `maxOutputTokens` cap** for complex synthesis over verified local `<evidence>` passages.

No data ever leaves the device unless the user explicitly grants Cloud Gemini consent in the dialog or Settings.

---

## Setup & Requirements

- **Compile SDK / Target SDK:** 37 (`minSdk = 24`)
- **Signing & Firebase:**
  - Debug builds use the environment-provided `debug.keystore` and `DebugAppCheckProviderFactory`.
  - Release builds use `RecaptchaAppCheckProviderFactory` with `recaptcha_site_key` in `app/src/main/res/values/firebase_applet_config.xml`.
  - No secrets or API keys are committed to source control.
- **Release Signing (Remaining Manual Step):**
  - Provide `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` via your secure CI/CD secrets or local environment when building a production Play Store AAB with Play App Signing.

---

## Store Assets & Release Docs

- `store_assets/play_store_icon_512.png` — 512×512 Play Store icon
- `store_assets/feature_graphic_1024x500.png` — 1024×500 Play Store feature graphic
- `PRIVACY_POLICY.md` — Accurate privacy policy ready for public HTTPS hosting
- `PLAY_STORE_LISTING.md` — NL/EN store descriptions, release notes, Data Safety answers, Content Rating guidance, and Play Console checklist

---

## Known Limitations (v1.0.0)

- **Scanned / Encrypted PDFs:** The pure-Kotlin PDF extractor handles text-based and `FlateDecode` PDFs; scanned image-only PDFs require OCR before import, and password-protected PDFs are rejected with an explicit message.
- **Google Play Billing:** Core privacy, offline search, Markdown export, encrypted backups, and vault deletion remain free. One-time Pro unlock UI is intentionally inactive until Play Console product SKUs are created and verified.
- **On-Device LLM Weights:** On devices without system AICore / Gemini Nano, the app automatically uses its built-in deterministic offline engine rather than downloading unverified multi-GB model files silently.
