# Polars privacy policy

- **Applies to:** Polars for Android (fork version 1.0.00 and later, unless a later release publishes a replacement policy)
- **Last updated:** 22 December 2026

Polars is a local-first handwriting, PDF, mathematics, and technical note-taking application. The Polars project does not operate an account system, advertising network, analytics service, crash-reporting service, or first-party cloud backend. We do not sell, rent, or share personal information, and the app does not send us your notes, usage history, or device identifiers.

Some features are optional and communicate directly with third-party services or include third-party software development kits (SDKs). Those services and SDKs have their own privacy practices, summarised below. This policy explains what Polars itself stores and sends, and which third parties are involved when you choose to use those features.

## 1. Data kept on your device

### Notes and attachments

Polars reads and writes notes only in the notes folder you select through Android's Storage Access Framework (SAF), plus the app's own private storage. Notes are stored as ordinary `.pnote` paged documents and `.pcanva` canvases, along with PDF files, images, audio recordings, imported templates, and exported files you choose to create there.

Inside your notes folder, Polars keeps hidden helper data in `.xnote/`:

- `.xnote/colors.json` and `.xnote/color-names.json`: item colours and colour names
- `.xnote/pins.json`: pinned items
- `.xnote/metadata.json`: user-authored note abstracts and keywords
- `.xnote/templates/` and `.xnote/note-templates/`: templates and reusable notes
- `.xnote/syncignore`: local exclusions for Google Drive sync
- `.xnote/trash/`: deleted items retained on the device and excluded from Drive sync

These files sit alongside your notes and are not sent to the Polars project. If you enable a sync feature, the files in the chosen folder are handled as described in the relevant section below.

### App-private storage

Polars also stores the following in its Android app-private storage:

- Settings, preferences, toolbar/workspace configuration, recent items, pins, folder views, and UI state
- Imported fonts, code themes, sticker library, templates, and settings-backup archives
- Page render caches, thumbnails, temporary import/export files, and autosave/session recovery data
- Temporary working files for notes opened from an encrypted folder (`vaultwork/`)
- OpenPGP public and passphrase-wrapped private keys (`pgp/`)
- Encrypted-folder markers/headers and encrypted notes, sidecars and assets in the user-chosen folder; in format-2 encrypted folders file and folder names are encrypted and obscured as lower-case base32/hex opaque entries, while legacy format-1 folders keep their original plaintext names with encrypted contents. Decrypted working data remains in private `vaultwork/` only while unlocked and is overwritten and deleted on lock/close
- Google Drive OAuth tokens and sync bookkeeping under no-backup storage
- Companion TLS identity, certificate pins, device/grant records, sync versions, and journals
- Local LLM retrieval index (`llm_rag.db`), cached text extracted from page images, and cached local image summaries
- LLM API keys in private SharedPreferences (`latex_ai.xml`), excluded from backups and settings exports
- Downloaded handwriting-recognition models and the optional handwritten-maths model

Polars' encrypted-folder design follows the open design approach popularised by Cryptomator (obscured file and folder names plus authenticated encrypted contents). The formats are not interoperable: Polars uses its own vault format and does not open Cryptomator vaults directly. No Cryptomator code, binary, account or service is included or contacted; the implementation is independent Polars code credited in `CONTRIBUTING.md` and the in-app license browser.

Android may include some app-private data in operating-system cloud backup or device-to-device transfer if you have enabled those services. Polars excludes `vaultwork/`, `pgp/`, `note_thumbs/`, `session/`, `session-b/`, and `latex_ai.xml` from Android backup and device transfer. Other settings and imported assets may be copied by Android to your chosen backup provider, which is typically Google. You control Android backup separately in system settings.

### Microphone and audio

Polars requests microphone access only when you start an audio recording and records only while recording is active. A recording is saved inside the note or in the notes folder you selected. Polars does not upload recordings unless you explicitly share them or enable synchronization of the folder containing them.

### Device permissions

Polars' own code requests:

- `INTERNET` for the optional functions described below
- `RECORD_AUDIO` for note recordings
- Foreground-service permissions for recording, PDF export, Google Drive sync, and companion sync
- Notification permission for foreground-service and sync/update notices
- Network/Wi-Fi state, multicast, and wake-lock permissions for local-network sharing and transfers
- `REQUEST_INSTALL_PACKAGES` only to hand a downloaded update APK to Android's package installer after you choose to install it

Polars accesses the camera through Android's system camera/photo-picker flow rather than holding a direct camera permission. Files imported from other apps are read through Android's document picker or the share intent you invoke.

As explained under **Onyx BOOX SDK** below, the bundled proprietary SDK contributes additional manifest permissions that Polars' own code does not use.

## 2. Optional network features and third-party services

Polars works offline for local note editing. The following functions contact external parties only in the circumstances described. No central Polars server receives the data.

### GitHub Releases — application updates

Polars checks for updates at the GitHub Releases API for this repository and downloads an `.apk` release asset when a newer version exists.

- **When:** on launch if **Automatic updates** is enabled (default), or when you press **Check for updates**.
- **Data sent to GitHub:** the normal HTTPS request including your IP address and standard request metadata, plus a User-Agent identifying the app and installed version.
- **Data received:** public release metadata, release notes, and the update APK.
- **Not sent:** notes, account credentials, API keys, or local file names.
- **Third party:** GitHub, operated by GitHub, Inc./Microsoft Corporation, processes these requests under the GitHub Privacy Statement. Polars does not receive GitHub's server logs or your IP address.
- **Your control:** turn off **Automatic updates** in the About screen; manual checks still contact GitHub only when you press the button.

### Google Drive synchronization (optional)

If you connect Google Drive in the Sync screen, Polars signs in through Google OAuth 2.0 using the system browser, a loopback redirect on `127.0.0.1`, and PKCE. It requests only the `drive.file` scope. That scope lets Polars create and access files and folders that Polars itself creates or opens; it does not give Polars access to the rest of your Drive.

When connected, Polars:

- Uploads the contents of the notes folder you select to a folder named `Polars` in your own Google Drive (an existing legacy `xnotes` folder is renamed to `Polars` in place on the first sync). This may include `.pnote`/`.pcanva` files, PDFs, sidecar files (colours, pins, abstracts/keywords, templates, sync-ignore rules), and compatible attachments.
- Uploads a small cover image of a note's first page so the note can be listed on another device.
- Downloads changes made by your other devices and asks you how to handle conflicting edits or deletes.
- Sends Google your OAuth access/refresh tokens, API requests, and the device name recorded with uploads so conflicts can be attributed.
- Stores the account email/display name returned by Google, the refresh token, sync records, and logs in app-private no-backup storage on the device.

Files uploaded to Drive are not additionally end-to-end encrypted by Polars unless they are inside an encrypted folder. In a format-2 vault, contents (notes, sidecars and assets) and file/folder names are already encrypted on disk before upload; Drive and any other sync service see only opaque ciphertext entries plus the plain `.xnotes-vault` marker, the vault folder name itself, and ordinary filesystem metadata such as tree shape, entry counts, sizes and timestamps. Legacy format-1 vault contents are encrypted on upload but keep their old plaintext names. Google processes stored files and account data under the Google Privacy Policy and Google Drive terms. Sign-in and token exchanges are handled by Google.

Polars' use of information received from Google APIs adheres to the Google API Services User Data Policy, including the Limited Use requirements. Polars uses Drive access solely to provide the user-requested file synchronization feature, does not use Google user data for advertising, and does not sell or transfer it to third parties except as necessary to provide that feature or as required by law.

Disconnecting in the Sync screen revokes the refresh token to the extent Google accepts the revocation request, clears the local account/sync state, and leaves existing files in your Drive unchanged. To remove synced copies from Google Drive, delete the `Polars` folder or individual files through Google Drive; deleting local app data does not delete Drive copies. You can also revoke Polars' access from your Google Account permissions page.

### LAN and desktop companion synchronization (optional)

Polars can pair directly with a Linux desktop companion over mutual TLS on the local network, or over a USB cable using `adb reverse`. This is a direct device-to-device connection; the Polars project operates no relay or cloud service for it.

- **Data sent to the paired desktop:** only files you explicitly grant to that companion, together with their paths, sizes, versions, page/ink/text/table/image/audio/markup data, viewport/live-editing events, and the device nickname/certificate fingerprint used for pairing. Files inside an encrypted vault remain encrypted on disk; if you grant a vault folder, its entries and marker travel as opaque ciphertext files/folders and are not decrypted for companion editing.
- **Data stored locally for pairing:** companion name, address/port, certificate fingerprints, per-file grants, and sync versions/journals. Forgetting a companion removes its pin, grants, and remembered address.
- **Security:** TLS certificates and pairing codes authenticate the two devices. The desktop companion software is separate software not operated by the Polars project; its storage, logs, and privacy practices are controlled by whoever installed or supplied it.
- **Legacy HTTP sharing core:** the repository contains a dormant TLS-only local HTTP sharing service and protocol for explicit per-file policy sharing. It is not currently exposed through a user-facing switch. If enabled in a future build, it serves only files selected in the policy screen and uses the same locally generated TLS identity and bearer-token authentication.

If you use a third-party folder-sync tool such as Syncthing, Resilio, a NAS client, or a cloud-sync provider on the same folder, that tool reads and transmits your notes under its own privacy policy and settings. In format-2 encrypted folders, such tools copy only the marker, opaque encrypted file/folder names, and ciphertext contents; they can still observe the chosen vault folder name, tree structure, entry counts, sizes, timestamps, and unchanged-name equality. Legacy format-1 vaults expose their old plaintext names to those tools. Polars detects Syncthing's `.stfolder` marker and displays a warning because two sync systems operating on the same folder can conflict. Polars does not control or receive data from those tools.

### Optional AI / LLM / vision-model features

Polars lets you save named LLM profiles for Gemini, OpenAI-compatible services, Claude, or a custom OpenAI-compatible endpoint (for example a local Ollama, LM Studio, or llama.cpp server). AI features are user-invoked; Polars does not send data to any LLM provider unless you run one of these features.

Depending on the feature and settings, Polars may send the selected provider:

- Your prompt and the current chat history or rolling summary
- When you press **Name with AI** in a chat, the open note's title, the chat's current name, and a bounded excerpt of its recent conversation so that the background or selected model can return a short title
- Note text, selected paragraph/selection, titles, keywords, abstracts, and locally retrieved note chunks (RAG)
- Rendered page images or PDFs attached to chat, conversion, abstract generation, or trace-tuning requests
- Previously extracted page-image text/descriptions and image payloads retained in chat history, according to your token-saving settings
- The profile's API key in the provider's authentication header
- Standard HTTPS request metadata such as your IP address

The provider receives and processes this data under its own terms and privacy policy. For hosted services, that typically includes the operator of the chosen endpoint (for example Google for Gemini, Anthropic for Claude, OpenAI or another OpenAI-compatible host, or the operator of your custom endpoint). Providers may retain prompts and attachments according to their policies; check the provider's data controls before sending confidential, regulated, or unpublished material. Custom endpoints may be on your own network; if you configure a plain HTTP local endpoint, data on that connection is not protected by TLS.

Locally, Polars stores the RAG index and cached extracted text/summaries in app-private SQLite (`llm_rag.db`). Notes inside encrypted vault folders are excluded from RAG/indexing and link indexing. API keys are stored in app-private SharedPreferences and are excluded from settings exports and Android backups. Deleting a saved profile removes its stored key; named chats and their messages are held only in the active app session (cleared when switching to another saved document or when the process ends) rather than persisted to disk or uploaded to us.

### Handwritten-maths model download

The optional handwritten-maths model (pix2text-mfr 1.5) is downloaded from a pinned revision on Hugging Face when you choose to download it. Inference runs locally on-device with ONNX Runtime after download.

- **Data sent to Hugging Face:** requests for the model/tokenizer files, including normal HTTPS request metadata such as your IP address; Polars sends no note strokes or note content during the download.
- **Third-party terms:** Hugging Face processes those requests under its own privacy policy.
- **Local verification:** each downloaded file is checked against a pinned SHA-256 digest before use. You can delete the model from Preferences; recognition then falls back to the built-in structural method.

ONNX Runtime itself has separate telemetry behaviour described under **Microsoft ONNX Runtime** below.

### Optional Google ML Kit Digital Ink Recognition

Polars uses the proprietary **Google ML Kit Digital Ink Recognition** SDK for the optional handwriting-to-text feature. The ML Kit libraries are bundled in the APK; the app's ML Kit initializer may run at app startup. A language-specific recognition model is downloaded on demand the first time you use a language, or when you press Download in Preferences.

- **Handwriting processing:** selected strokes are passed to the ML Kit recognizer on the device for recognition. Polars itself does not send those strokes to Google or to the Polars project for recognition.
- **Network/Google processing:** model downloads, component checks, and Google SDK telemetry or diagnostics may contact Google. ML Kit and its bundled Google Android library and data-transport components may process technical information such as app/device details, usage/diagnostic events, and network metadata under Google's terms.
- **Third-party terms:** your use of ML Kit is governed by the Google APIs Terms of Service and Google ML Kit Terms of Service, and Google processes information under the Google Privacy Policy. Polars does not receive or control Google's telemetry.
- **Your control:** the feature is only invoked when you run handwriting conversion or download a model. Downloaded models can be deleted in Preferences. You can avoid the feature entirely and still use the rest of Polars.

### Proprietary Onyx BOOX SDK

Polars bundles three unmodified proprietary Android libraries from **Onyx International Inc.** (`onyxsdk-base`, `onyxsdk-device`, and `onyxsdk-pen`) to support low-latency stylus input on Onyx BOOX e-ink devices. These libraries are closed source, are not covered by an open-source licence, and remain the property of Onyx International. Their use is subject to Onyx's own SDK terms and privacy policy.

- **On BOOX hardware:** the app detects a BOOX device and uses the SDK's pen-input helper (`TouchHelper`, `RawInputCallback`, and related pen classes) to read raw Wacom digitizer stylus coordinates, pressure, eraser state, and timestamps, and to control the A2 e-ink waveform used for the live ink preview. No note content is intentionally sent to Onyx by Polars code.
- **On non-BOOX hardware:** Polars disables the Onyx pen path and does not invoke its pen helper; ordinary Android stylus input is used. The SDK libraries remain in the APK, however.
- **SDK contents and permissions:** because the SDK is proprietary and bundled unmodified, we cannot independently audit all of its behaviour. The SDK's manifest contributes permissions to the merged APK, including Wi-Fi state/change, Bluetooth, `DUMP`, `SYSTEM_ALERT_WINDOW`, read/write external storage, and wake-lock-related permissions. Polars' own code does not request runtime external-storage or overlay permissions or call the SDK's BOOX account, cloud, device-ID, or server API classes. The SDK bytecode does contain BOOX account/cloud/device-ID APIs and service endpoint strings, and may include internal logging or network functionality outside our control. Onyx's terms and privacy policy govern that SDK.
- **Your choice:** users who require a build free of proprietary or unauditable SDK code should not use the Onyx BOOX pen integration/build containing these libraries. Polars labels the SDK as proprietary in its in-app Open Source Licenses screen.

### Microsoft ONNX Runtime

The optional handwritten-maths and OCR inference path bundles **ONNX Runtime for Android** from Microsoft. ONNX Runtime is open source under MIT, but its Android package includes a Microsoft telemetry initializer (`ai.onnxruntime.TelemetryInitializer`) and Android telemetry client that are registered in the merged manifest and may initialize when the app starts.

Based on the bundled library code, ONNX Runtime telemetry can collect information such as the app package name and version, device manufacturer/model and Android/OS version, locale and time zone, network/battery/power status, and Android ID, and transmit it to Microsoft's telemetry endpoint. It does not receive your note strokes from Polars' telemetry code; inference itself is local. Polars does not currently disable this ONNX Runtime telemetry. This telemetry is controlled by Microsoft, not by the Polars project, and is governed by the Microsoft Privacy Statement and ONNX Runtime's terms. It may occur even if you do not use handwritten-maths recognition because the initializer is part of the bundled runtime. If you require a build with no ONNX Runtime telemetry component, use a build that excludes or patches that dependency.

### OpenPGP export and import

OpenPGP key generation, encryption, signing, decryption, and verification run locally with Bouncy Castle. Polars does not operate a keyserver and does not transmit keys or encrypted notes to us. Exported public/private keys and `.pgp` files leave the device only through the Android file picker, share intent, or sync features you explicitly use. Private keys are stored passphrase-wrapped in app-private storage, excluded from Android backups, and can be deleted in the app.

### Sharing, importing, and external apps

When you share a note/page, export a file, open a link, use **Translate/Search** on selected text, or send an encrypted/PDF/Samsung Notes file to another app, Android's share/open-with flow hands the selected data to the app you choose. That recipient app processes the data under its own privacy policy. Polars' read-only reader renders supported local documents in a scriptless Android WebView with file access and network loads disabled; clicking an external link or wiki link hands it to the chosen handler.

### In-app licence browser

The Open Source Licences screen is a local screen displaying bundled third-party notices and licence texts. It does not require a network request.

## 3. What the Polars project receives

The Polars project receives **no personal data from the app itself**:

- No account or sign-in with us
- No analytics, advertising ID, tracking SDK, or crash-reporting SDK controlled by us
- No collection of notes, usage statistics, device identifiers, or location
- No sale or sharing of personal information

Android debug logs generated by the app remain on the device (logcat) and are not automatically uploaded. Third-party SDK/service telemetry described above goes to those third parties, not to the Polars project.

## 4. Third-party privacy references

The following third parties may process data when you use the corresponding optional feature. Their policies are not controlled by the Polars project, and their policy names are listed without external hyperlinks here:

- **GitHub / Microsoft:** GitHub Privacy Statement — update checks and APK downloads
- **Google Drive / Google APIs:** Google Privacy Policy, Google API Services User Data Policy (including Limited Use requirements), Google Drive terms — optional Drive sync
- **Google ML Kit:** Google APIs Terms of Service, Google ML Kit Terms of Service, Google Privacy Policy — optional handwriting recognition and model downloads
- **Microsoft ONNX Runtime:** Microsoft Privacy Statement and ONNX Runtime terms — bundled optional local inference runtime telemetry
- **Hugging Face:** Hugging Face Privacy Policy — handwritten-maths model download
- **Your selected LLM provider:** that provider's privacy policy and data-processing terms — optional AI/LLM/vision requests
- **Onyx International:** Onyx BOOX SDK terms and privacy policy — proprietary BOOX pen SDK
- **Your desktop companion, backup provider, Syncthing/other folder-sync tool, or receiving app:** that operator's own policy and configuration

## 5. Retention, deletion, and your choices

- **Notes and local data:** remain on your device until you delete them in the app, delete the files/folder, clear app storage, or uninstall Polars. Trash retains deleted items according to the configured retention period. Uninstalling may not delete notes stored in a user-selected shared folder.
- **Encrypted vault data:** deleting a vault folder deletes its encrypted files and obscured entries; losing the vault password makes the data unrecoverable because Polars does not store the password or hold a recovery key. Locking wipes the in-memory key and private working files. Format-2 vaults encrypt both contents and names; legacy format-1 vaults remain readable with encrypted contents and their original plaintext names.
- **Google Drive:** disconnect in Sync to revoke the token and stop local syncing; delete the `xnotes` folder/files in Google Drive to remove remote copies; revoke account access in Google Account settings. Drive backups/version history are governed by Google's retention.
- **Companion sync:** Forget a companion to remove its pin, address, and grants locally; the desktop companion manages its own copies and data.
- **LLM profiles and keys:** delete a profile in Preferences to remove its saved API key; deleting app data removes all local profiles/keys. Requests already sent to a provider are governed by that provider's retention controls.
- **Downloaded models:** delete handwriting models or the handwritten-maths model in Preferences to reclaim local storage; ONNX Runtime/ML Kit SDK behaviour remains governed by their own terms.
- **Android backups:** disable or manage backups in Android system settings; Polars excludes its sensitive working/secret paths as described above, but backup providers retain their own copies according to their policies.

## 6. Changes to this policy

We may update this policy as Polars adds, removes, or changes features and third-party components. The updated version will be published in the repository's privacy document with a new “Last updated” date. Continuing to use a feature after an update means the current policy applies to that use.

## 7. Contact

Questions or privacy requests about Polars can be raised through the Polars project's issue tracker. Do not include confidential note contents or API keys in a public issue.
