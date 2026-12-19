# Privacy Policy — HustleLab Second Brain

**Effective date:** December 19, 2026  
**Developer:** HustleLab (`nl.hustlelab.secondbrain`)  
**Contact:** hustlelab@pm.me

---

## English (en-US)

### 1. Summary
HustleLab Second Brain is designed to keep your personal notes and documents **private and local on your device**. There is **no mandatory account**, **no advertising**, **no analytics**, and **no telemetry**.

### 2. Data Stored Locally on Your Device
All notes, imported documents (Markdown, TXT, PDF, nested folder archives), uploaded photos, tags, folders, search indexes, knowledge graph links, and chat history are stored exclusively inside the app's private sandbox on your device.
- Note bodies, document chunks, and chat messages are encrypted at rest with **Android Keystore (AES-256-GCM)**.
- Uploaded photos are saved inside app-private storage (`filesDir/vault_media/`) and removed permanently when deleted or when the vault is wiped.
- Automatic Android cloud backup is disabled (`allowBackup="false"`).
- Optional PIN lock stores only a salted PBKDF2 hash, never a plaintext PIN.

### 3. Permissions Used
- **`USE_BIOMETRIC`**: Used solely to unlock your local vault if you enable biometric unlock.
- **`INTERNET`**: Used **only** if you explicitly opt in to Cloud Gemini AI features. When using Offline Local RAG mode (the default), the app makes no AI network requests.
- **Storage Access Framework (SAF)**: We do not request broad storage permissions. The app accesses only the specific files or folders you select via Android's system picker and never modifies original files.

### 4. Optional Cloud AI Processing (Opt-In Only)
By default, AI summarization, tagging, link suggestions, hybrid search, and baseline Q&A run offline on your device.
If—and only if—you explicitly grant consent to enable **Gemini Hydrogen** or **Gemini Deep Thinking (Carbon)**:
- Your question and the top matching local source passages are transmitted securely over HTTPS via **Firebase AI Logic**, protected by **Firebase App Check**.
- Retrieved passages are sanitized against prompt-injection instructions prior to transmission.
- You can revoke consent anytime in **Privacy & Settings**, immediately returning the app to 100% offline mode.

### 5. Backups, Export & Complete Deletion
- You may export all notes as a portable Markdown `.zip` file or create a password-encrypted `.hlvault` backup (PBKDF2 + AES-256-GCM) to a location of your choice.
- You can permanently delete all notes, indexes, links, preferences, and destroy the Android Keystore master key at any time using **Privacy & Settings → Erase entire vault & keys**.

---

## Nederlands (nl-NL)

### 1. Samenvatting
HustleLab Second Brain is ontworpen om je persoonlijke notities en documenten **privé en lokaal op je apparaat** te houden. Er is **geen verplicht account**, **geen advertenties**, **geen analytics** en **geen telemetrie**.

### 2. Lokaal opgeslagen gegevens
Alle notities, geïmporteerde documenten (Markdown, TXT, PDF, mappenarchieven), geüploade foto’s, tags, mappen, zoekindexen, kennisgraaf-links en chatgeschiedenis worden uitsluitend binnen de privé-opslag van de app bewaard.
- Notitieteksten, tekstblokken en chatberichten worden versleuteld opgeslagen met **Android Keystore (AES-256-GCM)**.
- Geüploade foto’s staan uitsluitend in app-privé-opslag (`filesDir/vault_media/`) en worden definitief verwijderd zodra je ze wist of de kluis leegmaakt.
- Automatische Android cloud-back-up staat uit (`allowBackup="false"`).
- Een optionele pincode wordt uitsluitend als gezouten PBKDF2-hash bewaard.

### 3. Rechten (permissies)
- **`USE_BIOMETRIC`**: Alleen gebruikt om je kluis te ontgrendelen als je biometrie inschakelt.
- **`INTERNET`**: Wordt **alleen** gebruikt als je expliciet toestemming geeft voor opt-in Cloud Gemini AI. In de standaard offlinemodus worden geen AI-netwerkverzoeken gedaan.
- **Storage Access Framework (SAF)**: De app vraagt geen brede opslagrechten en opent alleen bestanden of mappen die je zelf kiest.

### 4. Optionele Cloud AI (alleen na toestemming)
Standaard draaien samenvattingen, tags, link-suggesties, hybride zoeken en basis-RAG volledig offline. Alleen na jouw expliciete toestemming worden je vraag en de beste lokale bronpassages via HTTPS en **Firebase AI Logic (App Check)** verwerkt door Gemini. Je kunt toestemming altijd intrekken in **Privacy & Instellingen**.

### 5. Export & volledige verwijdering
Je kunt je kluis altijd exporteren als Markdown `.zip`, een versleutelde `.hlvault`-back-up maken of alle gegevens en sleutels definitief wissen via **Privacy & Instellingen → Wis volledige kluis & sleutels**.
