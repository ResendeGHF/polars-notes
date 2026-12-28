# Security & Performance Audit Remediation Plan

Status legend: **Done** (implemented and covered by tests/build), **Partial** (safe first pass
landed; follow-up noted), **Operator** (requires credentials/keys outside the repository).

## Security & Privacy

| # | Finding | Status | Implementation |
|---|---------|--------|----------------|
| 1a | Companion host engine reachable before pairing / stale grants | Done | `HostEngine` authorization gate, `CompanionService.route` verifies live TLS peer + paired state, `DeviceGrants.clear()` on every dial/disconnect/stop, grants activated only after verified pairing, `PairingClient.isVerifiedFor` |
| 1b | `hello_ack` / `pair_result` trusted remote fingerprint | Done | Pin lookup uses only TLS-observed `peerFp`; mismatched claimed fingerprint fails pairing; live client pin updated after pairing |
| 3 | XML DTD/entity hardening | Done | Shared `HardenedXml` factory (DOCTYPE disallowed, external entities/DTD/XInclude off, secure processing) used by `FlowXml`, `SvgReader`, `MarkupsXfdf` |
| 4 | Unbounded archive/import extraction | Done | Shared `BoundedZip`/`BoundedInput` limits (entries, per-entry, total, compression ratio) across `.pnote`, `.pcanva`, `.sdocx`, nested sticky archives, settings backups, Reader imports, template packages, vault headers, key imports |
| 5 | Android backup leaks note/folder metadata | Done | Removed `config/` from backup/transfer rules; metadata stores and PDF export store moved to `noBackupFilesDir`; `settings.json` no longer backed up |
| 6 | `enc:` sentinel plaintext, vault tasks in calendar/backups | Done | Versioned `tx1:` envelope with legacy decrypt; vault task note IDs and queue IDs encrypted; vault tasks denied calendar sync in store, UI and push; omitted from exports/backups |
| 7 | Unauthenticated Cast HTTP / stale frame | Done | Per-session random token required on `/`, `/ping`, `/stream`; constant-time check; GET-only; stream lifetime cap; frame cleared when not streaming; Cast stops in `onStop`; loopback TLS/side note |
| 8 | Python sandbox fail-open / thread bypass | Done (in-process hardening) | Fail-closed `_safe_path`, guard propagated to worker threads, code-location based library/importer trust, `io.FileIO`, `os.system`/process APIs, `ctypes` and Java/Chaquopy imports blocked for user code. True hostile-code isolation still requires process/WASM sandbox. |
| 9 | Imported settings can redirect stored LLM keys | Done | Endpoint/provider/math URL changes clear affected stored keys before applying; bounded ZIP import; endpoint diff message behavior remains conservative |
| 10 | Global cleartext + credentialed redirects | Done | `cleartextTrafficPermitted=false` base config (loopback exception); VLM/Math endpoints disable redirects and cap bodies; public HTTP math endpoints rejected; update downloads restrict HTTPS GitHub hosts |
| 11 | Plaintext LLM keys / Drive refresh token | Done | `LatexAiKeys` migrated to `SecureBlob`; Drive refresh token stored through `SecureBlob` in `sync_secure` and legacy plaintext rewritten |
| 12 | Update APK signer/digest verification | Done | Package/version + signer certificate continuity against installed app + optional SHA-256 release digest; cached APK revalidated; redirect host allowlist |
| 13 | AppStorageDocumentsProvider path confinement | Done | Canonical path checks, segment/display-name validation, root/source guards, separator-safe child checks |
| 14 | Vault/PGP unbounded decryption | Done | Ciphertext/plaintext/key size caps, compression-layer depth cap, secure zeroing retained |
| 15 | Spoofable task intents / exported boot receiver | Done | Per-install random navigation token required on task intents; boot receiver accepts only declared system actions |
| 16 | Latent share server / OpenTabs vault leaks | Done | ShareServer authenticates before reading bodies and uses bounded worker pool; TLS threat-model comment corrected; tab sessions refuse vault notes and legacy vault tab sessions are securely purged on lock |
| Low | Notifications/clipboard/logs/raw HTML/link/filename/KDF | Done | Private notification visibility with redacted public versions; sensitive clipboard flag; logs redacted/gated; Markdown raw HTML sanitized with safe inline allowlist; Wiki restricted to HTTPS wiki/about:blank; export filename sanitized; task backup PBKDF2 raised to 600k with key byte wipe |

## Performance & Responsiveness

| # | Area | Status | Implementation |
|---|------|--------|----------------|
| P0-1 | Paged eraser scans + sync repair | Partial/Done | Per-gesture spatial grid for eraser candidates, in-place removal, coalesced per-page repair scheduling, allocation-free rect distance and stroke accessors |
| P0-2 | Selection transform preview | Done | Stroke selections preview through a render-space affine (SVD decomposition through the axis-aligned renderer) and bake geometry once on pen-up; cancel leaves items untouched |
| P0-3 | Flow relayout + TextPaint cache | Partial | Paragraph shape/line caches retained, prune no longer scans every layout, cached TextPaint per thread, multi-entry layout/metrics caches, precomputed page math lines, no global measurer lock |
| P0-4 | Ink sample boxing / simplify/tessellation | Partial | Hot sample path primitive accessors and primitive `setTip`, allocation-free simplification mask + `retainSamples`; moving simplification/tessellation fully off-main remains |
| P0-5 | Front-buffer wet pad allocations | Partial | Growth fixed for run pieces; reusable slice buffers/lambda coalescing remain |
| P0-6 | Highlighter O(H×items) per frame | Done | Per-page highlighter plan cached by view generation with candidate tapes/stickies; indexed loops |
| P0-7 | `rowRanges()`/page geometry per frame | Done | Cached row ranges, origin, visible rect, visible page list, cache band; prefetch/math scans throttled to band/generation/zoom changes |
| P0-8 | Screenshot/selection PNG on main | Partial | Clipboard PNG encode moved off main with main-thread publish; bitmap rendering itself still needs snapshot+worker pass |
| P0-9 | Paint hot-path allocations/autosave | Done | Cached canvas/paints/xfermodes/scratch rects, primitive fill stack step, dirty-layer PNG reuse + old file cleanup, background snapshot/encode, shader checkerboard, cached view paints, off-main snapshot-rendered layer thumbnails |
| P0-10 | AndroidRenderer per frame / per blit allocations | Done | Reusable frame renderer with `bind`, scratch Rect/RectF/Path |
| P1-1 | Cache worker FIFO priority | Done | Priority queue executor; sharp viewport runs urgent ahead of prefetch |
| P1-2 | Infinite structural ordering/meshing | Partial | Incremental order map append fast path; next: incremental z updates and async meshing |
| P1-3 | Infinite GL scene allocations | Partial | Reusable mat2 uniform scratch; remaining per-frame Rect/Rgba/Deferred allocations tracked |
| P1-4 | Shape/connector/layer geometry checks | Done | Shape geometry/local paths and connector route/body/paths/bounds cached by geometry key; layer lookups no longer allocate lambdas/Layer instances |
| P1-5 | Paged image/SVG sync decode | Partial | Raster images request off-thread decode on cache miss and repaint when ready; SVG slice rasterization still needs async worker |
| P1-6 | Autosave snapshots/full bundle re-encode | Pending | Structural sharing / incremental canvas asset reuse |
| P1-7 | Math scans/text measurer churn | Partial | Cached paints/metrics/layouts and page math lines; debug overlay math prefetch throttled with band |
| P1-8 | Infinite overlay/minimap | Pending | Batch minimap, shader lift transforms, cache uniform locations beyond map |
| P1-9 | Overlay/remote stroke allocations | Partial | Remote live strokes append into a persistent Stroke instead of rebuilding sample arrays every frame; selection chrome cache remains |

## Verification

- Unit suite (`./gradlew testDebugUnitTest --offline`) passes after each committed batch.
- Signed commits kept on `android-downstream`; version remains `1.0.04` (`versionCode` 109).
