# Security Policy

- **Applies to:** Polars for Android (`com.notes`), version 1.0.04 and later releases until replaced
- **Last updated:** 29 December 2026
- **Official distribution:** GitHub Releases of `ResendeGHF/polars-notes` only
- **Related policy:** [PRIVACY.md](PRIVACY.md) describes optional services, third-party components, and data handling in detail

Polars is a local-first Android note-taking, handwriting, PDF, mathematics, and study application. This document explains its security architecture and threat boundaries, how to report vulnerabilities, and the engineering, backup, secret-handling, release, and code-signing rules the project follows.

## Summary

- [1. Reporting a vulnerability](#1-reporting-a-vulnerability)
- [2. Supported versions and release authenticity](#2-supported-versions-and-release-authenticity)
- [3. Threat model and security architecture](#3-threat-model-and-security-architecture)
  - [3.1 Local-first data model](#31-local-first-data-model)
  - [3.2 Android platform hardening](#32-android-platform-hardening)
  - [3.3 Secret storage and Android backup](#33-secret-storage-and-android-backup)
  - [3.4 Encrypted folders (vault)](#34-encrypted-folders-vault)
  - [3.5 OpenPGP transfer](#35-openpgp-transfer)
  - [3.6 Optional network services and third-party telemetry](#36-optional-network-services-and-third-party-telemetry)
  - [3.7 Cloud sync providers and credentials](#37-cloud-sync-providers-and-credentials)
  - [3.8 Python execution, package management, and model-invoked tools](#38-python-execution-package-management-and-model-invoked-tools)
- [4. Security practices and engineering rules](#4-security-practices-and-engineering-rules)
  - [4.1 Cryptography and secret handling](#41-cryptography-and-secret-handling)
  - [4.2 Input handling and app boundaries](#42-input-handling-and-app-boundaries)
  - [4.3 Dependencies and supply chain](#43-dependencies-and-supply-chain)
- [5. Code signing and release policy](#5-code-signing-and-release-policy)
  - [5.1 Official distribution and release workflow](#51-official-distribution-and-release-workflow)
  - [5.2 Repository secrets](#52-repository-secrets)
  - [5.3 Release signing key rules](#53-release-signing-key-rules)
  - [5.4 Certificate fingerprint and verification](#54-certificate-fingerprint-and-verification)
- [6. Known limitations and user guidance](#6-known-limitations-and-user-guidance)
- [7. Contributor security checklist](#7-contributor-security-checklist)
- [8. Policy changes](#8-policy-changes)

## 1. Reporting a vulnerability

Please report security vulnerabilities **privately** so users have time to update before details are public.

1. Prefer GitHub's private vulnerability reporting / Security Advisories: open the repository's **Security** tab and choose **Report a vulnerability**. This creates a private discussion visible only to maintainers and invited collaborators.
2. If private reporting is unavailable, open a minimal issue saying that you have a security report and need a private channel. Do not include exploit details, proof-of-concept code, or sensitive data in a public issue.
3. Include enough to reproduce and assess the issue: affected app version/commit, Android version and device if relevant, attack scenario or threat model, steps or proof of concept, impact, and any suggested fix. Use test notes and test accounts, never real personal notes or real credentials.
4. Never send vault passwords, LLM API keys, OAuth refresh/access tokens, signing-keystore files, `keystore.properties`, `drive-credentials.properties`, or other secrets. Redact logcat output and screenshots.

The project is maintained on a best-effort basis. There is no bug bounty or guaranteed response deadline. We aim to acknowledge valid reports, investigate privately, prepare a fix, and coordinate disclosure through a GitHub Security Advisory. Please allow reasonable time for a release before publishing details. Credit can be given publicly unless you prefer to remain anonymous.

## 2. Supported versions and release authenticity

- Only the **latest official GitHub Release** is supported with security fixes. Older versions, debug builds (`com.notes.debug`, `-debug`), unsigned local release builds, and builds from third parties are unsupported and may not receive fixes.
- Official releases are built by the GitHub Actions release workflow from a tagged commit whose version matches `app/build.gradle.kts`; minor `versionCode`-only refreshes may replace the APK asset and build metadata of the existing `v<versionName>` release from the mainline branch without moving the tag. Every published binary is signed with the official release key. See section 5.
- The in-app updater downloads APK assets from the repository's GitHub Releases, validates the package name, and hands the file to Android's package installer. Android enforces update signature continuity. For stronger independent verification, compare the APK's signer certificate fingerprint with the value published in this document and with the release notes (section 5.4).
- If you obtained Polars from anywhere other than the official GitHub Releases page, verify the signer certificate before installing or updating. Do not trust repackaged builds.

## 3. Threat model and security architecture

### 3.1 Local-first data model

Polars has no first-party backend, no accounts, no Polars-operated cloud sync service, no analytics/telemetry service, and no Polars-operated relay. Its trust boundaries are:

| Boundary | What lives there | Security responsibility |
| --- | --- | --- |
| User-chosen SAF folder | `.pnote`, `.pcanva`, PDFs, media, and `.xnote/` sidecars | Chosen by the user; Android/SAF provider controls storage. Polars reads/writes only granted trees. Optional cloud sync (Google Drive, Nextcloud, Filen, Dropbox, or WebDAV), companion sync, or third-party folder-sync tools act on this folder only when the user enables them |
| App-owned internal notes | `getExternalFilesDir(null)/Notes`, exposed to the in-app explorer through `AppStorageDocumentsProvider` | App-specific external storage, removed on uninstall; not backup-allowlisted; still accessible to the user/root via the filesystem |
| App-private storage | Settings, caches, working files, keys, databases, sync bookkeeping, Python engine/package/sandbox working state (`python_notes/`) | Android app sandbox and file-based encryption; sensitive categories excluded from Android backup/device transfer by allowlist |
| Optional network peers | GitHub (updates and pinned `Sponka-Math-Models` model assets), Hugging Face (pinned `Xenova/whisper-tiny` speech-model assets), Google Drive/OAuth, Google Calendar API (opt-in task sync, `calendar.events` scope), Nextcloud/WebDAV servers, Filen, Dropbox, PyPI/CDN for allowlisted Python packages, public HTTPS hosts explicitly contacted by Python Notebook cells, LAN browsers watching Cast, chosen LLM provider including a custom handwritten-math LLM endpoint, ML Kit model services, paired desktop companion | User enables/invokes each feature; notebook cells contact only hosts named by code they run. TLS and, where applicable, OAuth PKCE, app-password/Basic auth, or certificate pinning protect transport; Python Notebook cells are restricted to public HTTPS TCP 443; plain HTTP is HTTPS-only-off with explicit confirmation and warning elsewhere. Third-party peers control their own logs/data |

There is no implicit Polars cloud copy of app data. The Polars project receives no app data. Some bundled third-party SDKs have independent network/telemetry behavior described in section 3.6 and [PRIVACY.md](PRIVACY.md); that behavior is not Polars-operated telemetry.

### 3.2 Android platform hardening

- **Exported components:** `MainActivity` is the launcher activity and accepts narrow `VIEW`/`SEND` filters for PDF, Markdown, and `.sdocx` import plus the `xnotes-sync://signed-in` OAuth return. `AppStorageDocumentsProvider` is exported because Android requires it for the app-owned notes provider, is protected by `android.permission.MANAGE_DOCUMENTS`, and intentionally has no `DOCUMENTS_PROVIDER` intent filter so it stays out of the system picker. `FileProvider` is non-exported with temporary URI grants limited to `cache/` subdirectories (share, clipboard, camera, scan, updates). `RecordingService`, `PdfExportService`, `SyncService`, `ShareService`, and `CompanionService` are all `exported="false"`.
- **Permissions:** the app manifest requests only the permissions listed in [PRIVACY.md](PRIVACY.md): Internet, microphone/recording foreground services, sync/connected-device foreground services, notifications, network/multicast/wake-lock for LAN features, and `REQUEST_INSTALL_PACKAGES` for user-approved updates. `RECORD_AUDIO` is requested only when the user starts a class recording or active dictation; dictation captures to a single private temporary PCM file that is deleted immediately after local conversion/cancellation/failure. It does not request camera, location, contacts, calendar, SMS, call logs, or media-library permissions. The proprietary Onyx SDK adds its own manifest permissions; see section 3.6.
- **WebViews:** reader, LLM-chat, and transcript Markdown WebViews disable JavaScript, file access, content access, and network loads; they render local HTML only via `loadDataWithBaseURL(null, ...)`. External links are handed off instead of loaded in-app. The reader WebView blocks non-`about:blank#` navigation; chat and transcript Markdown block all navigation. `ReaderPrint` uses the same script/file/network-disabled WebView settings.
- **File sharing and import:** sharing goes through `FileProvider` temporary grants or Android's share/open-with flow. Imports use the system picker or explicit share intents, with bounded reads and temporary files. Settings-backup ZIP import validates entry paths so imported assets stay under the allowlisted `fonts/`, `templates/`, `stamps/`, and `theme/` directories. XML parsers used for SVG/XFDF disable external DTD/doctype loading where configured. PDF and native document inputs are parsed locally and invalid/truncated files must fail without overwriting good notes.
- **Network transport:** normal providers and official services use HTTPS through the platform network stack. The OAuth loopback listener binds only `127.0.0.1` and uses PKCE S256 with `state`, closing after the response; Dropbox uses OAuth PKCE in the browser with a pasted code. Nextcloud and WebDAV use **Accept https only** by default and reject `http://` unless the user explicitly confirms the warning; `network_security_config.xml` enables cleartext so user-supplied endpoints such as a self-hosted Nextcloud/WebDAV server or local LLM can work, where traffic is unencrypted and the user's responsibility, while fixed services always use HTTPS. The LAN companion uses mutual TLS only; no plaintext listener exists. The optional Cast tool starts a plain HTTP MJPEG server bound to the device's LAN address (`CastServer`, port 8000 or a free port) while cast is on; it has no authentication and is intended only for a trusted local network, and it stops when disabled or when the editor retires.
- **No app-level screen protection:** Polars does not set `FLAG_SECURE`. Android screenshots, screen recording, recent-app previews, clipboard, and explicit share intents can expose content you display or copy. Use device screen lock and avoid showing sensitive notes on shared screens.

### 3.3 Secret storage and Android backup

Polars separates secrets from ordinary settings and uses an explicit backup allowlist in `app/src/main/res/xml/backup_rules.xml` (Android 11 and lower) and `data_extraction_rules.xml` (Android 12+ cloud backup and device transfer). Only the following may leave in an OS backup or device transfer:

- `filesDir/config` (settings, UI/local metadata, LLM profile definitions without API keys, recent/pin/folder-view metadata)
- imported visual assets under `filesDir/fonts`, `templates`, `stamps`, and `theme`
- harmless panel placement SharedPreferences (`zoombar.xml`, `pencilcase.xml`)

Everything else is excluded by omission, including:

| Data | Location | Backup / transfer status |
| --- | --- | --- |
| LLM API keys | `shared_prefs/latex_ai.xml` | Excluded; also excluded from app settings-backup ZIPs |
| Custom handwritten-math LLM API key | `shared_prefs/math_llm_secure.xml` (SecureBlob AES-256-GCM with AndroidKeyStore key) | Excluded by backup allowlist; not in settings backups |
| Drive OAuth refresh token, account, sync records/logs | `noBackupFilesDir/sync/` | Excluded by Android no-backup storage |
| Nextcloud, WebDAV, Dropbox, and Filen credentials/sessions | `shared_prefs/nextcloud_secure.xml`, `webdav_secure.xml`, `dropbox_secure.xml`, `filen_secure.xml` (SecureBlob AES-256-GCM with AndroidKeyStore key) | Excluded by backup allowlist; not in settings backups |
| Nextcloud/WebDAV/Dropbox/Filen sync records and logs | `noBackupFilesDir/sync-nextcloud/`, `sync-webdav/`, `sync-dropbox/`, `sync-filen/` | Excluded by Android no-backup storage |
| Cast page/screen preference | `filesDir/tray.json` (`castWholePage` boolean) | No note content; only the chosen mode; frames stay in memory |
| PGP public/secret keyrings | `filesDir/pgp/` | Excluded |
| Encrypted-folder plaintext working dir | `filesDir/vaultwork/` | Excluded; overwritten with zeros and deleted on lock/close |
| Companion TLS private key/token, pins, grants DB, pairing | `filesDir/share/`, companion/note-tabs prefs | Excluded |
| Open-note/tab sessions and plaintext working files | `session/`, `session-b/`, `session_*`, `tab-sessions/`, `pdfsrc*`, `noteimg*`, `savetmp*`, `batchpdf*`, `port*`, `pdfexport/`, `pdfcommit/`, `recordings/`, `note_thumbs/` | Excluded |
| Transient dictation audio | `cacheDir/dictation/dict-*.pcm` | Excluded (cache); deleted immediately in `finally` after local transcription or cancel/failure; leftovers purged at init |
| Local plaintext indexes | `databases/llm_rag.db`, `databases/note_links.db`, `databases/note_keywords.db` | Excluded; link graph and keyword search index are rebuildable from note files/sidecars on open, refresh, or cold search |
| Downloaded models | `filesDir/addons/` (including `addons/math-ocr/` and `addons/speech/`) and ML Kit-managed model storage | Excluded |
| Python engine, installed packages and sandbox working copies | `filesDir/python_notes/` (config, cache, `packages/`, `<session-hash>/sandbox/`) | Excluded; installed wheels are verified before installation, and authoritative notebook cells/outputs/sandbox files live in the note bundle instead |
| Note tabs / companion preferences | `note_tabs_workspace.xml`, `companion.xml` | Excluded |
| Update APKs and general caches | `cacheDir/` (including transient `dictation/`) | Not backed up by Android; cache can be evicted by the OS; dictation temp files also deleted by the app |

Restoring or transferring a device therefore does not carry secrets, pairings, models, open tabs, indexes, or cached working data; users re-enter keys, re-pair devices, and re-download models. If users do not want settings/assets backed up at all, they can disable Android backup/device transfer in system settings. Any change adding files, preferences, or databases to backup must first pass a privacy/security review and update both rule files and [PRIVACY.md](PRIVACY.md).

Secrets stored in app-private storage rely on Android's app sandbox and file-based encryption. Third-party sync credentials and the custom handwritten-math LLM API key (`math_llm_secure.xml`) are additionally sealed with AndroidKeyStore AES-256-GCM (`SecureBlob`); Google Drive's refresh token and sync-record files under `noBackupFilesDir/sync/` and files such as `latex_ai.xml` are not separately encrypted by Polars (only app sandbox/no-backup storage). A rooted, compromised, or unlocked device can read them. Do not store production API keys on shared or untrusted devices.

### 3.4 Encrypted folders (vault)

`app/src/main/java/com/xnotes/crypto/VaultCrypto.kt`, `core/vault/VaultNames.kt`, and `VaultSession` implement encrypted folders. Current releases create **format 2**; legacy **format 1** remains readable.

- **Password KDF:** Argon2id (Bouncy Castle, version 1.3), 16-byte random `SecureRandom` salt. Defaults: 64 MiB (`65,536` KiB) memory, 3 iterations, 1 lane. Accepted/stored bounds: memory 8,192–262,144 KiB, iterations 1–16, lanes 1–4. Header-supplied values outside those bounds are rejected before stretching, preventing attacker-controlled gigabyte allocations.
- **Key hierarchy:** the password-derived key-encryption key wraps a random 256-bit data key with AES-256-GCM. The header stores magic `XNV1`, version byte, KDF cost, salt, nonce, and wrapped key. Header AAD is version-bound (`xnotes-vault-header-v1` / `xnotes-vault-header-v2`), so a modified header cannot downgrade a format-2 vault to plaintext-name handling. Only the data key is kept in `VaultSession` process memory while unlocked; locking zeroes it.
- **File contents:** AES-256-GCM with a random 96-bit nonce per file and 128-bit authentication tag under AAD `xnotes-vault-file-v1`. Envelope magic is `XNE1`. Legacy files without envelope magic are passed through for import compatibility and sealed on next save. Authentication failures reject the file before plaintext is released.
- **Format-2 names:** logical file/folder names are encrypted deterministically with AES-256-GCM-SIV (RFC 8452, Bouncy Castle) under a per-directory key derived by HMAC-SHA256 from the data key and a stable 128-bit directory id. File names are `xf.<base32 nonce>.<base32 ciphertext>`; folders are `xd.<hex dirId>.<base32 nonce>.<base32 ciphertext>`. Directory id is authenticated as AAD so child names remain bound when folders are renamed/moved; conflict suffixes are carried in extra `.s<base32 suffix>` tokens and decoded back to visible `(Device)`/numbered suffixes without breaking the encrypted base name. Output is lower-case base32/hex for case-insensitive SAF and sync providers.
- **Opaque synchronization:** the `.xnotes-vault` root marker and all `xf.*`/`xd.*` entries are ordinary opaque files/folders. Cloud sync (Google Drive, Nextcloud, Filen, Dropbox, and WebDAV), companion sync, and external folder-sync tools copy them as ciphertext without needing or receiving the data key, even while locked. A locked format-2 vault cannot be listed or edited through the app's virtual view; deletions remove encrypted entries directly instead of writing plaintext names to Trash metadata.
- **Plaintext handling:** unlocked notes use private `filesDir/vaultwork/` working files. Locking/close overwrites them with zeros and deletes them (`secureDelete`/`secureDeleteTree`). Vault notes are excluded from link indexes, RAG indexes, recent lists, pins, Trash metadata, and on-disk view state. Format-2 vaults cannot be nested.
- **Metadata leakage:** format-2 hides logical names and contents, not everything. The vault folder name, `.xnotes-vault` marker, tree shape, entry counts, sizes, timestamps, and deterministic equality of an unchanged name remain visible to storage/sync observers. Format-1 vaults expose original plaintext file/folder names. Neither format protects against traffic analysis by a sync provider beyond these visible patterns.
- **No recovery:** Polars does not store vault passwords or recovery keys. Losing the password loses the vault data permanently. There is no password-strength meter beyond the UI minimum of 8 characters; users are responsible for choosing strong, unique passphrases.

Zeroization in a managed runtime and on flash storage is best-effort. Immutable JVM strings, copies in renderer/native libraries, GC relocation, filesystem copy-on-write, wear leveling, and sync/provider version history can retain plaintext or old ciphertext beyond the app's overwrite calls. Use strong device encryption and avoid syncing plaintext working folders if that matters to your threat model.

### 3.5 OpenPGP transfer

`PgpKeyStore.kt` uses Bouncy Castle locally:

- Keys are Ed25519 signing plus Curve25519/X25519 encryption (OpenPGP ECDH). No keyserver is queried; users exchange public keys out of band and must import/verify the expected trust key.
- Messages are signed (SHA-512) and encrypted with AES-256 with integrity-protected encrypted data (modification detection). Import requires a trusted verification key and rejects tampering before returning plaintext.
- Secret keys are stored armored in `filesDir/pgp/`, wrapped with AES-256 and an iterated S2K count of `0x96` (about 720k SHA-256 iterations). The directory is excluded from Android backup/transfer. Exported private keys remain passphrase-wrapped; the UI requires at least 8 characters for newly generated keys. Imported keys may have no passphrase, weakening protection at rest.
- Decrypted import buffers are zeroed after use where the code owns the array, with the same managed-runtime/flash caveats as vault data.

### 3.6 Optional network services and third-party telemetry

All optional services are documented with their data flows in [PRIVACY.md](PRIVACY.md). **Google Drive sync:** This app stores notes directly in your personal Google Drive using the `drive.file` scope and does not transmit your data to any third-party servers. Google Drive/Google APIs are the sole destination for Google Drive sync traffic; Polars operates no relay or intermediary server. **Other cloud sync:** Nextcloud, Filen, Dropbox, and WebDAV talk directly from the device to the selected service; see section 3.7. Other optional network features in this table are separate user-invoked flows.

| Service / component | Authentication and transport | Data crossing the boundary |
| --- | --- | --- |
| GitHub Releases update check/download | HTTPS to `api.github.com` and release asset URL; no credentials | IP/User-Agent and public release metadata; no notes/keys |
| Google Drive sync | OAuth 2.0 Authorization Code in system browser, PKCE S256, 24-byte `state`, one-time `127.0.0.1` loopback listener, scope `drive.file`; HTTPS Drive API v3 | OAuth code/tokens, account info, device name, notes/sidecars/thumbs or opaque vault ciphertext; no Polars relay |
| Nextcloud sync | WebDAV/OCS with app password (HTTP Basic) over HTTPS; HTTP only after explicit confirmation | Server URL, user name/app password, user id, notes/sidecars/vault ciphertext, ETag/version metadata; direct to user-chosen server |
| WebDAV sync | WebDAV with user name/password (HTTP Basic) over HTTPS; HTTP only after explicit confirmation | Sync folder URL, credentials, notes/sidecars/vault ciphertext and metadata; direct to user-chosen server |
| Filen sync | Filen HTTP API over HTTPS; login credentials/2FA, Argon2id/PBKDF2 auth derivation; AES-256-GCM client-side E2E encryption | Email/2FA, API key/master keys, encrypted file names/metadata/content, device/account metadata; direct to Filen |
| Dropbox sync | OAuth 2.0 PKCE S256 in browser with public app key and pasted code; Dropbox API v2 over HTTPS | Auth code/refresh token, account email, note/sidecar/vault files and metadata; direct to Dropbox |
| Local-network Cast | Device-local HTTP/MJPEG server on the LAN address (port 8000 or free port), plain HTTP, no authentication | Current page or live-screen JPEG frames (including live stroke overlays) to browsers on the same network that connect; only while Cast is on; no relay or cloud service |
| LLM/VLM features | User's API key or custom endpoint; HTTPS normally; user-supplied `http://` stays unencrypted | Prompt, note text/metadata, page images/PDFs, chat history, summary, API key to chosen provider; when tools are invoked, tool names/arguments and tool results (including Python output previews) |
| Python package manager | HTTPS only to `pypi.org`/`www.pypi.org` JSON API and `files.pythonhosted.org` wheel downloads; allowlisted pure-Python packages | Package metadata requests and wheel bytes only; SHA-256/size/archive validation before transactional install; no note content |
| Python Notebook cells | Outbound TCP 443 to public-unicast IPv4/IPv6 addresses only; TLS verified with bundled CA bundle; hostname resolution through guarded `socket.create_connection`; HTTP/other ports, private/loopback/link-local/CGNAT/multicast/reserved/site-local/IPv6-transition/scoped addresses, UDP/raw/datagram, `bind`/`listen`/`accept`, `sendto`/`sendmsg` and external `AF_UNIX` connects blocked | URLs, headers, request bodies and downloaded response bytes chosen and sent by cell code only when executed; no Polars relay or implicit upload; downloaded files enter the session sandbox/note snapshot under limits |
| Custom handwritten-math LLM | User's OpenAI-compatible URL and API key; HTTPS normally; user-supplied `http://` outside the local network stays unencrypted and is warned about | Rendered PNG of selected handwriting, prompt, model name, API key in auth header and request metadata; sent only when Custom LLM API is selected and invoked; provider may retain it |
| Handwritten-maths models | HTTPS GET to pinned `NeDDy3z/Sponka-Math-Models` GitHub Releases (`texteller-v3.0`, `pix2text-mfr-v1.5`, `pp-formulanet-l-v1.0`); exact sizes + SHA-256 verification; on-device inference | IP/request metadata and model/tokenizer file requests; no note strokes or notes; upstream model licenses Apache-2.0/MIT/Apache-2.0 |
| Speech-to-text model | HTTPS GET to a pinned `Xenova/whisper-tiny` Hugging Face revision (`5332fcc35e32a33b86612b9a57a89be7906102b1`), three files; exact sizes + SHA-256 verification; on-device inference | IP/request metadata and encoder/decoder/vocab file requests only; no audio, recordings, transcript text, or notes; ONNX conversion published Apache-2.0 (upstream OpenAI Whisper MIT) |
| Dictation and audio transcription | No network; microphone capture to private temporary PCM and local ONNX Runtime inference | Nothing leaves the device; temporary dictation PCM deleted immediately after conversion/cancel/failure/app stop; stored recording/attachment files are decoded locally and left unchanged |
| Google Calendar task sync (opt-in) | HTTPS to `oauth2.googleapis.com` and `www.googleapis.com/calendar/v3`; OAuth PKCE with `calendar.events` scope; Google refresh token in AndroidKeyStore `SecureBlob` `calendar_secure` | Only calendar-compatible tasks (summary, description, start/end, xnotes_task_id) and incremental sync tokens; rich local tasks and locked-vault tasks are not sent; conflict policy Google wins |
| Task database and metadata queue | App-private Room DB `databases/tasks.db`; tasks linked to encrypted-folder notes have title/body/tags/note title/URL encrypted with AndroidKeyStore AES-256-GCM (`polars_tasks_field_key`); queued mutations encrypted | Plaintext of locked encrypted-folder tasks is never stored in the DB or global indexes; hidden until unlock; queue drained in one batch on unlock |
| Task backups | User-chosen SAF destination; JSON or password-encrypted archive (`POLARS-TASKS-ENC-v1`: PBKDF2-HMAC-SHA256 120,000 iterations, AES-256-GCM) | Password never stored or transmitted; restore merge is conflict-safe newest-first; settings ZIP stores `tasks.json` |
| ML Kit handwriting OCR | Google SDK/model management over HTTPS; strokes recognized on-device | Model requests and SDK diagnostics/telemetry to Google; not strokes from Polars code |
| LAN desktop companion | Mutual TLS with per-device self-signed certificates, SHA-256 fingerprint pinning, 6-digit pairing code, per-file grants and create/delete approvals; direct LAN/USB `adb reverse` | Only granted files/edit data and pairing metadata; no relay |
| Dormant legacy share server | TLS-only bearer token (256-bit, constant-time compare), per-file leases, 128 MiB PUT cap, auth-failure delay; not UI-wired | Only policy-selected local files if explicitly enabled in a future/custom build |
| OpenPGP / export / import / sharing | Local parsing and crypto; Android share/picker for output | Leaves device only to apps/files the user explicitly chooses |

**First-party telemetry:** Polars contains no Polars-operated telemetry, analytics, advertising, crash-reporting, or tracking code, and the project receives no app data.

**Bundled third-party caveats:** the current APK is not free of third-party telemetry components:

- **Microsoft ONNX Runtime 1.30.0** declares `ai.onnxruntime.TelemetryInitializer` and its own Android telemetry classes (`ai.onnxruntime.telemetry.*`). Polars calls `OrtEnvironment.setTelemetry(false)` in `XnotesApp.onCreate` (before UI/ContentProvider initialization) and again before loading the speech model, which opts the runtime out of telemetry; however the initializer/provider and native telemetry classes remain bundled, and Polars cannot guarantee every library-internal diagnostic path. If the opt-out is bypassed or fails, ONNX Runtime telemetry could collect app/device/OS/locale/time-zone/network/battery/device-class/Android ID information and send it to Microsoft. Inference and audio/transcript processing stay local; removing the component requires a custom build.
- **Google ML Kit Digital Ink Recognition** brings Google ML Kit/Firebase components and data-transport (`com.google.android.datatransport.*`) services that may send diagnostics/model requests to Google.
- **Onyx BOOX SDK** is closed source, adds manifest permissions (`ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `BLUETOOTH`, `DUMP`, `SYSTEM_ALERT_WINDOW`, external storage, boot), and cannot be fully audited. Polars calls only its pen-input helper on BOOX hardware, but the libraries remain in every APK containing them.

These components are disclosed in [PRIVACY.md](PRIVACY.md). Removing or disabling their telemetry/unauditable code requires source/build changes before the project can claim a telemetry-free APK.

### 3.7 Cloud sync providers and credentials

The selected provider is persisted as a preference in `config/` (settings backup carries the choice, never credentials). Each provider has its own store and credentials; switching or disconnecting one does not delete another's files. All providers use the shared three-way `Syncer`/`Planner`, ignore rules, dashboard, explorer indicators, and format-2 opaque vault handling.

- **Nextcloud:** HTTPS WebDAV/OCS requests with an app password (HTTP Basic) created by the user. The app password, server URL, and user id are stored only in `SecureBlob` (`shared_prefs/nextcloud_secure.xml`), encrypted with AES-256-GCM under a non-exportable AndroidKeyStore key. `Accept https only` defaults on; plain HTTP requires explicit confirmation and is exposed to the network.
- **WebDAV:** user-supplied folder URL, user name, and password; same HTTPS-only default, explicit HTTP warning, and `SecureBlob` storage (`webdav_secure.xml`).
- **Dropbox:** OAuth 2.0 Authorization Code + PKCE S256 in the browser using the public PKCE app key; the pasted code is exchanged for a refresh token and account email stored in `SecureBlob` (`dropbox_secure.xml`). No Dropbox SDK is bundled; HTTP calls go through the platform HTTPS stack.
- **Filen:** email/password/optional 2FA login over HTTPS; credentials are stretched locally (PBKDF2-SHA512 for auth v2, Argon2id for auth v3 with Bouncy Castle). Filen file names, metadata, and chunks are encrypted locally with AES-256-GCM (Filen's v2 scheme) before upload; session API key and master keys live in `SecureBlob` (`filen_secure.xml`). Wrong/missing keys fail closed rather than writing plaintext metadata.
- **Sync records/logs:** per-provider records, state and logs are in Android no-backup storage (`noBackupFilesDir/sync/` for Drive and `sync-<provider>/` for others); cached compare files are in `cacheDir/`. Disconnect clears the selected provider's local credentials and records only; remote files stay until deleted in that service.
- **Transport and provider differences:** Nextcloud, Filen, Dropbox, and WebDAV APIs are HTTPS by default; `network_security_config.xml` permits cleartext only for explicitly user-entered endpoints (self-hosted Nextcloud/WebDAV or local LLM) after the UI warning. Unlike Google Drive, these providers have no Drive change feed, cover thumbnails, or revision history; versions use ETag/`rev`/UUID and conflict comparison downloads the current remote copy. Ordinary Nextcloud/WebDAV/Dropbox files are not additionally end-to-end encrypted by Polars (Filen provides its own client-side encryption); use format-2 vaults or PGP for stronger confidentiality.

### 3.8 Python execution, package management, and model-invoked tools

- **Runtime boundary:** the Python Notebook uses Chaquopy's in-process CPython 3.10 runtime (`arm64-v8a`) under Android's app sandbox/UID. Opening the Python pane registers a logical session and restores sandbox files but does not boot Python; the engine starts only when the user presses **Start engine** or an approved model Python tool runs. Execution is serialized by `ComputeManager` per session with cancellation via `KeyboardInterrupt` and a timeout on model-driven cell runs.
- **Python path guard, not an OS sandbox:** `xnotes_kernel.py` replaces common file APIs (`open`, `os`/`os.path`, directory/stat/rename/symlink operations and related path entry points) so user-cell frames are constrained to the per-session sandbox for writes, may read bundled/package/system paths read-only where scientific libraries require them, and receive `PermissionError` on parent traversal, drive-qualified/outside paths, symlink escapes, or writes to app-private data. Narrow exceptions exist for trusted scientific-library frames (font/cache access) and Chaquopy's asset importer for configured package extraction. The runtime still shares the app UID and exposes Python/Java interop; this is a functional guardrail, not a containment boundary against deliberately malicious Python. Process creation is separately denied with `PermissionError`: cells may `import subprocess` for compatibility, but `subprocess` `Popen`/`run`/`call`/`check_*`/`get*`, `os`/`posix` `system`/`popen`/`fork`/`forkpty`/`exec*`/`spawn*`/`posix_spawn*`, `_posixsubprocess.fork_exec`, `multiprocessing`, `pty`, direct `posix`/`_posixsubprocess` imports and process audit events remain blocked. Treat notebook code and model-proposed code as trusted local code and review it in the Ask dialog.
- **Python network guard:** when the Python engine is used, `_install_network_guard` registers an unremovable Python audit hook and wraps the `socket.socket` connection methods. Outbound sockets are limited to `AF_INET`/`AF_INET6` `SOCK_STREAM` connecting to TCP port 443 at public-unicast IPv4/IPv6 addresses; loopback, RFC1918/private, link-local, CGNAT, multicast, reserved, unspecified, site-local, scoped and IPv6 transition (6to4/Teredo/NAT64) addresses are rejected with `PermissionError`. `socket.socket.connect` resolves hostnames through the real `getaddrinfo` and calls the underlying connect with a validated numeric address; direct `_socket` hostname connects and audit-level address changes are rejected, preventing DNS-rebinding bypasses. UDP/raw/datagram sockets, `bind`/`listen`/`accept`, `sendto`/`sendmsg`, and external `AF_UNIX` connects/binds are blocked; local `AF_UNIX` socketpairs remain available for in-process asyncio/httpx plumbing. `configure` points `SSL_CERT_FILE`/`REQUESTS_CA_BUNDLE` at Chaquopy's bundled `cacert.pem` when present so default urllib/requests/ssl contexts verify certificates, and patched `SSLContext.wrap_socket`/`wrap_bio` reject client contexts with `verify_mode != CERT_REQUIRED` or `check_hostname=False`; `.imy`/`cacert.pem` paths are readable only by trusted library frames. This guard is not an OS firewall/kernel containment: CPython runs in-process, so native/Java interop or deliberately malicious code can bypass Python-level hooks, and allowed cells can send any data they can read to any public HTTPS host they choose; only run trusted notebooks/model code.
- **Sandbox persistence and limits:** imported/generated sandbox files are mirrored into the note's `math_studio`/`math_json` snapshot with limits (32 scanned files, 8 MiB per scanned file, 32 MiB total; import picker accepts CSV/TXT/JSON/images up to 8 MiB each). `filesDir/python_notes/` working copies are excluded from backup/device transfer; copying/exporting/syncing a note carries its serialized cells, outputs and sandbox files under the note's own storage/encryption rules.
- **Trusted package manager:** `PythonPackageManager` accepts only a hard-coded allowlist of pure-Python packages and dependencies. Catalogue metadata comes only from `https://pypi.org/pypi/<name>/json`; wheels come only from allowlisted HTTPS hosts (`pypi.org`, `www.pypi.org`, `files.pythonhosted.org`) with redirect/URL validation. Each wheel must be `py3-none-any`, match the SHA-256 digest in PyPI metadata, satisfy size limits (16 MiB wheel, 64 MiB uncompressed, 16 MiB per entry, 4,000 files), and pass path-traversal/symlink/native-extension/ELF rejection checks. Archives are extracted to a staging directory and committed transactionally with lock/mutex serialization; installation never touches note sandboxes. Bundled NumPy/SciPy/SymPy/Matplotlib/Pillow/Polars/Manim/Manim Physics are read-only and cannot be reinstalled/replaced. Installed pure-Python modules are added to `sys.path` and reloaded without restarting the kernel.
- **VLM tool authorization:** `VlmPolicyBroker` checks a per-tool policy (`allow`, `ask`, default `ask`) from Preferences for every tool call. `ask` queues a pending request and blocks the model's tool thread until an explicit Allow or Deny; the approval dialog is mounted activity-wide so it appears even when the chat pane is hidden or a background tab is working, and only its Deny/Allow buttons can answer it (outside taps, Back, pane lifecycle changes and timeouts never dismiss or deny it). Deny returns false and the model receives an error JSON object (`denied: true`) without execution; pending prompts are shown one at a time and never auto-approved. The approval dialog shows the tool pane/name/title/description, a bounded JSON argument summary (4,000 chars), and the Python `code` argument separately (up to 20,000 chars) rendered as read-only selectable text in a syntax-highlighted code block. Arguments and code are never interpolated into executable UI/HTML; Markdown/code rendering is local and scriptless.
- **Tool execution and persistence:** approved tools run against live Math Studio state when open, otherwise against a restored workspace snapshot in a temporary state object and persist back through the same note/instance storage paths as user edits, scheduling autosave. The default is to create a named instance item on the active note/canvas and store all work in its `math_json` + the note file. Tool results (including Python stdout/stderr/errors and output previews) are returned to the configured LLM provider as part of the tool loop; keep Python and note-writing tools on Ask/Deny where that data flow is unacceptable.
- **No server-side execution:** all calculations, graph rendering, Matrix algebra, Python execution, package extraction and file writes occur on the device. The provider only receives the bounded prompt/tool arguments/results it is sent; it never executes code on the phone.

## 4. Security practices and engineering rules

### 4.1 Cryptography and secret handling

- Use vetted libraries (Bouncy Castle, platform `SecureRandom`, platform TLS) and standard constructions. Do not invent ciphers, PRNGs, password hashing, or key formats.
- Every new encrypted format or field needs domain-separated AAD/labels, explicit versioning, bounds checks on attacker-controlled parameters, and backward compatibility with readable older formats. Never silently weaken an existing format or downgrade version-based AAD.
- Password-based encryption must use a memory-hard/iterated KDF with a unique random salt and calibrated bounds. Do not log passwords, raw keys, plaintext buffers, or unlocked-note names/paths.
- Use `SecureRandom` for keys, nonces, salts, tokens, PKCE verifiers, and pairing codes. Compare authentication tokens/MACs in constant time where applicable.
- Zero key material and sensitive buffers when finished where the API permits, and document the limitations of managed-runtime zeroization. Delete temporary dictation PCM immediately on completion/cancel/failure/lifecycle stop and never log or persist dictation audio; keep stored recording files immutable during transcription.
- Never place plaintext vault names/content in logs, sync records, indexes, Trash metadata, cached view state, crash reports, or filenames. Preserve opaque `.xnotes-vault`/`xf.*`/`xd.*` handling in sync and conflict naming.
- Keep secret-bearing preferences/files out of settings backups, Android backup/device transfer, logs, and screenshots/examples in issues/docs.
- Add or update unit tests whenever changing crypto, vault formats, sync naming, OAuth/PKCE, token comparison, signature verification, update parsing, model manifests/digests, or backup/logic that touches secrets. Existing pure-JVM tests include vault/AAD/name tests, OpenPGP, sync planning, update parsing, model manifest/checks, speech feature extraction/token decoding, and LLM helpers.

### 4.2 Input handling and app boundaries

- Treat imported notes, PDFs, images, audio, SVG, DOCX/XLSX/PPTX, EPUB, `.sdocx`, `.pnote`, `.pcanva`, settings ZIPs, Python wheels, model-proposed tool arguments/Python code, and LLM responses as untrusted input. Bound sizes/counts, validate paths (reject traversal/symlinks), reject corrupt/truncated data, and write via temp+validate+rename so a failure cannot overwrite a good note. Audio is decoded locally without network fetching; downloaded model files must be pinned by size + SHA-256 and never executed as native code; transcript Markdown uses the same scriptless/network-blocked WebView as chat.
- Keep model-invoked tools behind the per-tool Allow/Ask/Deny policy broker; default to Ask, check authorization before executing any side effect, surface exact arguments and Python code in the approval dialog, and never treat tool output or model text as trusted instructions that bypass user policy. New tools must register in `MathStudioCatalog` with a pane/title/description/schema so they receive a policy row.
- Do not add exported components, deep links, intents, or file providers without a concrete need and permission/export review. Keep services non-exported and FileProvider paths minimal.
- Keep WebViews scriptless with file/content/network access disabled unless a reviewed feature requires otherwise; never add JavaScript bridges or network loading to note-rendering WebViews.
- Keep reader links and external share/export handoffs explicit; do not auto-open untrusted external URLs in-app.
- Automatic import that deletes its source (such as opt-in `.sdocx` import) must parse and write the replacement note successfully before deleting the original, keep the source on parse/write failure, and skip a source when a same-stem note already exists. Keep such destructive behavior off by default and document the deletion in the preference and [PRIVACY.md](PRIVACY.md).
- Do not add permissions (especially location, contacts, camera, SMS, storage, overlay, accessibility, or package visibility) without updating [PRIVACY.md](PRIVACY.md) and justifying the need. Prefer system pickers/`FileProvider`.
- Any new file, preference, database, cache, or model location must be classified as backup-excluded or explicitly added to the backup allowlist with privacy review. Keep `backup_rules.xml`, `data_extraction_rules.xml`, and [PRIVACY.md](PRIVACY.md) in sync.

### 4.3 Dependencies and supply chain

- Pin Gradle wrapper, AGP, Kotlin, SDK/NDK/CMake, AndroidX, and library versions in `gradle/wrapper/gradle-wrapper.properties`, `gradle/libs.versions.toml`, and `app/build.gradle.kts`; avoid dynamic versions (`+`, snapshots) for release dependencies.
- Prefer official repositories (`google()` restricted to Android/Google/AndroidX groups, `mavenCentral()`, plugin portal) with fail-on-project-repos enforcement.
- Vendored native sources and third-party binaries must be reviewed, licensed under REUSE, and listed in the in-app license browser. The Docker toolchain verifies the Android command-line tools archive checksum; every downloaded handwritten-maths model file (TexTeller 3.0, pix2text-mfr 1.5, PP-FormulaNet-L 1.0) and every Whisper Tiny speech-model file (encoder, merged decoder, vocab) verifies exact size and SHA-256 against its pinned manifest; updates are size-capped.
- Adding/upgrading an SDK requires checking its manifest permissions/components, network/telemetry behavior, licence, R8 rules, and privacy impact. Do not silently adopt a dependency with tracking or hidden network behavior. Runtime Python packages are accepted only through the allowlisted PyPI catalogue with HTTPS-only hosts, pure-Python `py3-none-any` wheels, SHA-256 verification and archive/path/native-code checks; never add a path that installs arbitrary wheels or skips verification.
- Run host JVM tests and `reuse lint` before merging. Pass `:app:assembleRelease` through R8/resource shrinking; keep ProGuard rules tight and update them only when a reflected/JNI dependency requires it. Baseline profile generation is disabled for reproducible release output; `dependenciesInfo` is omitted from the signing block.
- AI-assisted contributions are allowed only with human understanding and review, as required by [CONTRIBUTING.md](CONTRIBUTING.md). Unreviewed generated code must not be merged into security-sensitive paths.

## 5. Code signing and release policy

### 5.1 Official distribution and release workflow

Official release APKs are distributed **only** through GitHub Releases of `ResendeGHF/polars-notes`. The workflow `.github/workflows/release.yml` runs on `v*` tags, on pushes to `main` that touch `app/build.gradle.kts` (for `versionCode`-only minor refreshes), and on maintainer `workflow_dispatch` for an existing release tag. It:

1. Reads `versionName` and `versionCode` from `app/build.gradle.kts`, verifies a tag release uses dotted numeric tag `v<versionName>` matching `versionName`, and for branch/dispatch refreshes targets the existing `v<versionName>` release. A branch push that changes `versionName` is left to its tag release, and one without a `versionCode` change or published release is skipped; an existing release already advertising the same or a higher `versionCode` is refused.
2. Requires all six repository secrets (signing plus Drive OAuth client) to be nonblank.
3. Recreates ephemeral `release.jks`, `keystore.properties`, and `drive-credentials.properties` inside the runner workspace with mode `600`; they are never committed and are removed in an `if: always()` cleanup step.
4. Builds the Dockerized Android toolchain image from the pinned Dockerfile, runs `:app:testDebugUnitTest` and `:app:assembleRelease` with Kotlin compilation in-process under a 6 GB Gradle heap, then verifies the APK with Android build-tools `apksigner`.
5. Copies the signed APK to `Polars-<versionName>.apk`, creates/updates the GitHub Release for the tag, publishes title `Polars <versionName> (<versionCode>)` and a `Version code: <versionCode>` marker in the release body, and uploads it with `contents: write` scoped only to the release job.

Rules:

- Build releases only from a commit on the intended mainline branch, with a `versionCode` strictly higher than every binary it replaces and a matching `versionName`/tag for new versions. Do not reuse a `versionCode` for different published binaries.
- For minor fixes, `versionCode` may be increased without changing `versionName` or creating a new release/tag: the mainline refresh or manual dispatch may replace the existing release APK asset and metadata with the strictly higher-`versionCode` build so automatic updates pick it up. The in-app updater compares `versionName` first and then `versionCode`. Use a new `versionName`/tag for larger changes.
- Before first successful publication, a release tag may be force-moved only if needed for pre-release CI validation. **Once a release is published, never force-move its tag or publish a replacement with the same or lower `versionCode`.** A replacement asset is allowed only through the `versionCode` refresh path above (or a documented security incident where an asset must be removed/replaced).
- Keep release workflows limited to `v*` tags, pushes to `main` touching `app/build.gradle.kts`, and manual maintainer dispatch; do not expose signing/Drive secrets to `pull_request`, fork, or untrusted workflow contexts. Other workflows must use read-only permissions (the REUSE workflow uses `contents: read`; the release workflow grants `contents: write` only to its build/publish job). Prefer GitHub-hosted runners; do not use self-hosted runners for signed releases unless hardened, isolated, and explicitly approved.
- Require review and branch/tag protection on the release branch and `v*` tags where GitHub settings allow it. Only maintainers with release responsibilities may push version tags or trigger releases.
- Never publish unsigned release builds. Without a complete local `keystore.properties`, `assembleRelease` produces an unsigned APK for local inspection only; that artifact must not be distributed or uploaded as an official release.
- The release key is used only by the release workflow or an offline maintainer build with the same rules. Do not sign debug builds, pull requests, test APKs, or third-party artifacts with it.
- Keep `keystore.properties`, `*.jks`/`*.keystore`, `drive-credentials.properties`, and `local.properties` untracked (`.gitignore`), and keep them out of Docker build contexts (`.dockerignore`). Never print them, encode them into logs/artifacts, or paste them into issues/chat.

### 5.2 Repository secrets

Configure these under GitHub **Settings → Secrets and variables → Actions**:

| Secret | Purpose | Handling |
| --- | --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64 of the release keystore | Decoded only into the ephemeral runner workspace, mode `600` |
| `ANDROID_KEYSTORE_PASSWORD` | Release keystore password | Injected into ephemeral `keystore.properties`, never printed |
| `ANDROID_KEY_ALIAS` | Release key alias (`polars`) | Injected into ephemeral `keystore.properties` |
| `ANDROID_KEY_PASSWORD` | Release key password | Injected into ephemeral `keystore.properties`, never printed |
| `DRIVE_CLIENT_ID` | Google OAuth Desktop app client ID | Compiled into `BuildConfig`; not a secret in the APK sense |
| `DRIVE_CLIENT_SECRET` | Google OAuth Desktop app client secret | Compiled into `BuildConfig`; installed-app client secrets are extractable and must not be treated as confidential server secrets |

Google Drive OAuth security relies on the public-client model: PKCE S256, random `state`, loopback-only redirect, and the narrow `drive.file` scope. Keep the Google Cloud OAuth consent-screen app name and any public logo set to **Polars** server-side, and restrict the OAuth client to the intended Android/Linux/desktop use. If the client secret is abused or exposed in a way that causes problems, rotate it in Google Cloud Console and update the repository secret; rotation does not require an APK update for existing installs unless the OAuth client itself changes. `drive-credentials.properties` on a developer machine is ignored by git and must never be committed.

### 5.3 Release signing key rules

The official release key must be unique to Polars, stored offline in encrypted/access-controlled backup, and never checked into git or stored in cloud notes:

- Use a strong private key. The current release key is RSA 4096-bit with a self-signed SHA384withRSA certificate, alias `polars`, valid from 22 December 2026 to 9 May 2054. New keys should be at least RSA 3072-bit or EC P-256 with long validity (25+ years) and a unique alias.
- Back up the keystore and passwords in at least two secure offline locations with access limited to release maintainers. Losing the key means existing users cannot update in place (Android rejects an APK signed with a different key); the app would need a new application ID/package and migration path.
- Do not share the keystore/password in chat, issues, pull requests, build logs, CI artifacts, or commit history. If a secret is committed or exposed, treat the key as compromised immediately.
- **Key compromise response:** remove/disable the affected release/secrets, revoke GitHub tokens/Drive OAuth credentials as appropriate, pull or mark compromised release assets, publish a security advisory, rotate repository secrets, and build a new release with a newly generated key under a new application ID or an explicitly documented migration plan. Because Android will not silently accept a new signer for the same application ID, communicate the migration clearly.
- **Key rotation:** avoid rotating the signing key for convenience. If rotation is unavoidable, announce the new certificate SHA-256 fingerprint before release, update this document and release notes, and provide migration instructions. Do not silently sign a new version with an unannounced key.
- Store only base64-encoded keystore material in GitHub Secrets; never commit `release.jks` or `keystore.properties`. Keep local signing properties ignored by `.gitignore` and Docker contexts ignored by `.dockerignore`.

### 5.4 Certificate fingerprint and verification

Current official release certificate (key alias `polars`):

- **Key/signature:** RSA 4096-bit, `SHA384withRSA`
- **Validity:** 22 December 2026 – 9 May 2054
- **Certificate DER SHA-256:** `08:CC:74:14:CF:49:47:4E:75:2F:1D:63:64:FB:E7:B4:35:AC:C1:40:AB:FF:87:94:7D:12:56:71:14:63:D0:8A`

Verify a downloaded official APK before installing:

```bash
# Android build-tools apksigner prints the signer certificate SHA-256 digest
apksigner verify --print-certs Polars-1.0.04.apk

# Or inspect the APK certificate with keytool
keytool -printcert -jarfile Polars-1.0.04.apk
```

Confirm the SHA-256 fingerprint matches the value above (case-insensitive) and the package is `com.notes`. The in-app updater and Android package installer also enforce package/signature continuity, but do not rely on TLS alone if you need to verify release authenticity; compare the fingerprint from an independent source (this repository/release notes).

## 6. Known limitations and user guidance

- **App sandbox reliance:** app-private settings, databases, backups, and `latex_ai.xml` are protected by Android's sandbox/file-based encryption, not an additional Polars password manager. Root, debug builds (`run-as`), backup extraction on compromised devices, or a compromised OS can expose them. The custom handwritten-math LLM key has additional AndroidKeyStore AES-256-GCM SecureBlob protection (`math_llm_secure.xml`), but LLM keys and OAuth refresh tokens should still be treated as sensitive device credentials.
- **Legacy vault format 1:** readable for compatibility, but filenames/folder names are plaintext. New encrypted folders use format 2. Format 1 vaults should be migrated by creating a new format-2 vault if name privacy is required.
- **Format-2 leakage:** root vault name, tree shape, entry counts, sizes, timestamps, and unchanged-name equality remain visible to sync/storage providers; files/folders are deterministic names. There is no deniable encryption or hiding of the existence of a vault.
- **Sync encryption boundary:** Cloud sync (Google Drive, Nextcloud, WebDAV, Dropbox, and ordinary Filen files outside a vault) does not add Polars end-to-end encryption to ordinary files; Filen applies its own client-side encryption. Format-2 vault ciphertext and opaque names are synced as-is; legacy/vault and PGP usage should follow the guidance in [PRIVACY.md](PRIVACY.md). External folder-sync tools are outside Polars' control.
- **Cloud provider differences and plain HTTP:** Google Drive retains change feeds, cover thumbnails and revision history; Nextcloud, Filen, Dropbox, and WebDAV relist folders and rely on ETag/`rev`/UUID versions without cover thumbnails or remote revision history, so conflict comparison downloads the current remote copy. Self-hosted Nextcloud/WebDAV can opt into plain HTTP only after explicit warning; that traffic (including credentials) is unencrypted and visible on the network.
- **Local-network cast:** Cast serves page/screen JPEG frames over unauthenticated plain HTTP on the local network to any browser with the shown address. Do not use it on untrusted or shared networks, and stop it when finished; it is not a substitute for encrypted-folder or OpenPGP protection of the note content.
- **Third-party SDKs:** Polars calls `OrtEnvironment.setTelemetry(false)` for ONNX Runtime, but its telemetry initializer/provider remains bundled and the opt-out is best-effort; ML Kit may send diagnostics/model traffic to Google; Onyx SDK is proprietary/unauditable and adds permissions. `allowBackup` remains enabled with an allowlist, so settings/imported assets can still go to the OS backup provider. A hardened build that removes these third-party components is a future/optional variant, not the current release.
- **Update enforcement:** Polars' own update checker validates package name, advertised `versionCode`, and size, but relies on Android's package installer for signature enforcement; it does not independently pin GitHub's TLS or the APK signer. Users needing stronger supply-chain assurance should verify the published certificate fingerprint and build from source.
- **Screen/clipboard exposure:** no `FLAG_SECURE`, clipboard isolation, or secure-screen mode. Treat screenshots, recent-app previews, notifications, and copy/paste as user-controlled disclosures.
- **Best-effort erase:** zeroization of vault working files and in-memory keys cannot guarantee physical flash erasure, eliminate copies in JVM strings/native libraries, or clear sync provider version history.
- **Python/model code trust:** Python Notebook and LLM-proposed Python run in-process under the app UID with Python-level file-path, process and network guards; this is not a separate OS/UID sandbox or firewall, and Python/Java interop plus unguarded native paths remain possible. The network guard limits cells to verified public HTTPS (TCP 443), but a running cell can still send any data it can access to any public HTTPS endpoint it chooses and download remote files into its note sandbox. Only run code you trust; keep VLM Python tools on Ask (default) or Deny and review the code block before approval. Approved tool results and Python previews can be sent back to the selected LLM provider.
- **Runtime package trust:** installed packages come only from the allowlisted PyPI catalogue and pass digest/archive constraints, but they are still third-party code executed in-process; uninstall packages you no longer trust.
- **Handwritten-math models and custom LLM API:** the optional TexTeller 3.0 (default), pix2text-mfr 1.5, and PP-FormulaNet-L 1.0 models are third-party weights fetched from pinned GitHub Releases and size/SHA-256-checked before local ONNX inference; ONNX Runtime's bundled telemetry caveat still applies. Selecting Custom LLM API sends a rendered PNG of the selected handwriting, the prompt, model name, and API key to the configured endpoint; that endpoint and any intermediary may process or retain it, and a non-local `http://` URL is unencrypted.
- **Speech-to-text model and temporary dictation audio:** the optional Whisper Tiny model is fetched from a pinned Hugging Face revision and size/SHA-256-checked before local ONNX inference; no audio, recordings, or transcripts are sent to Hugging Face or any third party. Dictation PCM exists only in a private temporary file and is deleted immediately after local conversion/cancel/failure/app stop; deletion on flash storage is best-effort against wear-leveling/forensic recovery, and preserved note recordings are never modified by transcription.
- **No network anonymity:** direct connections to GitHub, Hugging Face, Google, PyPI, LLM/model providers, or a LAN companion reveal your IP/connection metadata to those peers according to their policies.

## 7. Contributor security checklist

Before opening a security-relevant pull request:

- [ ] No secrets, credentials, keystores, populated `drive-credentials.properties`, personal notes, or private logs are included. Cloud-sync credentials stay in AndroidKeyStore-backed `SecureBlob` or no-backup storage, never settings backups or logs.
- [ ] New permissions/exports/services/WebViews/network calls are justified, minimal, and documented in [PRIVACY.md](PRIVACY.md) and this file as needed.
- [ ] New storage/backup locations are classified and excluded from backup unless explicitly allowlisted with review; both backup XML files and privacy documentation are updated together.
- [ ] Vault/name crypto changes preserve format-2 opacity, AAD/version binding, bounds checks, legacy format-1 readability, and add/update `VaultCryptoTest`/`SyncPathsTest` (and other affected tests).
- [ ] No plaintext vault names/contents enter logs, indexes, Trash metadata, sync records, or sidecars; secrets are not logged or copied into settings backups.
- [ ] Network calls use HTTPS by default (plain HTTP only for explicit user-configured local endpoints), validate responses, enforce size/redirect limits, and do not downgrade OAuth/TLS.
- [ ] New/updated third-party dependencies are pinned, checked for permissions/telemetry/licence, added to REUSE and in-app license notices, and covered by ProGuard rules only where needed.
- [ ] New VLM tools are registered in the policy catalog, default to Ask, validate/bound arguments, expose code separately for approval, and do not bypass the policy broker. Python/package-manager changes preserve path-guard behavior, digest/host/archive verification, and staged installation.
- [ ] Host JVM tests and `reuse lint` pass; release-relevant changes are validated with `:app:assembleRelease` and signing checks where possible.
- [ ] AI-generated code was reviewed and understood; follow [CONTRIBUTING.md](CONTRIBUTING.md) for AI-usage disclosure and commit rules.

## 8. Policy changes

This policy may be updated as the app, its dependencies, or release process changes. Updates are published in this repository with a new **Last updated** date. Security-relevant changes to signing, encryption formats, backup rules, or optional services should be reflected here and in [PRIVACY.md](PRIVACY.md) in the same change.
