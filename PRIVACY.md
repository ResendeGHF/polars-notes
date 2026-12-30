# Polars privacy policy

- **Applies to:** Polars for Android (`com.notes`) version 1.0.04 and later releases until a replacement policy is published
- **Last updated:** 27 December 2026
- **Official distribution:** GitHub Releases of `ResendeGHF/polars-notes` (see [SECURITY.md](SECURITY.md) for signing and verification)

## 1. Summary

- [2. Architecture and data flow](#2-architecture-and-data-flow)
- [3. Data kept on your device](#3-data-kept-on-your-device)
  - [Notes, attachments, and sidecars](#notes-attachments-and-sidecars)
  - [App-private storage](#app-private-storage)
  - [Android backup and device-to-device transfer](#android-backup-and-device-to-device-transfer)
  - [Microphone, camera, and attachments](#microphone-camera-and-attachments)
  - [Device permissions](#device-permissions)
- [4. Data the Polars project receives](#4-data-the-polars-project-receives)
- [5. Optional network features and services](#5-optional-network-features-and-services)
  - [GitHub Releases — application updates](#github-releases--application-updates)
  - [Google Drive synchronization (optional)](#google-drive-synchronization-optional)
  - [Local-network cast (optional)](#local-network-cast-optional)
  - [Other cloud synchronization: Nextcloud, Filen, Dropbox, and WebDAV (optional)](#other-cloud-synchronization-nextcloud-filen-dropbox-and-webdav-optional)
  - [AI / LLM / vision-model features (optional)](#ai--llm--vision-model-features-optional)
  - [Python Notebook and package downloads (optional)](#python-notebook-and-package-downloads-optional)
  - [Handwritten-maths models and custom LLM API](#handwritten-maths-models-and-custom-llm-api)
  - [Optional Google ML Kit Digital Ink Recognition](#optional-google-ml-kit-digital-ink-recognition)
  - [Proprietary Onyx BOOX SDK](#proprietary-onyx-boox-sdk)
  - [LAN and desktop companion synchronization (optional)](#lan-and-desktop-companion-synchronization-optional)
  - [OpenPGP export and import](#openpgp-export-and-import)
  - [Sharing, importing, readers, and external apps](#sharing-importing-readers-and-external-apps)
- [6. Bundled third-party components with telemetry or unauditable behavior](#6-bundled-third-party-components-with-telemetry-or-unauditable-behavior)
  - [Microsoft ONNX Runtime for Android](#microsoft-onnx-runtime-for-android)
  - [Google ML Kit Digital Ink Recognition and Google data-transport libraries](#google-ml-kit-digital-ink-recognition-and-google-data-transport-libraries)
  - [Onyx BOOX SDK](#onyx-boox-sdk)
  - [Local-only libraries](#local-only-libraries)
- [7. Encryption, security, and your responsibilities](#7-encryption-security-and-your-responsibilities)
- [8. Retention, deletion, and your choices](#8-retention-deletion-and-your-choices)
- [9. Third-party privacy references](#9-third-party-privacy-references)
- [10. Changes to this policy](#10-changes-to-this-policy)
- [11. Contact](#11-contact)

## 2. Architecture and data flow

Polars has three data boundaries:

1. **Your notes folder (SAF):** A folder on internal storage, an SD card, or a cloud-backed document provider that you grant through Android's folder picker, or the app's built-in app-owned **Internal storage** location (`getExternalFilesDir(null)/Notes`) exposed through its documents provider. Polars reads and writes only within the tree you choose, plus files you explicitly share or pick. Notes are stored as ordinary `.pnote` paged documents and `.pcanva` canvases, together with PDFs, images, audio, templates, and exported files you create. There is no proprietary cloud store.
2. **App-private Android storage:** Settings, caches, temporary working files, keys, local indexes, sync bookkeeping, and downloaded models live in the app sandbox. Android's app sandbox and file-based encryption protect these files from other ordinary apps. Specific exclusions and backup behavior are described below and in [SECURITY.md](SECURITY.md).
3. **Explicit network boundaries:** Only the optional functions listed in section 5 make network requests. Polars operates no server between you and those destinations. For example, Google Drive sync talks directly from the phone to Google, Nextcloud/WebDAV sync talks directly to the server you configure, Filen and Dropbox sync talk directly to those services, and LLM requests go directly from the phone to the endpoint you configure.

Inside your notes folder, Polars keeps hidden helper data in `.xnote/`:

- `.xnote/colors.json` and `.xnote/color-names.json`: item colours and colour names
- `.xnote/pins.json`: pinned items
- `.xnote/metadata.json`: user-authored note abstracts and keywords
- `.xnote/templates/` and `.xnote/note-templates/`: templates and reusable notes
- `.xnote/syncignore`: local exclusions for cloud sync (all providers)
- `.xnote/trash/`: deleted items retained on the device and excluded from cloud sync

These sidecar files sit alongside your notes and are not sent to the Polars project. If you enable a sync feature, the files in the chosen folder are handled as described in section 5.

## 3. Data kept on your device

### Notes, attachments, and sidecars

Polars stores note documents, canva canvases, PDFs, images, audio recordings, colours, metadata, pins, templates, and exports where you choose. If you use the app's built-in Internal storage location, those files live in the app's external files directory under `getExternalFilesDir(null)/Notes`, are removed on uninstall, and are excluded from Polars' backup allowlist. They are ordinary files in app-specific external storage and are accessible according to the operating system's storage permissions and your device or file-manager setup. The app never moves your notes to a Polars service.

If you enable **Preferences → Home → Trash and imports → Automatically import .sdocx files**, Polars recursively scans your selected notes folder, converts each Samsung Notes `.sdocx` file into a native note beside it, and permanently deletes the original `.sdocx` only after the new note has been successfully written. Files that fail to parse or write are left in place, and a `.sdocx` with an existing same-stem note is skipped without deleting it. This behavior is off by default and can be disabled at any time; while disabled, `.sdocx` files remain untouched and can be converted manually from the explorer.

In an **encrypted folder**, the contents, sidecars, assets, and filenames are protected as described in section 7 and [SECURITY.md](SECURITY.md). Format-2 encrypted folders (created by current releases) encrypt contents with AES-256-GCM and filename/folder names with deterministic AES-256-GCM-SIV. A plain `.xnotes-vault` marker remains at the vault root so that sync tools and the app can recognise it. Legacy format-1 encrypted folders remain readable: their contents are encrypted, but their original file and folder names remain plaintext.

### App-private storage

Polars stores the following in its Android app-private storage:

- **Settings and local state:** preferences, toolbar/workspace configuration, recent items, pins, folder views, created times, view state, audio positions, local metadata/page-count caches, and UI placement.
- **Imported assets:** fonts, code themes, template library, stickers, and settings-backup archives you choose to import. A settings export contains all app preferences and imported assets, but excludes notes, the notes-folder URI, pins, recents, window/session state, and credentials such as API keys, cloud-sync tokens/passwords/sessions, PGP keys, and companion pairings.
- **Working files and caches:** page renders, thumbnails (`note_thumbs/`), open-note and tab working files (`session/`, `session-b/`, `session_*`, `tab-sessions/`), PDF/image/encode scratch directories (`pdfsrc*`, `noteimg*`, `savetmp*`, `batchpdf*`, `port*`), PDF export staging (`pdfexport/`, `pdfcommit/`), and temporary recording files. These can contain plaintext while a note is open and are not backed up or synced by Polars.
- **Encrypted-folder working files:** `vaultwork/` holds temporary decrypted working copies while an encrypted folder is unlocked. On lock/close Polars overwrites these files with zeros and deletes them on a best-effort basis. They are excluded from Android backup and device transfer.
- **OpenPGP material:** passphrase-wrapped private keys and public keys in `pgp/`. Secret keys are stored armored and encrypted with AES-256 and an iterated S2K passphrase; this directory is excluded from Android backup and device transfer.
- **Companion/LAN state:** locally generated TLS certificate/private key and bearer token, pinned peer fingerprints, paired device records, per-file grants, addresses, nicknames, and sync journals under `share/` and related app directories. This material is excluded from Android backup and device transfer. The companion database is not encrypted at the application layer; it holds addresses, names, fingerprints, and grant metadata, not note contents. Its TLS private key is protected by the app sandbox and excluded from backup.
- **Google Drive sync state:** OAuth refresh token, account email/display name, sync records, page tokens, and logs under `noBackupFilesDir/sync/`. The access token is kept in memory. This directory is excluded from Android backup by Android itself.
- **Other cloud sync state:** Nextcloud, WebDAV, Dropbox, and Filen credentials/sessions are stored in app-private SharedPreferences (`nextcloud_secure.xml`, `webdav_secure.xml`, `dropbox_secure.xml`, `filen_secure.xml`) sealed with AES-256-GCM using a non-exportable AndroidKeyStore key (`SecureBlob`). Their sync records, state, and logs live under `noBackupFilesDir/sync-nextcloud/`, `sync-webdav/`, `sync-dropbox/`, and `sync-filen/`. These files are excluded from Android backup and settings exports.
- **Local AI indexes and caches:** `llm_rag.db` (SQLite) stores locally chunked note text, hashed bag-of-words embeddings, note metadata, and cached image summaries; `note_links.db` stores the local note-link graph; `note_keywords.db` stores the normalized note-name/keyword/abstract search index and term postings used for instant explorer search. All are app-private plaintext databases. Notes inside encrypted vault folders are excluded from these indexes (unlocked vault search rows live only in RAM and are discarded on lock). None of these databases is included in Android backup or device transfer. Both graph and keyword indexes are rebuildable caches: Polars repopulates the graph from note files when notes are opened and when the Graph screen rescans, and rebuilds the keyword index from the per-folder `.xnote/metadata.json` sidecars when folders are listed, prewarmed, or searched cold, so reinstalls and restored backups do not lose links, keywords, or metadata stored in the notes themselves.
- **LLM API keys:** stored per named profile in app-private SharedPreferences (`latex_ai.xml`), excluded from Android backup/device transfer and settings exports. The custom handwritten-math LLM API key is stored separately in `math_llm_secure.xml`, sealed with AES-256-GCM under a non-exportable AndroidKeyStore key (`SecureBlob`), and excluded from the same backups/exports. LLM profile definitions, the custom math URL/model/prompt, and the local VLM Allow/Ask/Deny tool policy map are ordinary preferences in `config/` with no secret keys; they may travel in portable settings backups and the Android backup allowlist.
- **Python Notebook working state:** `filesDir/python_notes/` contains the local Python engine configuration/cache, installed pure-Python packages (`python_notes/packages/`), and a per-session sandbox working copy (`python_notes/<session-hash>/sandbox/`). Notebook cells, cached outputs, variable summaries and sandbox files are also stored inside each note/canvas (`math_studio`/`math_json` snapshots), so they inherit that note's storage, backup, export, sync, and encrypted-folder rules. The app-private `python_notes/` directory is excluded from Android backup/device transfer and settings exports; installed packages can be uninstalled in the Packages screen, and clearing app data removes the rest.
- **Downloaded models:** optional handwritten-maths models under `addons/math-ocr/models/<model-id>/` — TexTeller 3.0 (`encoder_model.onnx`, `decoder_model.onnx`, `tokenizer.json`, about 318 MB), pix2text-mfr 1.5 (three files, about 120 MB) or PP-FormulaNet-L 1.0 (`model.onnx`, `tokenizer.json`, about 370 MB) — the optional speech-to-text model under `addons/speech/whisper-tiny/` (`encoder_model_quantized.onnx`, `decoder_model_merged_quantized.onnx`, `vocab.json`, about 42 MB) — plus ML Kit handwriting models managed by the ML Kit SDK. Models are excluded from backup and can be deleted or re-downloaded; each installed model keeps only its own files and a small version marker.
- **Transient dictation audio:** raw 16 kHz mono PCM recorded for dictation is written only to one temporary file under the app's private cache (`cache/dictation/`). It is deleted immediately after local conversion finishes, or immediately on cancel/failure; any leftover from a killed process is removed on the next app start. Dictation is cancelled (and its temporary file removed) when the app stops. A transcript of a stored recording is saved inside that note/canvas (the audio item's `transcript` manifest field) when transcription finishes, so reopening it does not transcribe again; it follows that note's storage, sync, encryption, and backup rules. **Place in canvas as Markdown** additionally inserts the text as ordinary page/canvas content.
- **Update cache:** downloaded APK files staged in the cache directory for Android's package installer. Cache files are not part of Android backup.

Polars does not intentionally keep an app-wide analytics, crash-reporting, or usage-log database, and app debug logs (logcat) stay on the device unless you extract them. Minimal UI placement preferences (`zoombar.xml`, `pencilcase.xml`) and local settings/assets are the only app data allowed into Android backup, as explained next.

### Android backup and device-to-device transfer

Polars sets `android:allowBackup="true"`, but its backup rules use an explicit allowlist. With Android Auto Backup or device-to-device transfer enabled, Android may copy only:

- portable app settings and local state under **`config/`** (this can include your settings, LLM profile definitions and endpoints, the custom handwritten-math URL/model/prompt, recent/pinned-item names and URIs, folder-view metadata, and other local UI/bookkeeping data; it does not include API keys or note contents)
- imported **`fonts/`**, **`templates/`**, **`stamps/`**, and **`theme/`** assets
- panel placement preferences (`zoombar.xml`, `pencilcase.xml`)

Everything else is excluded by omission, including the built-in Internal storage notes folder (`getExternalFilesDir(null)/Notes`), `vaultwork/`, `pgp/`, `share/`, `note_thumbs/`, `session/`, `session-b/`, `session_*`, `tab-sessions/`, `pdfsrc*`, `noteimg*`, `savetmp*`, `batchpdf*`, `port*`, `pdfexport/`, `pdfcommit/`, `recordings/`, `addons/`, `python_notes/` (Python engine caches, installed packages and sandbox working copies), the SQLite databases (`llm_rag.db`, `note_links.db`, `note_keywords.db`), Drive sync no-backup storage (`sync/`), other cloud-sync no-backup storage (`sync-nextcloud/`, `sync-webdav/`, `sync-dropbox/`, `sync-filen/`), the encrypted sync credential prefs (`nextcloud_secure.xml`, `webdav_secure.xml`, `dropbox_secure.xml`, `filen_secure.xml`), `latex_ai.xml`, `math_llm_secure.xml`, `companion.xml` preferences, `note_tabs_workspace.xml`, and the private cache (`cache/`, including transient `dictation/`). Restoring a backup or migrating to a new device does not restore LLM keys, the custom handwritten-math API key, cloud-sync credentials/sessions, Drive tokens, PGP keys, companion pairings/TLS identity, downloaded models, open tabs, or local indexes; re-enter keys, re-pair companions, and download models again as needed. Note links and clickable links live in the notes themselves; the excluded link-graph cache is rebuilt from the notes when they are opened or the Graph screen refreshes, so no links are lost.

Android's backup provider (typically Google for cloud backup) is chosen and controlled by your device settings. If you do not want even the allowed settings/assets copied off-device, disable Android backup and device transfer for Polars in Android settings. Uninstalling Polars may not delete notes stored in your chosen SAF folder.

### Microphone, camera, and attachments

Polars asks for microphone access only when you start an audio recording or local dictation, and captures audio only while that recording/dictation is active. A finished **Record audio** recording is saved permanently in the note or notes folder you selected; its file, playback and ink-sync data are not altered by transcription. Dictation records to one temporary PCM file under private `cache/dictation/` solely for local speech-to-text conversion, then deletes it immediately (conversion, cancel, failure, or app stop). Dictation text is inserted into the field you invoked it from; a stored-recording transcript is shown in the floating transcript pane and cached on its audio item in the note when transcription completes (or placed as ordinary Markdown if you choose **Place in canvas as Markdown**). Polars does not upload recordings, dictation audio, or transcript text unless you explicitly share/export them, include them in an LLM request, or enable synchronization of the folder containing them.

Polars does not request the `CAMERA` permission; insertion of photos uses Android's system camera/photo-picker flow. Files imported from other apps are read through Android's document picker, share intent, or the specific file you select.

### Device permissions

The app's own manifest requests:

| Permission | Purpose |
| --- | --- |
| `INTERNET` | Required for the optional network features listed in section 5, including public-HTTPS requests made by Python Notebook cells; local note editing and offline bundled Python packages work without it |
| `RECORD_AUDIO` | Audio recording while you are recording a note, or while local dictation is actively capturing speech (temporary dictation audio is deleted after conversion) |
| `RECEIVE_BOOT_COMPLETED` | Re-arm opt-in task due alarms after reboot/app update or clock/timezone changes (only while Background Sync & Alarms is on) |
| `SCHEDULE_EXACT_ALARM` | Request exact task reminder timing on Android 12+; user-granted in system Alarms & reminders settings |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE` | Keep recording alive with the screen off or another app in front |
| `FOREGROUND_SERVICE_DATA_SYNC` | PDF export, cloud sync (Google Drive, Nextcloud, Filen, Dropbox, WebDAV), and companion-related background transfer |
| `FOREGROUND_SERVICE_CONNECTED_DEVICE` | LAN/desktop companion and legacy share service |
| `POST_NOTIFICATIONS` | Foreground-service and update/sync notifications |
| `ACCESS_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `WAKE_LOCK` | Local-network discovery, transfer, and keeping transfers alive while the screen is off |
| `REQUEST_INSTALL_PACKAGES` | Hand a downloaded update APK to Android's package installer after you choose to install it |

The proprietary Onyx BOOX SDK adds manifest permissions that Polars' own code does not request or use: `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `BLUETOOTH`, `DUMP`, `SYSTEM_ALERT_WINDOW`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, and `RECEIVE_BOOT_COMPLETED`. Polars does not request runtime overlay or external-storage permissions for its own features. See **Onyx BOOX SDK** in section 6.

Polars does not request location, contacts, calendar, SMS, call logs, `CAMERA`, or `READ_MEDIA_*` permissions.

## 4. Data the Polars project receives

The Polars project receives **no personal data from the app**:

- No account or sign-in with us
- No analytics, advertising ID, tracking SDK, or crash-reporting SDK controlled by us
- No collection of notes, prompts, files, usage statistics, device identifiers, or location
- No sale, rental, or sharing of personal information
- No first-party server or relay

If you file a public issue or security report, we receive what you choose to write there (for example your GitHub username, device details, reproduction steps, or logs). Do not include note contents, API keys, vault passwords, or other secrets in a public issue; follow [SECURITY.md](SECURITY.md) for private vulnerability reporting.

## 5. Optional network features and services

Polars works offline for local note editing. The functions below contact external parties only in the circumstances described. All connections are initiated by the app directly to the named destination; no Polars server sits in the path.

| Feature | Destination / mechanism | When | Data sent or collected |
| --- | --- | --- | --- |
| App updates | GitHub Releases API and release asset HTTPS URLs | On launch when **Automatic updates** is enabled (default), or when you press **Check for updates** | Standard HTTPS request metadata (IP address, User-Agent with app version, headers); no notes or keys. Receives public release metadata (including the build versionCode when present) and APK bytes |
| Google Drive sync | Google OAuth 2.0 and Drive API v3 over HTTPS | Only after you connect Drive in Sync | OAuth tokens and account info, files in the chosen folder (or opaque vault ciphertext), sidecars, metadata, device name; Google processes under its terms. Disconnect revokes refresh token and clears local sync state; Drive files remain until deleted |
| Local-network cast | Device-local HTTP/MJPEG server bound to the phone's LAN address (port 8000 or next free port), plain HTTP, no authentication | Only after you press Start in the Cast popover | The current note page or live screen as JPEG frames, viewer count, and cast mode; any device on the same network with the link can connect. No cloud service or Polars relay; frames stay in memory |
| Nextcloud sync | Nextcloud WebDAV/OCS over HTTPS (plain HTTP only after explicit confirmation) | Only after you connect Nextcloud in Sync | Server URL, user name, app password, account user id, files in the chosen folder (or opaque vault ciphertext), sidecars, and ETag/version metadata; your Nextcloud server processes them under its operator's terms. Disconnecting clears local credentials/state; remote files remain |
| WebDAV sync | User-supplied WebDAV folder URL over HTTPS (plain HTTP only after explicit confirmation) | Only after you connect a WebDAV server in Sync | Server URL, user name, password, files in the chosen folder (or opaque vault ciphertext), sidecars, and ETag/version metadata; the server operator processes them under its own terms. Disconnecting clears local credentials/state; remote files remain |
| Filen sync | Filen HTTP API over HTTPS; optional 2FA; client-side AES-256-GCM encryption | Only after you connect Filen in Sync | Email, password/2FA at login, API key and encrypted session, encrypted file names/metadata/content, device/account metadata; Filen processes account and encrypted storage under its terms. Disconnecting clears local credentials/state; remote files remain |
| Dropbox sync | OAuth 2.0 PKCE S256 through the browser and Dropbox API v2 over HTTPS | Only after you connect Dropbox in Sync | Auth code/refresh token, account email, files in the chosen folder (or opaque vault ciphertext), sidecars, and metadata; Dropbox processes them under its terms. Disconnecting clears local credentials/state; remote files remain |
| LLM / vision features | User-selected Gemini, OpenAI, Anthropic/Claude, or custom OpenAI-compatible endpoint over HTTPS or user-configured HTTP | Only when you invoke a feature (chat, LaTeX/Markdown conversion, abstract/keywords, naming, trace tuning, approved Math Studio tool calls) | Prompts, note text/titles/metadata, selected pages/rendered images/PDFs, chat history, rolling summary, API key in the provider's auth header, model tool-call arguments and real tool results (calculation/matrix outputs, instance names/ids, Python stdout/stderr/output previews), standard request metadata. Provider processes and retains under its policy |
| Custom LLM API for handwritten maths | User-configured OpenAI-compatible endpoint over HTTPS or user-configured HTTP | Only when **Custom LLM API** is selected for handwritten math and you run Convert to math / Send to Math Studio, or press **Test** | Rendered PNG of the selected handwriting, prompt, model name, API key in the provider's auth header and standard request metadata; the provider processes and retains them under its policy. Never used by default |
| Python package manager | `pypi.org` JSON API and `files.pythonhosted.org` wheel downloads over HTTPS | Only when the user refreshes the package catalogue or installs/updates an allowlisted pure-Python package | Package names/metadata requests and wheel bytes; no note contents. Installed packages are stored under app-private `python_notes/packages/` and excluded from backup |
| Python Notebook cells | Outbound HTTPS (TCP port 443) only, to public-unicast IPv4/IPv6 addresses chosen by code in a cell; TLS verification uses Chaquopy's bundled CA bundle | Only when a cell you run makes a network request (for example `urllib.request` or an optional `requests` download/API call) | URLs, request data/headers and response/download bytes chosen by that code, sent directly to the destination (no Polars relay). Loopback, private/LAN, link-local, CGNAT, multicast, reserved, IPv6-transition/scoped addresses, plain HTTP, other ports, UDP/raw sockets, `bind`/`listen`/`accept` and `sendto`/`sendmsg` are blocked. Downloaded files enter the session sandbox and may be stored in the note snapshot under its limits |
| Handwritten-maths model download | Pinned GitHub Releases of `NeDDy3z/Sponka-Math-Models` over HTTPS | Only when you choose to download an optional model (TexTeller 3.0 default, pix2text-mfr 1.5, or PP-FormulaNet-L 1.0) | Standard HTTPS request metadata and model/tokenizer file requests (no note strokes or notes); each file is size- and SHA-256-verified before use. Upstream model licenses are Apache-2.0 (TexTeller), MIT (Pix2Text) and Apache-2.0 (PaddleOCR/PP-FormulaNet) |
| Speech-to-text model download | Pinned Hugging Face revision of `Xenova/whisper-tiny` over HTTPS | Only when you choose to download the optional Whisper Tiny model (Preferences → OCR or the download prompt) | Standard HTTPS request metadata and three model-file requests (quantized encoder/decoder ONNX and vocab; no audio, recordings, or transcript text); each file is size- and SHA-256-verified before use. The ONNX conversion is published as Apache-2.0; upstream OpenAI Whisper is MIT-licensed |
| Handwriting recognition (ML Kit) | Google ML Kit model download/management and SDK components | Only when you use or download an ML Kit handwriting language model | Handwriting strokes are recognized on-device; model downloads and Google SDK telemetry/diagnostics may contact Google (see section 6) |
| LAN / desktop companion | Direct mutual-TLS connection to a paired Linux companion on the local network or through `adb reverse` | Only after you enable Companion and pair/grant files | Only files/folders you grant, their paths/versions/edit data, and pairing/device info; no Polars relay |
| External apps / sharing | Android share, open-with, document picker, and external link handling | When you choose to share/export/open | The file/text/page you select is handed to the app you choose; that app applies its own policy |

### GitHub Releases — application updates

Polars checks `api.github.com` for the latest release of this repository and, when a newer version exists (a higher `versionName`, or the same `versionName` with a higher advertised `versionCode` for a minor refresh), downloads the `.apk` asset. The request includes normal HTTPS metadata (IP address, standard headers, and a `User-Agent` identifying `Polars-Android/<version>`). No note content, local file names, credentials, or API keys are sent. GitHub, operated by GitHub, Inc. / Microsoft Corporation, processes these requests under the GitHub Privacy Statement. Turn off **Automatic updates** in the About screen to prevent the launch-time check; manual checks only occur when you press the button. Downloaded APKs are size-capped (300 MiB) and checked for the expected package name and advertised `versionCode` before Android's package installer is invoked; see [SECURITY.md](SECURITY.md) for signing verification.

### Google Drive synchronization (optional)

**Direct-to-Drive:** This app stores notes directly in your personal Google Drive using the `drive.file` scope and does not transmit your data to any third-party servers. Google Drive/Google APIs are the sole destination for Google Drive sync traffic; Polars operates no relay or intermediary server. Other optional features described separately in this policy (such as LLM requests or model downloads) only run when you enable or invoke them.

If you connect Google Drive in the Sync screen, Polars signs in through Google OAuth 2.0 in the system browser using a loopback redirect on `127.0.0.1`, PKCE S256, and a random `state`. It requests only the `https://www.googleapis.com/auth/drive.file` scope, which lets Polars see and modify files it creates or opens through the app, under its `Polars` folder in your Drive. An existing legacy `xnotes` folder is renamed in place to `Polars` on the first sync so existing sync records stay valid.

When connected, Polars:

- Uploads the contents of the notes folder you select to your `Polars` folder in your own Google Drive, including `.pnote`/`.pcanva` files, PDFs, sidecar files (colours, pins, abstracts/keywords, templates, sync-ignore rules), and compatible attachments.
- Uploads a small cover thumbnail of a note so the note can be listed on another device before download.
- Downloads changes made by your other devices and asks how to handle conflicts or deletes.
- Sends Google your OAuth access/refresh tokens, Drive API requests, and the device name recorded with uploads so conflicts can be attributed.
- Stores the account email/display name, refresh token, sync records, page tokens, and logs in app-private no-backup storage on the device.

Ordinary files uploaded to Drive are **not** additionally end-to-end encrypted by Polars: note files outside an encrypted folder are uploaded as-is and rely on Google Drive account and transport security. In a format-2 encrypted folder, contents, sidecars, assets, and file/folder names are already encrypted on disk before upload; Google sees opaque ciphertext entries plus the plain `.xnotes-vault` marker, the vault folder name itself, and ordinary filesystem metadata such as tree shape, entry counts, sizes, timestamps, and deterministic equality of an unchanged name. Legacy format-1 vault files are encrypted but keep their old plaintext names. Use a format-2 encrypted folder or OpenPGP export for client-side confidentiality.

Polars' use of information received from Google APIs adheres to the Google API Services User Data Policy, including the Limited Use requirements. Polars uses Drive access solely to provide the user-requested file synchronization feature, does not use Google user data for advertising, and does not sell or transfer it to third parties except as necessary to provide that feature or as required by law.

Disconnecting in the Sync screen requests revocation of the refresh token, clears local account/sync state, and deletes cached Drive covers/work files, but leaves existing files in your Drive unchanged. To remove synced copies from Google Drive, delete the `Polars` folder or individual files in Google Drive; deleting local app data does not delete Drive copies. You can also revoke Polars' access from your Google Account permissions page. Google processes stored files and account data under the Google Privacy Policy and Google Drive terms.

### Other cloud synchronization: Nextcloud, Filen, Dropbox, and WebDAV (optional)

You can choose **Nextcloud**, **Filen**, **Dropbox**, or a **WebDAV** server instead of Google Drive in the Sync screen or **Preferences → Cloud service**. Each provider has its own sign-in, credentials, sync records, and logs; selecting another service leaves the other services' local credentials and remote files untouched until you disconnect them. Polars operates no relay: the app talks directly to the service or server you configure.

- **Nextcloud:** enter the server URL, user name, and an app password (create one under Nextcloud → Settings → Security → Devices & sessions). Polars calls Nextcloud WebDAV/OCS over HTTPS with HTTP Basic auth. `Accept https only` is on by default; if you explicitly turn it off and confirm the warning, the app may use plain `http://`, which exposes your credentials and notes to the network. The app password, URL, and user id are stored in `nextcloud_secure.xml` under `SecureBlob` (AES-256-GCM with an AndroidKeyStore key); sync records/logs are under `noBackupFilesDir/sync-nextcloud/`. Files live under a `Polars` folder in your Nextcloud account.
- **WebDAV:** enter the full folder URL that is the sync root, plus user name and password. It uses the same WebDAV client, HTTPS-only default, explicit HTTP warning, and `SecureBlob` storage (`webdav_secure.xml`, records under `noBackupFilesDir/sync-webdav/`). Your WebDAV server operator controls that storage and its policies.
- **Filen:** sign in with email, password, and optional two-factor code. Polars derives the login key locally (PBKDF2-SHA512 for legacy auth v2, Argon2id for auth v3 using Bouncy Castle), stores the API key/session/master keys in `filen_secure.xml` under `SecureBlob`, and keeps records/logs under `noBackupFilesDir/sync-filen/`. Polars encrypts Filen file names, metadata, and chunks locally with Filen's AES-256-GCM scheme before upload, so Filen stores encrypted payloads while still seeing account metadata, sizes, timing, and tree shape. Files live under a `Polars` folder in your Filen account.
- **Dropbox:** Polars opens Dropbox's OAuth page in the browser with OAuth 2.0 PKCE S256 and a public app key; you paste the short-lived code back, and the app exchanges it for a refresh token and account email stored in `dropbox_secure.xml` under `SecureBlob`. Records/logs are under `noBackupFilesDir/sync-dropbox/`. No Dropbox SDK is bundled. Files live under a `Polars` folder at the account root.

All providers upload the files in your chosen notes folder (including sidecars and opaque format-2 vault ciphertext), download changes made by other devices, and ask how to resolve conflicts or deletes. Nextcloud, WebDAV, and Dropbox do **not** add application-level end-to-end encryption to ordinary files outside a vault; the provider/operator and TLS protect them. Filen applies its own client-side encryption to uploads. For all providers, a format-2 encrypted folder keeps names and contents encrypted on disk before upload, subject to the same metadata leakage described below.

Unlike Google Drive, these providers have no Drive change feed, cover thumbnails, or remote revision history; they relist folders and compare content, using ETag, Dropbox `rev`, or Filen UUID to identify remote versions. Conflict prompts therefore compare/download the current remote copy rather than a historical revision. Disconnecting a provider clears only that provider's local credentials and sync state; remote files remain until you delete them in that service or server.

### Local-network cast (optional)

The **Cast** tray tool (enable it from the tab bar's **+** menu or **Preferences → Toolbar → Selection and tab bars**) starts a small HTTP/MJPEG server on the phone to show the note in front to a browser on another device on the same network.

- **What leaves the phone:** the current page rendered as a JPEG, or the live screen area outside the toolbar, plus the viewer page HTML, current viewer count, and cast mode. The browser connects directly to the phone's local address (shown in the Cast popover, for example `192.168.1.20:8000`); no Polars server or relay is involved. The server binds only the phone's LAN address and runs only while Cast is on.
- **Security:** the stream uses plain unauthenticated HTTP, so anyone on the same network who has the address can watch. Use Cast only on a trusted network, choose **Page** or **Screen** consciously, and press Stop when finished. A format-2 encrypted folder still shows its decrypted contents on the local device when viewed; cast captures the visible page/screen, so avoid casting when sensitive content should not be seen by others on the network.
- **What is kept:** the only persistent cast setting is the Page/Screen choice in `tray.json`; frames are held in memory and are not recorded or uploaded. Stopping Cast or closing/retiring the editor stops the server and clears the URL/frames. The app does not announce the cast via mDNS or any directory; you share the shown address.

### AI / LLM / vision-model features (optional)

Polars lets you save multiple named profiles for Gemini, OpenAI-compatible services, Claude, or a custom OpenAI-compatible endpoint (for example a local Ollama, LM Studio, or llama.cpp server). AI features are user-invoked; Polars contacts no LLM provider unless you run one of these features.

Depending on the feature and settings, Polars sends the selected provider:

- Your prompt and the current chat history or rolling summary
- When you press **Name with AI** in a chat, the open note's title, the chat's current name, and a bounded excerpt of recent conversation
- Note text, selected paragraph/selection, titles, keywords, abstracts, and locally retrieved note chunks (RAG)
- Rendered page images or PDFs attached to chat, conversion, or trace-tuning requests; for **LLM to Abstract**, at most four sampled representative pages (opening, middle, and final pages where available) rendered at reduced resolution and sent together in one request rather than every page of a long note
- Previously extracted page-image text/descriptions and image payloads retained in chat history according to token-saving settings
- **Math Studio tool calls when the model uses them:** tool names, arguments and approval policy outcomes; returned tool results such as calculation results, graph/field parameters, matrix results, instance names/ids, and Python stdout/stderr, tracebacks, variable summaries and rich-output previews. The model may then reference those results in its reply.
- The profile's API key in the provider's authentication header
- Standard HTTPS request metadata such as your IP address

Each Math Studio tool is governed locally by **Preferences → VLM policies** (Allow / Ask / Deny, default Ask). In Ask mode the request pauses and a mandatory app-wide dialog shows the exact action, arguments and any Python code before anything runs (including when the chat pane is hidden or the request is from a background tab); outside taps/Back cannot dismiss it, and only accepting or denying answers it. Denying returns a refusal to the model without executing it. Allow mode skips the confirmation. When a Python tool executes after approval (or Allow), the code runs locally in the app's Python runtime—not on the provider's servers—and its outputs are stored in the note/instance and may be returned to the provider as tool results. See also [Python Notebook and package downloads](#python-notebook-and-package-downloads-optional) and [SECURITY.md](SECURITY.md).

The provider receives and processes this data under its own terms and privacy policy. For hosted services this is typically Google (Gemini), Anthropic (Claude), OpenAI, or another OpenAI-compatible host; for a custom endpoint it is whoever operates that endpoint. Providers may retain prompts and attachments according to their policies. Check the provider's data controls before sending confidential, regulated, or unpublished material. Custom endpoints may be on your own network; if you configure a plain `http://` endpoint, that connection is not protected by TLS.

Locally, Polars stores the RAG index and cached extracted text/summaries in app-private SQLite (`llm_rag.db`), stores API keys in app-private SharedPreferences (`latex_ai.xml`), and stores profile definitions plus VLM tool policies in ordinary preferences under `config/`. The API keys and RAG index are not included in Android backup/device transfer or app settings exports; profile definitions/policies contain no keys and may be included in settings/Android backups. Notes inside encrypted vault folders are excluded from RAG and link indexes. Deleting a saved profile removes its stored key. Named chats and messages are held for the active app session and are not persisted to disk or uploaded to us. Chat Markdown is rendered in a scriptless WebView with file/content/network access and navigation blocked.

### Python Notebook and package downloads (optional)

The Python Notebook is an optional, on-demand local runtime bundled for `arm64-v8a`. Opening the Python pane registers a per-note/instance session and restores its sandbox files but does **not** start Python; the engine runs only when you press **Start engine** or an approved VLM/LLM Python tool runs. Notebook code executes locally in the app process under Android's app sandbox with Python-level path, process and network guards (explained with their limits in [SECURITY.md](SECURITY.md)). Polars does not proxy or send notebook code or outputs anywhere by itself; data can leave the device only if you include it in an LLM request/approved tool run, sync/export the note, or run a cell that makes its own outbound request (limited to public HTTPS port 443 as described below).

- **In notes:** cells, code, cached outputs, variable summaries and sandbox files are serialized in the note's `math_studio` snapshot (or a Math Studio instance's `math_json`). They therefore stay with the note if you copy/export/share it or sync that folder. Notes inside an encrypted folder have that snapshot encrypted with the note.
- **In app storage:** working sandbox copies, engine config/cache and installed pure-Python packages live under `filesDir/python_notes/`, excluded from Android backup/device transfer and settings backups.
- **Lean 4 studio (optional remote bridge):** the floating Lean studio runs locally and only opens an outbound WebSocket connection when the user enters and connects a Lean 4 LSP bridge URL (`wss://` or loopback `ws://localhost`). The connection carries the current `.lean` document text and cursor/command requests needed for goals and diagnostics to that configured server, only while the studio window is open and not minimized; `wss://` TLS hostname verification is enforced. No Lean data is sent anywhere unless the user configures and connects such a server. Lean project sources and toolchain metadata are stored in the note's `lean_projects` manifest and inherit note export/import/sync/encryption rules.
- **Package catalogue:** the **Packages** screen fetches metadata from `https://pypi.org/pypi/.../json` and, when you install or update an allowlisted package, downloads its `py3-none-any` wheel over HTTPS from `pypi.org`/`files.pythonhosted.org`. Requests reveal standard HTTPS metadata (IP, headers, requested package/version); no note content is sent. Wheels are verified against the SHA-256 digest in PyPI metadata and checked for size, file count, path traversal, native extensions and archive limits before transactional installation. Installed packages can be uninstalled in the app or removed by clearing app data/uninstalling; bundled NumPy/SciPy/SymPy/Matplotlib/Pillow/Polars/Manim/Manim Physics/Qiskit/Qiskit Aer remain read-only.
- **Outbound network from cells:** if a cell calls `urllib`, `http.client`, an installed `requests`/`httpx`, or raw sockets, the kernel network guard permits only outbound TLS on TCP port 443 to public-unicast IPv4/IPv6 addresses, using certificate verification against Chaquopy's bundled CA bundle (`SSL_CERT_FILE`/`REQUESTS_CA_BUNDLE`); Python SSL client contexts that disable certificate/hostname verification are rejected. Hostnames are resolved through the guarded `socket.create_connection` path; direct hostname sockets, loopback/private/LAN/CGNAT/link-local/multicast/reserved/site-local/IPv6-transition addresses, plain HTTP, other ports, UDP/raw/datagram sockets, `bind`/`listen`/`accept`, `sendto`/`sendmsg` and external `AF_UNIX` connects are blocked with `PermissionError`. Request metadata and any payload the cell sends or downloads are visible to the destination server; downloaded files are written only to the session sandbox and may subsequently be saved inside the note snapshot under the existing scan limits (32 files, 8 MiB per scanned file, 32 MiB total). No Polars server or relay is involved.
- **Third-party code:** allowlisted packages are third-party software, and executable Python code—including code proposed by an LLM—can read or perform actions permitted to the app unless restricted by the path guard. Only approve/run code you trust and keep VLM Python tools on Ask or Deny when you do not want the model to execute code.

### Handwritten-maths models and custom LLM API

**On-device models (default path).** Polars offers three optional formula-recognition models in **Preferences → OCR**: **TexTeller 3.0** (the default), **pix2text-mfr 1.5**, and **PP-FormulaNet-L 1.0**. Each is downloaded only when you choose that model and press Download; Polars does not fetch any model automatically.

- **Source and transport:** the converted ONNX weights and tokenizers are fetched directly from pinned GitHub Releases in `NeDDy3z/Sponka-Math-Models` (`texteller-v3.0`, `pix2text-mfr-v1.5`, `pp-formulanet-l-v1.0`) over HTTPS. GitHub receives normal HTTPS request metadata such as your IP address and requests for the listed model/tokenizer files; Polars sends no note strokes or note content during a model download. GitHub processes those requests under the GitHub Privacy Statement. The upstream model projects are TexTeller (Apache-2.0), Pix2Text/pix2text-mfr (MIT), and PaddleOCR/PP-FormulaNet (Apache-2.0); their websites are not contacted at runtime.
- **Verification and local inference:** every file has a pinned byte size and SHA-256 digest and is checked before use; HTTP Range resume reuses partial downloads. Once installed under app-private `addons/math-ocr/models/<id>/`, inference runs entirely on-device with ONNX Runtime and works offline. Model files are excluded from Android backup/device transfer and settings backups.
- **Your control and fallback:** switching models does not download anything; press Download for the selected model. Delete any downloaded model in Preferences to reclaim storage. If the selected model is not installed, Convert to math falls back to the built-in structural recognizer (basic formulas). ONNX Runtime itself has independent telemetry behavior described in section 6.

**Custom LLM API (optional, sends handwriting off-device).** Instead of an on-device model, you can select **Custom LLM API** and configure an OpenAI-compatible base URL, model, optional prompt, and API key (most self-hosted servers need no key). This option is off by default.

- **What is sent and when:** only when Custom LLM API is selected and you invoke **Convert to math**, **Send to Math Studio** on handwriting, or press **Test**, Polars renders the selected strokes to a PNG image and sends that image, your prompt (or the default LaTeX transcription prompt), the model name, and the API key in the provider's authentication header directly to the endpoint you configured. Standard HTTPS request metadata (such as your IP address) is also sent. The provider/operator processes and may retain the handwriting image, prompt, and metadata under its own privacy policy; Polars operates no relay and receives none of it. Do not use this option for handwriting you do not want to share with that provider.
- **Transport warning:** custom endpoints may be local or remote. A plain `http://` address outside your local network is unencrypted; the app shows a warning. HTTPS is recommended.
- **Key storage and backups:** the API key is stored in app-private SharedPreferences `math_llm_secure.xml` encrypted with AES-256-GCM under a non-exportable AndroidKeyStore key (`SecureBlob`). It is excluded from Android backup/device transfer and settings-backup ZIPs. The URL, model name, and optional prompt are ordinary app preferences under `config/` and may travel in settings/Android backups. Clear the key field or clear app data to remove the key; switching back to an on-device model stops Custom LLM API requests.

### Tasks, Google Calendar sync, reminders and task backups

Task titles, Markdown bodies, tags, priorities, colours, due dates and note links are stored locally in an app-private Room database (`databases/tasks.db`) and, for file-level TODOs, in the note's hidden folder metadata sidecar (encrypted when the folder is encrypted). Tasks linked to notes in encrypted folders are encrypted at rest in the database with an AndroidKeyStore AES key, hidden from the global dashboard/LLM queries while the folder is locked, and their metadata updates are queued encrypted and applied on unlock.

**Google Calendar sync is opt-in and off by default.** When you enable it in Preferences → Device → Tasks & Calendar and connect with OAuth 2.0, Polars uses your own Google Cloud Desktop client credentials (`calendar.client.id/secret`, or the Drive client if Calendar API is enabled) and requests only `https://www.googleapis.com/auth/calendar.events`. It sends the title, description, start/end times and extended property (`xnotes_task_id`) of calendar-compatible tasks (one event per actionable task/checkbox) to `https://www.googleapis.com/calendar/v3/calendars/primary/events`, and reads incremental changes with a `syncToken`. Rich local-only tasks are never sent. OAuth tokens are kept in AndroidKeyStore-backed `SecureBlob` (`calendar_secure`); disconnecting deletes them. Google receives normal HTTPS metadata such as your IP address and processes calendar data under Google's Privacy Policy; Polars operates no relay. Conflict resolution is strictly **Google wins**. Locked/encrypted note tasks remain encrypted locally and are not sent unless the task itself is marked calendar-compatible.

**Background reminders** are off unless **Background Sync & Alarms** is enabled. While on, Polars schedules exact device alarms (`AlarmManager`) for due tasks and periodic WorkManager sync, and re-arms alarms after reboot/time changes; turning it off cancels all scheduled work. Reminder notifications contain the task title and due/linked-note info on your device and use a custom notification sound only if you choose one; notifications are requested through the Android 13+ permission.

**Task backups:** **Preferences → Device → Export Tasks** writes JSON or a password-encrypted archive (`POLARS-TASKS-ENC-v1`, PBKDF2-HMAC-SHA256 120,000 iterations with AES-256-GCM) to a file you choose; **Import Tasks** reads JSON or decrypts the archive locally and merges conflict-safely by newest `updated_at`, keeping local-only tasks. Tasks are also included in the settings backup ZIP (`tasks.json`) and restored with Preferences import; the task database itself follows the same Android Auto Backup/device-transfer exclusion as the other local databases (see the backup allowlist in `res/xml/backup_rules.xml`), so tasks move between devices through settings/task backups. Tasks linked to a locked encrypted folder are omitted from exports while locked (unlock the folder first to include them) and are never written as plaintext fields.

**IMPORTANT:** Delete tasks or use **Reset everything** to remove local task data; disconnecting Google Calendar stops future sync but does not delete events already created in your Google Calendar (delete them in Google Calendar).

### On-device speech to text (dictation and audio transcripts)

Polars offers optional speech-to-text powered by **Whisper Tiny** running fully on-device with the bundled ONNX Runtime. It is used for dictation into text fields (canvas/note Markdown flow, text boxes/labels, and the LLM chat prompt) and for transcribing recordings or attached audio files. The model is not bundled and is never downloaded automatically.

- **Source and transport:** the quantized encoder (`encoder_model_quantized.onnx`, 10,124,910 bytes), merged decoder (`decoder_model_merged_quantized.onnx`, 30,727,765 bytes) and `vocab.json` (1,036,584 bytes) are fetched directly from the pinned Hugging Face revision `5332fcc35e32a33b86612b9a57a89be7906102b1` of `Xenova/whisper-tiny` over HTTPS. Hugging Face receives normal HTTPS request metadata such as your IP address and requests for those files; Polars sends no audio, recordings, transcript text, notes, or credentials during a model download. Hugging Face processes those requests under its privacy statement. The ONNX conversion card declares Apache-2.0; upstream OpenAI Whisper is MIT-licensed.
- **Verification and local inference:** every file has a pinned byte size and SHA-256 digest and is verified before use; HTTP Range resume reuses partial downloads. Installed files live under app-private `addons/speech/whisper-tiny/` (excluded from Android backup/device transfer and settings backups). All decoding, resampling, log-mel feature extraction, encoder/decoder inference, text decoding, chunking of long recordings, and Markdown placement happen locally on the device; inference works offline once the model is installed. Audio and transcript text are never sent to Hugging Face, OpenAI, the Polars project, or any other party by this feature.
- **Temporary dictation audio:** while you dictate, the microphone is captured as 16 kHz mono PCM in one private temporary file under `cache/dictation/`. It exists only until local conversion finishes and is deleted immediately; cancelling, a failure, or the app stopping also deletes it, and leftovers from a killed process are removed at next start. Dictation inserts plain text into the active field.
- **Existing recordings and transcripts:** the original **Record audio** recording or attached audio file is decoded on the fly during transcription and is never modified, truncated, or deleted; recordings remain stored in the note with their original playback and ink-sync data. A transcript is shown in a floating Markdown pane with Copy and Place-as-Markdown actions and is saved on the audio item in the note manifest so it opens without re-transcribing; the session also keeps a small in-memory cache. Placing one in the canvas additionally saves it as ordinary page/canvas content. Both follow that note's storage, sync, encryption, and backup rules; **Transcribe again** replaces the stored transcript from the preserved audio at any time. The bundled ONNX Runtime telemetry caveat in section 6 still applies to the local inference runtime.
- **Your control:** download or delete the model in **Preferences → OCR → Speech to text** (or the download prompt shown when the model is missing). Deleting the model reclaims about 42 MB and does not affect notes, recordings, or already placed transcript text; dictating and transcribing become unavailable until you download it again.

### Optional Google ML Kit Digital Ink Recognition

Polars uses Google ML Kit Digital Ink Recognition for the optional handwriting-to-text feature. The ML Kit libraries are bundled in the APK, and the ML Kit initializer may run at app startup. A language-specific recognition model is downloaded on demand the first time you use a language, or when you press Download in Preferences.

- **Handwriting processing:** selected strokes are passed to the ML Kit recognizer on-device. Polars itself does not send those strokes to Google or to the Polars project for recognition.
- **Network/Google processing:** model downloads, component checks, and Google SDK telemetry or diagnostics may contact Google. ML Kit and its bundled Google libraries may process technical information such as app/device details, usage/diagnostic events, and network metadata under Google's terms.
- **Third-party terms:** Google APIs Terms of Service, Google ML Kit Terms of Service, and Google Privacy Policy apply. Polars does not receive or control Google's telemetry.
- **Your control:** recognition runs only when you invoke handwriting conversion or download a model. Downloaded models can be deleted in Preferences. You can avoid the feature and still use the rest of Polars.

### Proprietary Onyx BOOX SDK

Polars bundles three unmodified proprietary Android libraries from Onyx International Inc. (`onyxsdk-base`, `onyxsdk-device`, and `onyxsdk-pen`) to support low-latency stylus input on Onyx BOOX e-ink devices. They are closed source and remain Onyx's property; use is subject to Onyx's SDK terms and privacy policy.

- **On BOOX hardware:** Polars detects a BOOX device and uses the SDK's pen-input helper (`TouchHelper`, `RawInputCallback`, and related pen classes) to read Wacom digitizer stylus coordinates, pressure, eraser state, and timestamps, and to control the A2 e-ink waveform for live ink preview. Polars code does not intentionally send note content to Onyx.
- **On non-BOOX hardware:** Polars disables the Onyx pen path and does not invoke the pen helper; ordinary Android stylus input is used. The libraries remain in the APK.
- **SDK contents and permissions:** because the SDK is proprietary and bundled unmodified, we cannot independently audit all of its behavior. Its manifest adds permissions to the merged APK (for example Wi-Fi/Bluetooth state, `DUMP`, `SYSTEM_ALERT_WINDOW`, external storage, and boot-related permissions), and its bytecode contains BOOX account/cloud/device-ID API references and network strings. Polars' own code does not request runtime external-storage/overlay permissions or call the SDK's BOOX account, cloud, device-ID, or server API classes. The SDK could contain logging or network functionality outside our control. Onyx's terms and privacy policy govern that SDK.
- **Your choice:** users who require a build free of proprietary or unauditable SDK code should not use a build containing the Onyx BOOX pen integration (current releases include it) or should use a build that excludes those AARs. Polars labels the SDK as proprietary in its in-app Open Source Licenses screen.

### LAN and desktop companion synchronization (optional)

Polars can pair directly with a Linux desktop companion over mutual TLS on the local network, or over USB using `adb reverse`. This is a direct device-to-device connection; the Polars project operates no relay or cloud service for it.

- **Data sent to the paired desktop:** only files you explicitly grant to that companion, together with their paths, sizes, versions, page/ink/text/table/image/audio/markup data, viewport/live-editing events, and the device nickname/certificate fingerprint used for pairing. Files inside an encrypted vault remain encrypted on disk; if you grant a vault folder, its entries and marker travel as opaque ciphertext files/folders and are not decrypted for companion editing.
- **Data stored locally for pairing:** companion name, address/port, certificate fingerprints, per-file grants, and sync versions/journals in app-private storage, excluded from Android backup. Forgetting a companion removes its pin, grants, and remembered address.
- **Security:** locally generated TLS certificates and pairing codes authenticate the two devices. The desktop companion is separate software not operated by the Polars project; its storage, logs, and privacy practices are controlled by whoever installed or supplied it.
- **Legacy HTTP sharing core:** the repository contains a dormant TLS-only local HTTP sharing service and protocol for explicit per-file policy sharing. It is not exposed through a user-facing switch in the current UI. If enabled in a future build or by custom tooling, it serves only files selected in the policy screen and uses the same locally generated TLS identity and bearer-token authentication.

If you use a third-party folder-sync tool such as Syncthing, Resilio, a NAS client, or a cloud-sync provider on the same folder, that tool reads and transmits your notes under its own privacy policy and settings. In format-2 encrypted folders such tools copy only the marker, opaque encrypted file/folder names, and ciphertext contents; they can still observe the chosen vault folder name, tree structure, entry counts, sizes, timestamps, and unchanged-name equality. Legacy format-1 vaults expose their old plaintext names to those tools. Polars detects Syncthing's `.stfolder` marker and warns because two sync systems operating on one folder can conflict. Polars does not control or receive data from those tools.

### OpenPGP export and import

OpenPGP key generation, encryption, signing, decryption, and verification run locally with Bouncy Castle. Polars operates no keyserver and does not transmit keys or encrypted notes to us. Exported public/private keys and `.pgp` files leave the device only through the Android file picker, share intent, or sync features you explicitly use. Private keys are stored passphrase-wrapped in app-private storage, excluded from Android backup/device transfer, and can be deleted in the app.

### Sharing, importing, readers, and external apps

When you share a note/page, export a file, open a link, use **Translate/Search** on selected text, or send an encrypted/PDF/Samsung Notes file to another app, Android's share/open-with flow hands the selected data to the app you choose. That recipient processes the data under its own privacy policy. Polars' read-only reader renders supported local documents in a scriptless Android WebView with file access and network loads disabled; clicking an external link or wiki link hands it to the chosen handler. Chat Markdown is also rendered in a scriptless WebView that blocks navigation.

The in-app **Open Source Licenses** screen is local and displays bundled notices and licence texts; it does not require a network request.

## 6. Bundled third-party components with telemetry or unauditable behavior

Polars itself has no first-party telemetry. The following third-party components are nevertheless part of the current APK and have their own behavior. This section is intentionally specific so the policy does not overstate what the APK does.

### Microsoft ONNX Runtime for Android

The locally running handwritten-maths and speech-to-text inference paths bundle **ONNX Runtime for Android 1.30.0** from Microsoft. ONNX Runtime is open source under MIT, but its Android package still includes a Microsoft telemetry initializer (`ai.onnxruntime.TelemetryInitializer`) and Android telemetry client (`ai.onnxruntime.telemetry.*`); the initializer is declared as a ContentProvider in the merged manifest. Polars calls `OrtEnvironment.setTelemetry(false)` during app startup (`XnotesApp.onCreate`) and before loading the speech model, which opts the runtime out of telemetry. The initializer/provider and native runtime remain bundled, so Polars cannot guarantee that no library-internal diagnostic or crash path ever contacts Microsoft in every failure mode; the opt-out call is best-effort rather than removal of the component.

Based on the bundled library code and manifest, ONNX Runtime telemetry (if not disabled or in an unpatched build) can collect information such as the app package name and version, device manufacturer/model and Android/OS version, locale and time zone, network/battery/power status, device class, and Android ID, and can transmit it to Microsoft's telemetry endpoint. Neither handwritten-maths recognition nor speech recognition sends your strokes, audio, transcripts, or note content to Microsoft through Polars' inference code; inference itself is local. ONNX Runtime's behavior is controlled by Microsoft, not the Polars project, and is governed by the Microsoft Privacy Statement and ONNX Runtime terms. If you require a build without this component, use a build that excludes or patches ONNX Runtime.

### Google ML Kit Digital Ink Recognition and Google data-transport libraries

The bundled ML Kit Digital Ink Recognition dependency brings Google ML Kit common libraries, Firebase components, and Google data-transport (`com.google.android.datatransport.*`) components. These register initialization providers/services in the merged manifest and may send diagnostics/telemetry or model requests to Google. On-device recognition receives your strokes locally; Polars code does not send strokes to Google for remote recognition. Google processes any diagnostic/model data under its own terms and privacy policy, described in the ML Kit section above.

### Onyx BOOX SDK

The proprietary Onyx libraries described above are closed source and unmodified. Because they cannot be independently audited, their permission footprint and any internal logging/network behavior are a known trust boundary. Polars code only invokes their pen-input helper on detected BOOX hardware, but the libraries and permissions are present in every APK containing them.

### Local-only libraries

Bouncy Castle (vault and OpenPGP cryptography), PDFium (PDF rendering), PDFBox-Android (PDF operations), tree-sitter grammars, CommonMark/LaTeX renderers, AndroidX libraries, and the bundled fonts/data libraries perform their work locally in the app. Polars does not configure them to send note data to a server. This list describes Polars' use; third-party libraries and the Android platform may still have their own behaviors and terms.

## 7. Encryption, security, and your responsibilities

Detailed architecture, threat boundaries, signing rules, and security practices are in [SECURITY.md](SECURITY.md). In brief:

- **Encrypted folders:** current releases create format-2 folders where contents are sealed with AES-256-GCM and file/folder names are encrypted with deterministic AES-256-GCM-SIV. The password is stretched with Argon2id and wraps a random 256-bit data key. The data key exists in process memory only while unlocked and is zeroed on lock. Plaintext working copies in `vaultwork/` are overwritten with zeros and deleted on lock/close on a best-effort basis, and are excluded from backups. There is no password recovery: losing the password makes the folder unrecoverable. Legacy format-1 vaults remain readable but expose original plaintext filenames to anyone who can list the folder.
- **Format-2 metadata leakage:** the vault folder name, tree shape, entry counts, sizes, timestamps, the `.xnotes-vault` marker, and equality of an unchanged name remain observable to storage and sync providers; logical names and plaintext contents do not.
- **OpenPGP:** Ed25519 signing plus Curve25519/X25519 encryption, AES-256 with integrity protection, and SHA-512 signatures. No keyserver or automatic key lookup.
- **Google Drive and other cloud providers:** ordinary files uploaded to Google Drive, Nextcloud, WebDAV, or Dropbox are not end-to-end encrypted by Polars; Filen applies its own client-side encryption to uploads. Use a format-2 encrypted folder or OpenPGP if the provider account, server, or transport is not within your trust boundary. Plain `http://` for self-hosted Nextcloud/WebDAV (only after explicit confirmation) is unencrypted and exposes credentials and content to the network.
- **Your device:** app-private storage and backup exclusions rely on Android's app sandbox, device lock, file-based encryption, and your OS backup settings. A rooted, compromised, or unlocked-without-screen-lock device can expose app data. Screenshots, screen recording, clipboard, and shared intents can expose content you display or share; Polars does not block OS screenshots or clipboard access.
- **Custom endpoints, Cast, and third-party SDKs:** a custom LLM endpoint configured with `http://` is unencrypted. Cast streams the visible page/screen as unauthenticated plain HTTP on the local network; use it only when everyone who can reach that network may see the content. Python Notebook code and approved model-proposed Python run locally in-process with the app's Android sandbox plus Python path, process and network guards, not a separate OS jail or firewall; a cell can send any data it can access to a public HTTPS host it chooses, so review code in the Ask dialog and only run trusted notebooks/model code. Bundled third-party SDKs (ONNX Runtime, ML Kit, Onyx) operate under their own terms and may have independent telemetry as described in section 6.

## 8. Retention, deletion, and your choices

- **Notes and local data:** remain on your device until you delete them in the app, delete the files/folder, clear app storage, or uninstall Polars. Trash retains deleted items according to the configured retention policy. Uninstalling may not delete notes in a user-selected SAF folder.
- **Encrypted vault data:** deleting a vault folder deletes its encrypted files and obscured entries; losing the vault password makes the data unrecoverable because Polars does not store the password or hold a recovery key. Locking zeroes the in-memory key and private working files. Format-2 vaults encrypt contents and names; legacy format-1 vaults remain readable with encrypted contents and original plaintext names.
- **Google Drive:** disconnect in Sync to request token revocation and stop local syncing; delete the `Polars` folder/files in Google Drive to remove remote copies; revoke account access in Google Account settings. Drive backups/version history are governed by Google's retention.
- **Nextcloud, WebDAV, Filen, and Dropbox:** disconnect in Sync/Preferences to clear that provider's local credentials and sync state and stop syncing; delete the `Polars` folder/files (or the configured WebDAV folder) in the service or server to remove remote copies. The service operator's own retention/version policies apply. For Filen, deleting the local app data does not delete account data or the encryption keys held only in the app; remove remote files in Filen before uninstalling if you want them gone.
- **Companion sync:** forget a companion to remove its pin, address, and grants locally; the desktop companion manages its own copies and data.
- **Cast:** press Stop in the Cast popover, remove the Cast tray tool, or close/retire the editor to stop the local server and clear in-memory frames; `tray.json` keeps only the Page/Screen mode.
- **LLM profiles, keys, and tool policies:** delete a profile in Preferences to remove its saved API key; clear the custom handwritten-math API key field to remove that key; deleting app data removes all local profiles/keys/policies. Requests already sent to a provider are governed by that provider's retention controls.
- **Python Notebook and packages:** delete cells or a note to remove serialized notebook snapshots/sandbox files from that note; uninstall packages in the Packages screen or clear app data to remove `filesDir/python_notes/` (engine caches, installed package files and working sandbox copies). Clearing app data does not remove copies already exported or synced as part of a note.
- **Downloaded models:** delete ML Kit handwriting models, any downloaded handwritten-maths model (TexTeller 3.0, pix2text-mfr 1.5, PP-FormulaNet-L 1.0), or the optional Whisper Tiny speech model in Preferences to reclaim local storage; ONNX Runtime/ML Kit SDK behavior remains governed by their own terms.
- **Dictation and transcripts:** temporary dictation audio under `cache/dictation/` is deleted immediately after local conversion, cancellation, failure, or app stop. Recording transcripts saved on audio items remain part of the note until you transcribe again or delete the audio/content; transcripts placed in the canvas remain ordinary note content until deleted. Preserved recordings and attached audio are unaffected by transcription.
- **Android backup:** the allowlist means only settings/imported assets/panel placement can be copied; disable Android backup or device transfer in system settings to prevent even that, or clear app data/uninstall to remove app-private state. Backup providers retain their own copies according to their policies.
- **Polars project:** we hold no app data to delete. If you contacted us through GitHub, manage or request deletion of your issue/comment through GitHub or the project issue tracker.

## 9. Third-party privacy references

The following parties may process data when you use the corresponding optional feature or bundled component. Their policies are not controlled by the Polars project; names are listed without external hyperlinks for a self-contained document:

- **GitHub / Microsoft:** GitHub Privacy Statement — update checks, APK downloads, and optional handwritten-maths model downloads from pinned `Sponka-Math-Models` GitHub Releases
- **Hugging Face:** Hugging Face Privacy Policy — optional Whisper Tiny speech-model downloads from a pinned `Xenova/whisper-tiny` revision (no audio or transcript content sent)
- **Google Drive / Google APIs:** Google Privacy Policy, Google API Services User Data Policy (including Limited Use requirements), Google Drive terms — optional Drive sync
- **Your Nextcloud or WebDAV server operator:** that operator's own privacy policy and terms — optional Nextcloud/WebDAV sync
- **Filen:** Filen Privacy Policy and terms — optional Filen sync
- **Dropbox:** Dropbox Privacy Policy and terms — optional Dropbox sync
- **Google ML Kit / Google data transport:** Google APIs Terms of Service, Google ML Kit Terms of Service, Google Privacy Policy — optional handwriting recognition and model downloads
- **Microsoft ONNX Runtime:** Microsoft Privacy Statement and ONNX Runtime terms — bundled optional local inference runtime telemetry
- **Model authors and upstream projects:** TexTeller (Apache-2.0), Pix2Text (MIT), PaddleOCR/PP-FormulaNet (Apache-2.0), and OpenAI Whisper / Xenova ONNX conversion (MIT upstream; conversion published as Apache-2.0) do not receive app audio, strokes, notes, or transcripts during model downloads or local inference; GitHub and Hugging Face host the model assets used by the app
- **PyPI / Python Software Foundation and its download CDN:** PyPI Privacy Policy and package-hosting terms — optional package catalogue refresh and wheel downloads
- **Your selected LLM provider:** that provider's privacy policy and data-processing terms — optional AI/LLM/vision requests and tool-call loops
- **Onyx International:** Onyx BOOX SDK terms and privacy policy — proprietary BOOX pen SDK
- **Your desktop companion, Android backup provider, Syncthing/other folder-sync tool, or receiving app:** that operator's own policy and configuration

Third-party services may process data in their own countries and under their own retention rules. Polars does not receive that data.

## 10. Changes to this policy

We may update this policy as Polars adds, removes, or changes features and third-party components. The updated version will be published in the repository's privacy document with a new **Last updated** date. Continuing to use a feature after an update means the current policy applies to that use.

## 11. Contact

Questions or privacy requests about Polars can be raised through the Polars project's issue tracker. Do not include confidential note contents, vault passwords, API keys, or other secrets in a public issue. For security vulnerabilities, use the private reporting process in [SECURITY.md](SECURITY.md).
