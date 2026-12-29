# Sync, security, backups, and updates

This page documents optional network features, storage/encryption boundaries, backups, updates, and operational security. The repository's `PRIVACY.md` and `SECURITY.md` are the authoritative policies; this wiki summarizes them for technical users.

## Cloud sync architecture

Polars supports five optional cloud providers plus manual exchange. Cloud sync acts on the notes folder you granted; Polars operates no relay or Polars cloud.

- **Shared planner:** all providers use the same Git-style three-way `Syncer`/`Planner` against per-path last-agreed records (`SyncStore`), content hash/size/mtime views, a sync queue/retry dashboard, explorer badges, conflict/delete prompts, and the `.xnote/syncignore` Gitignore-style ignore list. Conflicts never silently overwrite: choose keep mine/theirs/both (other copy suffixed by device), resolve delete-vs-edit, etc.
- **Ignore rules:** `.xnote/syncignore` supports `/` anchors, `*`, `**`, `?`, character classes, `!` negation, trailing `/` for folders; **Don't sync** menus write/remove entries. Trash is local and not synced; templates/note templates and sidecars follow path rules (sidecar metadata/colour/pin files can merge entry by entry).
- **Format-2 vaults:** the `.xnotes-vault` marker and opaque `xf.*`/`xd.*` entries sync without keys, even while locked. Conflict suffix tokens preserve encrypted base names; deletions remove encrypted entries directly instead of writing plaintext names to Trash metadata. Legacy format-1 vaults keep plaintext names + encrypted contents.
- **State/credentials:** Drive tokens/records live in `noBackupFilesDir/sync/`; other providers store credentials in AndroidKeyStore-encrypted `SecureBlob` prefs and records/logs under `noBackupFilesDir/sync-<provider>/`. Disconnecting clears only that provider’s local credentials/state; remote files remain until deleted in the service. Changing the granted folder or finding an unreadable/empty tree pauses instead of deleting remote data. Syncthing `.stfolder` presence triggers a conflict warning.

### Google Drive

- Connect in **Sync** or Preferences → Sync; OAuth 2.0 Authorization Code in system browser with **PKCE S256**, random 24-byte `state`, one-time loopback listener on `127.0.0.1` (Desktop app client credentials supplied at build time via untracked `drive-credentials.properties`; absent/empty disables Drive).
- Scope: **`https://www.googleapis.com/auth/drive.file`** only. Polars sees/modifies files it creates/opens under a **`Polars`** folder in the user's Drive (legacy `xnotes` folder adopted/renamed once so sync records stay valid). No Google SDK is embedded; calls use platform HTTPS.
- Mirrors notes, PDFs, sidecars, compatible attachments, and small cover thumbnails (used to list cloud-only notes before download); supports incremental change feed/page tokens, download-on-open or automatic, automatic/periodic/manual checks (1/3/5/15/30 min or manual), Wi-Fi only, push/pull/fetch, encrypted-vault opaque handling.
- Ordinary Drive files are **not** additionally end-to-end encrypted by Polars; use format-2 vaults or OpenPGP for client-side confidentiality. Disconnect revokes the refresh token, clears local state/covers, and leaves Drive files.

### Nextcloud, Filen, Dropbox, and WebDAV

Select a provider in Sync/Preferences → Sync service; each signs in separately and keeps its own credentials/records.

| Provider | Setup / auth | Storage location | Notes |
| --- | --- | --- | --- |
| Nextcloud | Server URL, username, app password (create under Nextcloud → Settings → Security → Devices & sessions); HTTP Basic over HTTPS | `Polars` under account root | **Accept https only** default; plain HTTP requires explicit confirmation and exposes credentials/notes. Credentials in `nextcloud_secure.xml` (`SecureBlob` AES-256-GCM via AndroidKeyStore key). |
| WebDAV | Full folder URL as sync root, username, password; Basic over HTTPS | Supplied folder URL | Same HTTPS-only default/explicit HTTP warning and `SecureBlob` (`webdav_secure.xml`); operator controls storage. |
| Filen | Email/password + optional 2FA; client-side key derivation (PBKDF2-SHA512 for legacy auth v2, Argon2id for auth v3 via Bouncy Castle) | `Polars` under account base folder | Filen AES-256-GCM client-side encryption for names/metadata/chunks; API key/master keys/session in `filen_secure.xml`; server sees encrypted payloads + account metadata. |
| Dropbox | Browser OAuth 2.0 PKCE S256 with public app key; paste short-lived code back, exchange refresh token + account email | `Polars` at account root | No Dropbox SDK; refresh token/email in `dropbox_secure.xml`; platform HTTPS. |

Providers without Drive change feeds relist folders and identify versions by Nextcloud ETag, Dropbox `rev`, Filen UUID, plus content hashes/byte comparison; they upload no cover thumbnails and keep no remote revision history, so conflict comparison downloads the current remote copy. Ordinary files on Nextcloud/WebDAV/Dropbox are not additionally E2E encrypted by Polars; Filen supplies its own client-side encryption. All providers move vault ciphertext/opaque entries unchanged.

## Desktop companion (Linux) live sync

- Direct device-to-device LAN (or USB `adb reverse tcp:42317 tcp:42317` with `127.0.0.1`) connection; no cloud relay.
- **Identity:** each side generates RSA-2048 self-signed X.509 certs (SHA-256 with RSA, ~10-year validity, localhost SANs) in in-memory PKCS12; SHA-256 fingerprints shown as colon hex.
- **Transport:** mutual TLS only (TLS 1.3/1.2 when supported); no plaintext socket. Trust-on-first-use + random 6-digit pairing code; companion certificate fingerprint pinned persistently (`companion_pins.json` + Room device store). Replacing a cert requires forget/re-pair; unknown/stale pins are refused.
- **Framing/liveness:** JSON frames over mutual TLS with per-connection sequence numbers, 20 s heartbeats, 60 s silence timeout, exponential backoff (2/5/15/30 s).
- **Authorization/grants:** paired companion sees only files/folders explicitly granted (folder grants cover subtree; tri-state partial folder UI). Unshared paths are omitted and rejected; create/delete requests require user approval. Multiple companions remembered, one active, rename/edit/switch/forget; forgetting removes pin/address/grants.
- **Live document sync:** host-authoritative engine exchanges framed ops for committed and live strokes, page styles, text boxes, tables, images, audio, markups, page add/remove, room edits, viewport state, file creation, file links, deletions; live stroke samples stream during drawing while committed versions/op journals catch up after disconnect. Stale base versions get `resync`; writes are temp+rename validated; local-only inversion flags stripped from served bytes. Encrypted vault files remain opaque ciphertext + marker.
- **Dormant legacy HTTP snapshot core:** `ShareServer` also contains a TLS-only `/api/*` bearer-auth/ETag/range/per-file-lease surface (128 MiB PUT cap, mDNS `_xnoteshare._tcp`, auth-failure delays); not exposed through current UI. Protocol notes live in `docs/share-sync.md`.

## Local-network Cast

- Enable **Cast** before use: tab bar **+** menu or **Preferences → Toolbar → Selection and tab bars**; then press **Start** in the Cast popover (shows LAN address and viewer count; choose **Page** or **Screen**).
- Starts an on-device plain HTTP/MJPEG server bound to the phone's LAN address, port 8000 or next free port, only while Cast is on; stops when disabled or editor retires. No mDNS/directory; share the displayed URL.
- **Page** serves the current rendered page; **Screen** serves the live screen area outside chrome. Live strokes are captured and composited during drawing for paged notes and infinite canvases (infinite screen capture paints both GL layers before window chrome). Capture skips idle frames, overlaps background JPEG encoding, sends reusable buffers at 1280 px long edge with adaptive JPEG quality, reuses cached still-page render, uses buffered socket writer/no-delay TCP.
- **Security:** unauthenticated plain HTTP on the LAN. Anyone on that network with the URL can watch; use only on trusted networks, choose Page/Screen consciously, and press Stop when finished. Frames are memory-only; `tray.json` keeps only the Page/Screen mode. Encrypted folders are decrypted on-screen while open—avoid casting sensitive content.

## Encrypted folders (vaults)

- Create from explorer/Home `+` → **New encrypted folder**. Current releases create **format 2**; legacy **format 1** remains readable.
- **Password/key hierarchy:** Argon2id (Bouncy Castle 1.3) with 16-byte random salt; default 64 MiB memory/3 iterations/1 lane; accepted header bounds 8,192–262,144 KiB, 1–16 iterations, 1–4 lanes (values outside bounds rejected before stretching). Password-derived KEK wraps a random 256-bit data key with AES-256-GCM; header magic `XNV1`, version, KDF cost, salt, nonce, wrapped key, version-bound AAD (`xnotes-vault-header-v1`/`v2`). Only the data key stays in `VaultSession` memory while unlocked; lock zeroes it.
- **File contents:** AES-256-GCM random 96-bit nonce + 128-bit tag, AAD `xnotes-vault-file-v1`, envelope magic `XNE1`; legacy files without envelope pass through for import and seal on next save; auth failures reject before plaintext release.
- **Format-2 filenames:** deterministic AES-256-GCM-SIV (RFC 8452) under per-directory key derived by HMAC-SHA256(data key, stable 128-bit dirId). Files `xf.<base32 nonce>.<base32 ciphertext>`; folders `xd.<hex dirId>.<base32 nonce>.<base32 ciphertext>`; dirId authenticated as AAD so children names stay bound when moved/renamed; conflict suffixes carried in extra `.s<base32>` tokens decoded to visible `(Device)`/numbered suffixes. Lower-case base32/hex for case-insensitive SAF/sync.
- **Virtual view/plaintext:** unlocked notes use private `filesDir/vaultwork/` working files, overwritten with zeros and deleted on lock/close (`secureDelete`/`secureDeleteTree`). Vault notes excluded from link/RAG indexes, recents, pins, Trash metadata, on-disk view state; format-2 vaults cannot be nested. Deletions remove encrypted entries directly.
- **Metadata leakage:** root vault folder name, `.xnotes-vault` marker, tree shape, entry counts, sizes, timestamps, and deterministic equality of unchanged names remain observable to storage/sync. Format-1 also exposes original plaintext names. No password recovery; losing password loses data permanently. Zeroization is best-effort on managed runtimes/flash.

## OpenPGP notes

- **Preferences → Security** manages keys via Bouncy Castle locally; no keyserver/auto lookup.
- Keys: Ed25519 signing + Curve25519/X25519 encryption; armored secret keys stored in `filesDir/pgp/`, encrypted with AES-256 and iterated S2K count `0x96` (~720k SHA-256 iterations) under the key passphrase. UI requires ≥8 chars for new keys; imported keys may lack passphrase.
- Export: chosen note is signed (SHA-512) + encrypted (AES-256 with integrity/modification detection) to a recipient public key, literal filename preserved; original unchanged. Import (**Import encrypted note** in Home `+`) requires trusted/imported verification key, verifies integrity+signature before returning plaintext; tampered/mismatched messages return generic errors. Decrypted buffers zeroed best-effort. Keys/files leave device only via picker/share/sync you invoke.

## Privacy and local-first design

- No Polars accounts, ads, analytics, first-party telemetry, or Polars relay/server. Notes stay on device unless you invoke optional network features (updates, sync, companion, Cast, LLM, model/package downloads) or export/share.
- **Network destinations:** GitHub Releases (updates and pinned `Sponka-Math-Models` handwritten-maths models: TexTeller 3.0 default, pix2text-mfr 1.5, PP-FormulaNet-L 1.0), Hugging Face (pinned `Xenova/whisper-tiny` speech-to-text model only), Google Drive OAuth/API, Nextcloud/WebDAV, Filen, Dropbox, PyPI/CDN (allowlisted Python packages), LLM provider endpoint (including a configured custom handwritten-math LLM endpoint), ML Kit model services/Google SDK diagnostics, paired LAN companion, LAN Cast browsers. See README/PRIVACY for data per destination.
- **Bundled third-party SDK caveats:** ONNX Runtime 1.30.0 still bundles a telemetry initializer/Android client (`ai.onnxruntime.telemetry.*`); Polars calls `OrtEnvironment.setTelemetry(false)` at app start to opt out, but the provider/runtime remain in the APK. Speech-to-text inference is local; temporary dictation PCM is deleted immediately after conversion. ML Kit Digital Ink brings Google ML Kit/Firebase/data-transport components that may send diagnostics/model requests; Onyx BOOX SDK is closed-source and adds manifest permissions/possible unknown behavior (Polars invokes only its pen helper on BOOX hardware). These are disclosed in `PRIVACY.md`/`SECURITY.md`; a hardened build removing/disabling them is a build-level choice.
- **App-private data:** settings/config, caches, session/tab working files, thumbnails, PDF/image temp files, downloaded models, Python engine/package/sandbox working copies (`python_notes/`), local SQLite indexes (`llm_rag.db`, `note_links.db`, `note_keywords.db`), logs/sync state, vault work, keys, companion DB/certs. Most are excluded from backup; see below.
- **LLM API keys:** private `latex_ai.xml` for named LLM profiles; custom handwritten-math key in `math_llm_secure.xml` encrypted with AndroidKeyStore AES-256-GCM (`SecureBlob`); neither is included in settings backups or Android backup. LLM profile definitions, custom math URL/model/prompt, and VLM tool policies are ordinary `config/` preferences without keys and may be included in settings/Android backups. Custom LLM `http://` endpoints outside the local network are unencrypted and show a warning; selecting Custom LLM API sends rendered handwriting PNGs and prompts to the configured endpoint.
- **Speech-to-text privacy:** dictation and transcript recognition run fully on-device with the optional size/SHA-256-verified Whisper Tiny model; no audio, recordings, or transcript text is sent to model hosts or any third party. Dictation temporary PCM (`cache/dictation/`) is deleted immediately after conversion/cancellation/failure/app stop. Existing note recordings stay permanently stored and unchanged by transcription; a completed transcript is saved on its audio item in the note/canvas manifest (and cached for the session), follows that note's storage/sync/encryption/backup rules, and is replaced if you transcribe again.
- **Python code and VLM tools:** local in-process execution under Android sandbox + Python path guard (not an OS jail); per-tool Allow/Ask/Deny gate (default Ask) shows arguments and Python code before execution; Deny returns refusal. Approved tool results/Python outputs may be sent to the configured LLM provider. Runtime packages come only from the allowlisted PyPI catalogue with HTTPS-only hosts, `py3-none-any`, SHA-256 and archive checks. See [Python Notebook](python-notebook.md) and [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md).

## Android backup and settings backups

### Android Auto Backup / device transfer

`backup_rules.xml` and `data_extraction_rules.xml` use an explicit allowlist of only:

- `filesDir/config` (portable app settings/UI metadata, profile definitions without keys, recent/pin/folder-view metadata)
- imported `fonts/`, `templates/`, `stamps/`, `theme/`
- panel placement prefs `zoombar.xml`, `pencilcase.xml`

Everything else is excluded by omission, including built-in Internal storage notes (`getExternalFilesDir(null)/Notes`), `vaultwork/`, `pgp/`, `share/`, `note_thumbs/`, `session*/`, `tab-sessions/`, `pdfsrc*`, `noteimg*`, `savetmp*`, `batchpdf*`, `port*`, `pdfexport/`, `pdfcommit/`, `recordings/`, `addons/`, `python_notes/`, `llm_rag.db`, `note_links.db`, `note_keywords.db`, `noBackupFilesDir/sync*/`, cloud credential prefs, `latex_ai.xml`, `math_llm_secure.xml`, `companion.xml`, `note_tabs_workspace.xml`. Downloaded math models live under `addons/math-ocr/models/<id>/` and the optional speech model under `addons/speech/whisper-tiny/`; both are excluded by the `addons/` omission. Transient dictation audio lives only in `cache/dictation/` and is deleted immediately after local conversion/cancel/failure/app stop. Disable Android backup/device transfer in system settings to prevent even allowed settings/assets from leaving.

### Portable settings backup ZIP

- Preferences → Device → **Export settings / Import settings**.
- Contains `settings.json` (every app preference) + imported fonts/templates/stickers/code theme/appearance assets.
- Device-bound state is left out on export and kept on import: notes folder URI, pins, recents, per-folder views, window/session flags, onboarding/notification flags, local state.
- **Never included:** notes/PDFs/audio, encrypted folders/vault data, API keys/LLM profile keys, Drive/Nextcloud/Filen/Dropbox/WebDAV tokens/passwords, PGP private keys, companion pairing/TLS secrets, Python installed packages/sandboxes.
- Import validates entry paths, merges preferences, applies live (including sync cadence, tabs, page setup, theme) and updates `SyncEngine`. Imported code theme stays until reset.

## Automatic updates and releases

- **Check GitHub Releases** (`api.github.com/repos/ResendeGHF/polars-notes/releases/latest`) on launch when **Automatic updates** is enabled (default on), or manual **Check updates** in About. At most once per process.
- Compares dotted numeric `versionName`; when equal, parses advertised build `versionCode` (`Version code: <N>` in release body or trailing `(<N>)` in title/github release) and offers refresh only if strictly higher than installed `packageManager.versionCode`.
- Downloads first `.apk` asset over HTTPS (redirect chains allowed, cap 300 MiB) to `cache/updates/` with filename including advertised versionCode; verifies package name and advertised versionCode before offering installation via `FileProvider` + Android package installer. If "install unknown apps" is needed, opens Settings and resumes pending install.
- Official APKs are GitHub Releases only and signed with the release key; Android enforces update signature continuity. For stronger verification compare `apksigner verify --print-certs`/`keytool` SHA-256 fingerprint with `SECURITY.md`. Release workflow details, versionCode-only refresh rules, signing key rules, and repository secrets are in `SECURITY.md`.
- Local helpers: `python3 scripts/bump_version.py --help` updates versionName/versionCode/README version line; `python3 scripts/release.py --help` validates changelog/version and pushes tags or versionCode-only refresh.

## Help and resets

- **About → Interactive tutorial** launches the expanded guided tour on temporary practice files (discarded at finish; preferences restored).
- **About → Wiki** opens this documentation; action links open Preferences, setup guide, or tutorial.
- **About → Open-source licenses** lists bundled libraries, community credits, notices, and full licence texts grouped by app/community/libraries/fonts/native/data/platform; read locally.
- **About → Tutorial & setup** can replay the setup guide; setup changes settings only.
- **Preferences → Device** has per-page reset and **Reset everything** (preferences only; notes/files stay).
- **About** links to the GitHub repository for bugs/feature requests; report vulnerabilities privately via GitHub Security Advisories as described in `SECURITY.md` (never include vault passwords/API keys/personal notes).
