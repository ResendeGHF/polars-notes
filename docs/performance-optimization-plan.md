# Canvas and paint performance optimization plan

This plan consolidates the audits of the paged note canvas, the infinite GL canvas and the
pixel-paint engine. Target devices are arm64-v8a phones/tablets where tile-based GPUs (Mali,
Adreno, PowerVR) make fill-rate, texture bandwidth, MSAA/stencil passes and per-draw state
changes expensive.

## Goals and guardrails

- Lower input-to-glass latency and reduce dropped frames during pan, pinch, selection, erasing,
  live ink, neon/highlighter drawing, paint strokes, fill and smudge.
- Lower peak memory and eliminate unbounded retention (tiles, previews, textures, caches).
- Prefer algorithmic fixes (spatial indices, tile-local operations, incremental updates) over
  micro-optimizations.
- Keep rendering quality, lossless layer data, undo/redo semantics, bundle compatibility and
  the Python/path/network/process sandbox intact.
- Validate every batch with `./gradlew assembleDebug testDebugUnitTest --offline`; measure on
  representative devices before claiming FPS improvements.

## Workstream A — Infinite GL canvas

| Priority | Item | Status | Notes |
| --- | --- | --- | --- |
| P0 | Fix wet-front-buffer capsule eligibility (`!ribbon.hasRails` made the capsule path unreachable after the second sample) and avoid copying unused rail arrays | **Done (first pass)** | `FrontInk`, `InfiniteEditor`, `ItemMesher.RibbonSlice.copyCenters`. |
| P0 | Remove unused EGL depth buffer/clear; skip fullscreen background shader for `PagePattern.NONE`; avoid per-frame callback-list allocation | **Done (first pass)** | `GlConfig`, `GlRenderer`. |
| P0 | Fix `TextureCache` eviction guard (visible textures were evicted), protect recent textures, coalesce token-tagged decodes and clear pending markers on failure/context change | **Done (first pass)** | `TextureCache`. |
| P0 | Avoid resetting static/lift/width/override uniforms on every `InkShader.begin` rebind | **Done (first pass)** | `InkShader`. |
| P0 | Zoom-aware tessellation/LOD: `DEFAULT_TOLERANCE` is pinned to 64× zoom; apply screen-error error budget and LOD to strokes, shapes, connectors, tape, stickies and vector images; remove huge-cull LOD skip where safe | **Done (first pass)** | `Lod` now has a zoom-spanning half-pixel tolerance ladder (0.5 content px at 1×, exact max-zoom tolerance only at deep zoom); direct-meshed items track their Lod level and refine/upgrade on zoom. Labelled text/SVG/drag-proxy paths remain on their own raster/coarse budgets; far-zoom huge-cull skip still open. |
| P0 | Cache uniform locations as int fields, avoid redundant `glUseProgram`/VBO/attribute binds, batch covers/masks/texture quads and reduce per-item rebinds | **Partial (first pass)** | Every shader now resolves uniform locations once into int fields (direct `glUniform*` calls); `InkShader.resume()` restores only the active program after ImageShader/CoverShader/GlowShader draws instead of re-sending view uniforms, rebinding the VBO and resetting attributes per item; committed-halo rebuilds skip the extra rebind/bind around the fullscreen composite. Batching cover/mask/texture quads remains planned. |
| P0 | Make wet translucent/highlighter/neon incremental (settled runs + damage-local tail blur) instead of whole-stroke O(N²) re-mesh/upload and full-bbox glow | Planned | `InfiniteEditor`, `CanvasScene`, `GlowShader`. |
| P1 | Damage-local front-buffer capsule drawing and avoid per-damage scans of all capsule segments; keep MSAA scratch resources pooled | **Done (first pass)** | Settled capsule runs are indexed into a 256 px spatial hash clamped to the session clip so each damage present visits only nearby runs (with stamp dedupe) instead of scanning the whole stroke; MSAA FBO/resolve pairs are pooled across resizes/strokes (capped at 4 entries / 12 MiB) instead of being deleted and recreated. |
| P1 | Batch minimap dots into one draw/cached texture; incremental dot cache; cache uniform locations | **Done (first pass)** | `MinimapShader` stages the panel, outlines and every dot into one per-frame vertex buffer (per-vertex colour) and submits a single draw call instead of one per dot (~250 calls/frame saved when full); uniform locations removed entirely from its shaders. Throttled dot cache still refreshes as before. |
| P1 | Fix `GeometryStore` dirty span coalescing, orphaned wet tail, growth/full-upload behavior and free-list complexity | **Done (first pass)** | Dirty uploads now track up to 8 coalesced byte spans per buffer instead of one min..max range (so scattered edits upload only changed slices), clear resets pending spans, the streaming wet/tail store is `orphanOnClear` to avoid driver stalls, and `SlotAllocator` uses primitive sorted free-range arrays with binary-search insertion instead of boxed ArrayLists. |
| P1 | Recycle/limit text and paint bitmaps after upload, stage large texture uploads, cancel stale paint flatten jobs, add paint texture LOD/mipmaps | **Partial (first pass)** | Skip obsolete queued paint flatten jobs in `InfiniteEditor`; bitmap recycling/upload staging and paint LOD still planned. |
| P1 | Extend uniform lift path to remaining item types; avoid overlay vertex copies per pointer sample; precompute deferred cover relations (avoid O(H×T) per frame) | **Partial (first pass)** | `CanvasScene` now precomputes the highlighter↔cover-paper relation once per content revision (tape bodies + sticky/math paper, respecting z-order and lifted exclusions) and shares immutable cover lists across deferred highlighters, removing the per-frame O(H×T) scans during normal playback; faded playback keeps the per-frame path. Remaining item-type lift coverage/overlay copy reductions still planned. |
| P2 | Reduce per-frame allocations (`Rect`, `Rgba`, `Deferred`, `FrameState`, `glowPatch` arrays), split revision dependencies and use incremental z order/batch mutations | Planned | `CanvasScene`, `InfiniteDocument`, `InfiniteCanvasView`. |

## Workstream B — Paged note canvas

| Priority | Item | Status | Notes |
| --- | --- | --- | --- |
| P0 | Skip unconditional soft-ink blit when the opaque sharp viewport frame already covers the viewport; keep scheduling soft caches | **Done (first pass)** | `CanvasView` page loop. |
| P0 | Highlighter plan rebuild was O(highlighters × items) via suffix scans/copies; build tape suffix positions in one linear pass | **Done (first pass)** | `CanvasView.highlighterPlan`. |
| P0 | Eraser grid used `paintBounds()` and forced StrokeEngine ribbon construction for every stroke; use `cullBounds()` (conservative superset) and exact tests on candidates | **Done (first pass)** | `InteractionController.EraseGrid`. Avoid repeated O(K·N) index lookup during scribble erase sort too. |
| P0 | Enforce `CacheBudget` across page ink/background/highlighter/wet/sharp surfaces; size caches to displayed pixels; avoid full background layer for plain ruled paper | **Partial (second pass)** | Preferences/automatic budget drives off-screen ink/bg/highlighter eviction; sharp-frame and wet-ink bitmap bytes now count toward the budget, the wet surface is released as a last step when idle, oversized wet surfaces (>8 MiB) are freed at pen-up, and plain colour/ruled pages already skip allocating a background surface via `hasPageBackground`. Displayed-pixel cache sizing still planned. |
| P0 | Fix sharp viewport full-page re-render/overdraw: clip soft pages under sharp rect, persistent sharp buffers, tile/strip re-rendering instead of full-page re-render on settle | **Partial (first pass)** | The soft page fill/background/ink/live pass is now clipped out of the opaque slid/scaled sharp-frame rect, eliminating full-page overdraw beneath a mostly overlapping sharp frame during pan/zoom; persistent sharp buffers and tile/strip settle re-rendering remain planned. |
| P1 | Dirty-rect live rendering on Skia fallback (avoid full `onDraw` per move); shrink/release wet surface after pen-up | **Partial (first pass)** | Wet-ink cache now exposes its byte size and releases surfaces larger than 8 MiB at pen-up (keeping small ones reusable), hooked on both normal commit and gesture abort; dirty-rect Skia fallback redraw still planned. |
| P1 | Add persistent per-page spatial index for tap/hover hits, selection, repair-region repaint and connector marks; remove linear `page.items` scans | Planned | Reuse `SpatialIndex` pattern. |
| P1 | Cache selected/lifted item bitmaps or use zoom-scaled `dragProxy` on paged overlay; avoid per-frame ribbon path rebuilds and `saveLayer` per frame | Planned | `InteractionController`, `Stroke.dragProxy`. |
| P1 | Cache worker epochs/nearest-first scheduling; split PDFium background raster from Skia ink work; skip stale results | **Partial (first pass)** | PDF/template background builds now run on a dedicated background executor (`CanvasState.runBackground` → `xnotes-cache-bg`) so slow PDFium rasters no longer block Skia ink page builds; urgent sharp-frame work still preempts normal cache tasks, prefetch stays nearest-first, and generation checks skip stale builds before encoding. Per-item queue epochs for dropping already-obsolete queued tasks remain optional. |
| P1 | Replace O(N) per-frame page scans (`visiblePages`, `cacheBand`, `currentPageIndex`, `pageIndexAtContent`) with binary search/cached row ranges; stabilize band caching | **Done (first pass)** | `relayout` caches per-row bounds; visible-page cull, cache-band prefetch/keep, current-page lookup and content hit testing now binary-search rows (and paginated hit testing only checks the drawable row) instead of scanning every page in a long vertical document. Verified against brute-force scans in `PageScanTest`. |
| P1 | Typing (`flowLifted`) caches a flow/typing layer or dirty paragraph band instead of repainting all visible flow/math each frame | Planned | `CanvasView`, `FlowPainter`, `MathRendering`. |
| P1 | `AndroidRenderer` scratch reuse: scratch Path for polygon/polyline draws, primitive save stack, inline `withSave`, pool renderers/avoid eager resources | **Partial (first pass)** | Reuse scratch Path for List/FloatArray immediate draws and primitive FloatArray save stack; `AndroidRasterSurface` now reuses one native Canvas/renderer per surface (resetting the saved base state per bind) and the image-invert Paint/ColorMatrix is lazy; remaining inline `withSave`/one-off renderer call sites still planned. |
| P2 | Thumbnail/export: recycle rotated source bitmaps, cache themed flow layouts, page-level thumbnail invalidation, off-main selection/screenshot rendering, coalesce content-change fan-out | **Partial (first pass)** | Rotated page/thumbnail renders and duplicated screenshots now recycle their source bitmaps, and selection/screenshot share images recycle the rendered bitmap after PNG encoding; themed flow layouts/page-level invalidation/off-main capture remain planned. |
| P2 | Reduce stylus sample allocations/page lookup; coalesce `FrontInk` tail copies; trim keep-warm redraw tail | Planned | `InteractionController`, `FrontInk`, `CanvasView`. |

## Workstream C — Pixel paint engine

| Priority | Item | Status | Notes |
| --- | --- | --- | --- |
| P0 | Remove unbounded `tileCanvases` map that pinned every tile bitmap ever touched (including COW history tiles); use short-lived/reused scratch Canvas | **Done (first pass)** | `PaintEngine.forTiles`. |
| P0 | `pick()`/`layerPixel()` no longer synchronously decode a tile per visible lazy layer; use loaded tile, sampled preview or base colour | **Done (first pass)** | `PaintEngine.layerPixel`. |
| P0 | Export flatten should not materialize hidden/zero-opacity/reference layers | **Done (first pass)** | `PaintEngine.materializeVisibleArtwork`. Still materializes visible layers under lock; next pass should snapshot and composite off-lock without retaining tiles. |
| P0 | Rewrite `fill()` tile-native: no full-canvas `IntArray`/layer materialization; capture only touched tiles | **Done (first pass)** | Bounded LRU tile-row cache + lazy COW tiles; no layer materialization or W*H array. |
| P0 | Refactor `renderCompositeBitmap` to snapshot metadata/tile maps under lock and composite outside lock without materializing all layers; skip unnecessary layers; stream/sampled fallback under memory pressure | **Done (first pass)** | Short locked snapshot of metadata/tile refs + open source-PNG descriptors (COW-copies active-stroke tiles), then off-lock compositing; lazy sources decode once per visible layer straight to export scale, falling back to coarser samples under memory pressure; clip masks/blends/references preserved without retaining materialized tile grids. |
| P1 | Rework save pipeline: longer idle debounce, per-layer commit/rebase instead of discarding on revision race, cropped-bbox PNG or tiled/sparse layer persistence, lower-zlib/streaming encode, avoid whole-bundle rewrite, fix size-only zip splice validation | **Partial (first pass)** | Autosave idle debounce is now 2 s; a revision race during encode commits the coherent snapshot checkpoint instead of discarding it, marks only unchanged layers clean (`markSaved` per-layer rebase), adopts the new source files, and lets the next autosave encode only changed/new layers; close paths retry until clean. Lazy-layer save blend now replaces source pixels (`PorterDuff.Mode.SRC`). Tiled/cropped persistence, streaming encode and bundle rewrite still planned; zip-splice validation now checks asset CRC-32 as well as name/size/STORED method so same-size changed assets force a full rewrite. |
| P1 | Stop mutating large preview bitmaps on every stroke sample; draw active layer from tiles/live overlay and cache a static-layer composite; avoid `saveLayer` for clipping where possible | Planned | Removes HWUI texture re-upload churn and N-layer full-screen blits. |
| P1 | Bound/optimize smudge: restricted patch bounding box, LUT/integer math, bulk tile reads/writes, bounded patch resolution or NEON/GLSL kernel | **Done (first pass)** | Tile-rect reads/writes now transfer each intersecting tile intersection in one `getPixels`/`setPixels` call, dab writes cover only the actually changed bounding box, the per-pixel sqrt/smoothstep falloff is a squared-distance LUT built once per brush softness, and `SmudgeMath` mix/deposit algebra eliminates repeated /255 and /overA divisions. (Brush size already caps at 400 px; native kernel remains optional.) |
| P1 | Make layer ops tile-sparse/background-safe (clear/duplicate/flip/merge/crop/lift); replace background-reference tile grid with overlay bitmap | **Partial (third pass)** | `duplicateLayer` shares immutable COW tiles, `clearLayer` drops state in O(1), and `flipLayer` mirrors each existing tile directly into destination tiles without allocating full-canvas source/destination bitmaps or a full grid (base-colour-only flips are a no-op). `mergeDown` no longer materializes the bottom layer (only tiles the top layer touches are loaded via `ensureTile`) and removes hidden/empty top layers without decoding either side; `cropLayerToSelection` rebuilds only tiles inside the selection bounds, decoding lazy source tiles only there, drops the old source PNG, and swaps the whole layer pixel state for undo/redo instead of materializing every tile. Background-reference overlay and lift optimizations remain planned. |
| P1 | Narrow engine monitor; move preview/tile repairs and PNG decoding off `onDraw`/`onTouch`; background decode/prefetch for strokes | Planned | `PaintEngine` decoded tile in `patchRemovedPreviews`/`pick`/smudge. |
| P1 | Lazy tile loading: one-pass ordered band decode, reusable decoder, avoid per-row decoder opens/full-image fallback; refine previews on demand/visible layers only | **Partial (first pass)** | Background tile jobs merge adjacent requested rows into a single multi-row band decode (walking PNG rows once per band instead of per 512px strip), reuse idle `BitmapRegionDecoder`s from a bounded 4-entry pool, and huge-layer materialization reuses one decoder across all row strips instead of opening one per strip; full-image fallback remains for unsupported encodings and preview refinement scheduling is unchanged. |
| P1 | Embedded canvas/paged paint rendering: cached flattened preview keyed by contentRevision, direct alpha/blend instead of per-layer `saveLayer`, skip `MathAnimPng.hasSpec` for paint layers | **Done (first pass)** | Embedded canvas previews were already cached per `contentRevision`; `PaintItem.paint` now calls a new `Renderer.drawImageLayer` that AndroidRenderer composites directly with paint alpha + native BlendMode on API 29+ (falling back to saveLayer only where needed) and skips the per-layer Math animation badge stat, while `InfiniteEditor` reuses one AndroidRenderer across flattens and unbinds its bitmap afterwards. |
| P2 | Export memory streaming (no `ByteArrayOutputStream.toByteArray` chains, row-wise TIFF/BMP), accurate/history-aware undo budget and `onTrimMemory` hooks, stamp-cache reuse, batched historical stroke events, shape flatten caching | **Partial (third pass)** | Textured/soft brush stamps and the grain tile persist across strokes and free on engine close; `MainActivity.onTrimMemory` now asks the active/secondary editors to release paged page/background/highlighter/wet/sharp surfaces, cached stroke ribbons, side-panel page thumbnails, and GL image/text/paint textures (rebuilt/re-uploaded on demand). Share/export now writes straight to the target file stream: PNG/JPEG compress directly to disk and splice metadata using streaming readers, SVG base64-embeds a streamed PNG, TIFF/BMP encode row-by-row from `Bitmap.getPixels`, and the share cache deletes old files only after the new export succeeds (atomic temp rename). PDF/WebP metadata and `encode()` APIs still buffer; undo-budget accuracy/history batching/shape caching remain planned. |

## Workstream D — Shared/cross-cutting

- Enforce memory budgets and `onTrimMemory` hooks across page caches, paint previews/tiles, GL
  textures, wet caches, sharp frames and history. Prefer evicting off-screen/cold data first.
- Add frame-time/draw-call/texture-upload instrumentation to debug HUD where missing (paint
  frame phases, GL upload bytes, cache evictions) and use Perfetto/gfxinfo in validation.
- Keep large allocations and decode/encode off input/render threads; use latest-work/cancellable
  executors for previews, paint flattens and image decodes.
- Prefer immutable snapshots/COW tiles over mutating large bitmaps that a hardware renderer has
  already sampled.

## Validation plan

- JVM unit suite and debug APK assembly for every batch.
- Device instrumentation/perf runs on at least one Mali and one Adreno arm64 device at 60 Hz
  and 120 Hz:
  - pan/pinch frame times, dropped frames, `dumpsys gfxinfo framestats`;
  - live stylus latency (paged Skia fallback + GL front buffer) and historical-sample batches;
  - highlighters, neon, selection lift, eraser, large PDF pages;
  - paint smudge/fill/pick/load/save at 2048², 4096², 8192² with 1/8/64 layers;
  - memory high-water marks and GC/allocation rate.
- Target: no regression in visual quality/undo/bundle compatibility; lower p50/p95 frame time
  and allocations for the measured gestures; bounded memory under cache/undo budgets.
