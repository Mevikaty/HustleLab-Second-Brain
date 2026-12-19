# Google Play Release Kit — HustleLab Second Brain

## Store Metadata

- **App Title (≤30 chars):** `HustleLab Second Brain` (22 chars)
- **Package ID:** `nl.hustlelab.secondbrain`
- **Category:** Productivity
- **Store Icon:** `store_assets/play_store_icon_512.png` (512×512 PNG)
- **Feature Graphic:** `store_assets/feature_graphic_1024x500.png` (1024×500 PNG)

### Short Description (en-US, ≤80 chars)
Private offline-first AI knowledge vault with Markdown, PDF import & graph.

### Short Description (nl-NL, ≤80 chars)
Privé offline-first AI-kenniskluis met Markdown, PDF-import en kennisgraaf.

### Full Description (en-US)
Organize your personal knowledge inside a private, encrypted, offline-first vault. HustleLab Second Brain stores Markdown notes, PDFs, TXT files, uploaded photos, and nested folder archives securely inside app-private storage encrypted with Android Keystore AES-256-GCM.

Key features:
- Expandable nested folder tree with subfolder creation, Markdown editor with live preview, autosave, undo/redo, tags, favorites, and cross-links.
- Zero-permission upload for PDFs, photos (via Android Photo Picker), TXT, Markdown, and full nested folder archives without altering original files.
- Fast offline hybrid search combining SQLite FTS4 and TF-IDF semantic similarity with highlighted snippets and photo thumbnails.
- Interactive knowledge graph that clearly separates confirmed cross-links from AI-suggested relationships.
- Offline-first local RAG with source citations and explicit missing-evidence warnings.
- Optional opt-in Gemini Hydrogen, Gemini Vision OCR for photos, and Gemini 4 Carbon Deep Thinking modes (via Firebase AI Logic + App Check) only after explicit user consent.
- Optional PIN and biometric vault lock, portable Markdown ZIP export, PBKDF2 AES-256-GCM `.hlvault` backups, and one-tap complete vault deletion.

### Full Description (nl-NL)
Orden je persoonlijke kennis in een privé, versleutelde, offline-first kluis. HustleLab Second Brain bewaart Markdown-notities, PDF’s, TXT-bestanden, geüploade foto’s en mappenarchieven veilig in de privé-opslag van de app, versleuteld met Android Keystore AES-256-GCM.

Belangrijkste functies:
- Uitklapbare mappenstructuur met submappen, Markdown-editor met live voorbeeld, automatisch opslaan, ongedaan maken/opnieuw, tags, favorieten en kruisverwijzingen.
- Upload zonder brede opslagrechten voor PDF’s, foto’s (via Android Photo Picker), TXT, Markdown en complete mappenarchieven zonder originele bestanden aan te passen.
- Snel offline hybride zoeken met SQLite FTS4 en TF-IDF semantische overeenkomst met gemarkeerde passages en fotovoorbeelden.
- Interactieve kennisgraaf die bevestigde kruisverwijzingen duidelijk onderscheidt van AI-suggesties.
- Offline-first lokale RAG met exacte bronvermeldingen en waarschuwing bij ontbrekend bewijs.
- Optionele opt-in Gemini Hydrogen, Gemini Vision OCR voor foto’s en Gemini 4 Carbon Deep Thinking-modus via Firebase AI Logic (alleen na expliciete toestemming).
- Optioneel PIN-/biometrieslot, draagbare Markdown ZIP-export, versleutelde `.hlvault`-back-ups en volledig wissen van alle gegevens en sleutels.

### Release Notes (v1.0.0)
- Initial release with encrypted local vault, nested folder tree & subfolders, Markdown editor, PDF/photo/TXT/MD/folder archive import, hybrid FTS4 + semantic search, interactive knowledge graph, offline local RAG, optional Gemini Deep Thinking & Vision OCR opt-in, biometric/PIN lock, `.hlvault` backups, and NL/EN localization.

---

## Data Safety Form Answers (Play Console)

- **Does the app collect or share any required user data types?** No mandatory collection.
- **Optional user-initiated data transfer:** When a user explicitly consents to opt-in Cloud Gemini AI, user prompts and top matching local text excerpts are transmitted ephemerally over HTTPS (TLS) via Firebase AI Logic / App Check strictly to return the requested answer.
- **Advertising / Analytics / Trackers:** None.
- **Data encrypted in transit:** Yes (HTTPS/TLS).
- **Data encrypted at rest locally:** Yes (Android Keystore AES-256-GCM).
- **Can users request data deletion?** Yes — full local wipe built into Privacy & Settings (`Erase entire vault & keys`), no server account exists.

## Content Rating Guidance
- Target age: General / Everyone (no user-generated public feeds, no ads, no gambling, no violence).
- AI-generated content policy: App clearly labels AI outputs, cites source passages, and warns about missing evidence.

## Pre-Submission Play Console Checklist
- [ ] Host `PRIVACY_POLICY.md` at a public HTTPS URL and enter it in Play Console.
- [ ] Complete developer identity verification and Data Safety questionnaire.
- [ ] Create Play App Signing upload key and build signed `.aab` (`./gradlew :app:bundleRelease` with `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`).
- [ ] Upload phone and tablet screenshots (light & dark themes, NL/EN).
- [ ] Configure Google Play Billing one-time SKU only when ready to enable Pro unlock.
- [ ] Run required closed testing track before requesting production rollout.
- [ ] Confirm 16 KB page-size check passes (verified: pure-Kotlin PDF extractor, zero custom native `.so` libraries).
