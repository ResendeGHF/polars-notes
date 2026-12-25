# Sync, security, backups, and updates

## Google Drive sync

- Optional and off by default; connect from **Sync → Connect Google Drive**.
- Polars uses the **`drive.file`** scope: it sees only files it creates and stores notes directly in your personal Drive with **no Polars relay**.
- Sync choices: download new notes when opened or automatically; interval checks; Wi‑Fi-only transfers (Preferences → Sync).
- If a note changes on two devices, Polars asks which version to keep instead of overwriting. Sync status, recent changes, space use, and required actions appear on the Sync page.
- Disconnecting leaves notes on the device and deletes nothing from Drive.
- Encrypted-vault notes are excluded from local RAG embedding/link indexes; vault files sync as opaque encrypted files.

## Desktop companion

- Shares notes over the local network over mutual TLS.
- Enable in Sync; pair with the 6-digit code shown by the companion; choose which files it may see.
- Optional LAN-only sharing/recording tools requiring no account.

## Encrypted folders (vaults)

- Create from the explorer; note contents and file/folder names are encrypted on disk and in sync.
- Password cannot be recovered if forgotten. Locking wipes temporary plaintext working files; unlock to open/create notes inside.
- Vault names are obfuscated and vaults sync as opaque files.

## OpenPGP notes

- **Preferences → Security** manages OpenPGP keys.
- Export a note as a **signed and encrypted** copy; import encrypted notes from others with **Import encrypted note** from the file menu. The original note stays unchanged.

## Privacy and local-first design

- No Polars accounts, ads, analytics, or telemetry.
- Notes stay on device unless you enable sync/companion or export them.
- Android system backup and settings backups include only settings and allowlisted appearance assets; notes, encrypted folders, and secrets/credentials are excluded. Local plaintext indexes such as the link graph and the normalized keyword/name search index are excluded too; the graph is rebuilt from note files when notes are opened and when Graph refreshes, and keyword search rebuilds from folder metadata sidecars when needed.
- API keys live in a private key store and never enter settings backups.

## Settings backups

- Export/import in Preferences → About/backups or **Settings backup** controls.
- Portable zip contains `settings.json` plus imported fonts, templates, stickers, code themes, and allowlisted appearance assets; every app preference is included.
- Device-bound state is left out on export and kept on import: notes folder, pins, recent files, per-folder views, window/session flags, onboarding state, notification flags, and device-local state.
- **Not included:** note data, encrypted folders, API keys/LLM profile keys, Drive tokens, PGP private keys, companion pairing secrets.
- Import applies restored preferences live (including sync cadence, tabs, page setup, theme) and updates `SyncEngine`.

## Automatic updates and releases

- **Check GitHub Releases** on launch when **Automatic updates** is enabled; manual **Check updates** button in About.
- Compares release versionName; when names match, compares advertised build versionCode (`Version code: <N>` in release body or trailing `(<N>)` in title) against installed package versionCode, so a versionCode-only refresh can be offered without a new version tag.
- Downloads the first `.apk` asset over HTTPS (capped 300 MiB) to cache/updates/ using a name that includes the advertised build code; verifies package name and versionCode before offering installation.
- Install uses Android package installer; if “install unknown apps” permission is needed, opens Settings and resumes.
- Releases are GitHub Releases only, signed; automatic checks run at most once per process.

## Help and resets

- **About → Wiki** opens this documentation; **About → Interactive tutorial** launches the guided hands-on tour on temporary practice files.
- **Preferences → Device** has **Reset everything**; page resets restore only that category's defaults.
- **About → Tutorial & setup** (via Wiki links) can replay the setup guide; setup only changes settings, never notes.
- **About → Open-source licenses** lists bundled libraries and licence texts.
- **About** links to the GitHub repository for bugs and feature requests.
- Use the search field at the top of Preferences to find settings by name or description.
