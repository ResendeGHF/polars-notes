package com.xnotes.settings

import com.xnotes.canvas.StylusCalibrator
import com.xnotes.core.model.Orientation
import com.xnotes.core.model.PageSize
import com.xnotes.core.model.PageSizeChoice
import com.xnotes.core.model.Rgba
import com.xnotes.core.tools.SelectionBarLayout
import com.xnotes.core.util.NameTemplate
import org.json.JSONArray
import org.json.JSONObject

/**
 * Global, document-independent preferences (spec 09 §4). Forgiving load: every
 * field falls back to its default if missing or malformed.
 */
data class Preferences(
    val uiAppearance: String = "dark", // "system" (follows OS dark/light) | "dark" | "light" | "oled"
    val materialMode: MaterialColourMode = MaterialColourMode.CUSTOM,
    val materialAccent: Rgba = DEFAULT_MATERIAL_ACCENT,
    val materialStyle: MaterialStyle = MaterialStyle.VIBRANT,
    /** Material contrast level, -1 (reduced) .. 0 (standard) .. 1 (high). */
    val materialContrast: Double = 0.0,
    /** The surface seed; null takes the surfaces from the accent. */
    val materialSurface: Rgba? = DEFAULT_MATERIAL_SURFACE,
    val cornerStyle: CornerStyle = CornerStyle.SOFT,
    val toolbarLook: ToolbarLook = ToolbarLook(),
    val sharedSplitToolbars: Boolean = true,
    val mixedSplitToolbar: com.xnotes.core.tools.SplitToolbarInterface = com.xnotes.core.tools.SplitToolbarInterface.NOTE,
    /** Whether the chrome is drawn as liquid glass; off unless turned on. */
    val liquidGlass: Boolean = false,
    /** How tinted the glass is, from 0 (more clear) through [GLASS_DEFAULT] to 100 (more tinted). */
    val glassIntensity: Int = GLASS_DEFAULT,
    val hideWindowDecoration: Boolean = false,
    val pageColor: Rgba? = null, // null ⇒ follow theme paper
    val pageTemplatePdf: String? = null,
    val defaultTemplate: String = "color", // "color" | "pdf"
    val defaultPageSize: PageSize = PageSize.A4,
    /** Filename template for new notes; see [com.xnotes.core.util.NameTemplate]. */
    val newNoteNameTemplate: String = NameTemplate.DEFAULT,
    val defaultPageOrientation: Orientation = Orientation.PORTRAIT,
    /** Width of a [PageSize.CUSTOM] page, in millimetres. Ignored by every named size. */
    val customPageWidthMm: Double = 210.0,
    /** Height of a [PageSize.CUSTOM] page, in millimetres. Ignored by every named size. */
    val customPageHeightMm: Double = 297.0,
    /** Whether a finger draws (true) or pans (false, default). The stylus always draws. */
    val fingerDraws: Boolean = false,
    /** New notes and canvases start with color inversion on. Never touches existing notes. */
    val invertColorsByDefault: Boolean = false,    /** Panning allowed while zoom is locked: "single" (default) | "double" | "none". */
    val zoomLockPan: String = "single",
    /** Whether the floating zoom bar stays on screen instead of appearing only during a pinch. */
    val showZoomBar: Boolean = false,
    /** Whether the floating pencilcase bar of saved tools is drawn over the page or canvas. */
    val showPencilcase: Boolean = false,
    /** How a saved pen's thickness is marked on its pencilcase button: "none", "dot" or "number". */
    val pencilcaseWidthMark: String = "number",
    /** Whether holding a freehand ink stroke still snaps it to a recognized shape. */
    val detectShapes: Boolean = true,
    /** Rotation, lines and line ends snap to whole steps of [snapRotationStep] degrees; off, they keep the exact angle. */
    val snapRotation: Boolean = true,
    /** One of [SNAP_ROTATION_STEPS]. */
    val snapRotationStep: Int = 1,
    /** Language for handwriting-to-text (Convert to text): a BCP-47 tag ML Kit can recognize. */
    val ocrLanguage: String = "pt-BR",
    /**
     * OCR handwriting lazily into the Search panel while searching the open note. Off by default;
     * when on (or off) it does zero work unless the Search panel is open with a query.
     */
    val handwritingSearch: Boolean = false,
    /** Live dictation uses Android's system speech service (no local model needed); off forces local Whisper. */
    val speechUseSystem: Boolean = true,
    /** Preferred speech language as a BCP-47 tag, or "" for auto-detection / system default. */
    val speechLanguage: String = "",
    /** Settings opens as a list of categories. Off keeps every setting in one long list. */
    val prefsCategories: Boolean = true,
    /** Saved, named vision/LLM profiles. API keys live separately and never enter settings backups. */
    val llmModels: List<LlmModel> = listOf(LlmModel.DEFAULT),
    /** Profile id used for quick, simple tasks (reserved for future lightweight tasks). */
    val llmLightDefaultId: String = LlmModel.DEFAULT_ID,
    /** Profile id used for reasoning tasks: handwritten LaTeX and Markdown conversion. */
    val llmReasoningDefaultId: String = LlmModel.DEFAULT_ID,
    /** LLM optimizations: retrieve only relevant chunks instead of full-context stuffing. */
    val llmUseRag: Boolean = true,
    /** Character size of a note chunk for RAG indexing/retrieval. */
    val llmRagChunkSize: Int = 800,
    /** Most relevant chunks sent with a query. */
    val llmRagTopK: Int = 4,
    /** Rebuild local note embeddings when a note is saved. */
    val llmEmbedOnSave: Boolean = true,
    /** Give the model note metadata and a lazy read_note tool instead of preloading notes. */
    val llmLazyNoteTools: Boolean = true,
    /** Recent chat messages kept verbatim before older turns are summarized. */
    val llmChatWindow: Int = 6,
    /** Fold chat messages leaving the window into a rolling summary. */
    val llmRollingSummary: Boolean = true,
    /** While editing, send the active selection or paragraph rather than the whole note. */
    val llmSendActiveSelection: Boolean = true,
    /** Extract images to cached OCR text + visual description so later turns reuse text. */
    val llmExtractImagesOnce: Boolean = true,
    /** Replace image payloads in older chat turns with short text placeholders. */
    val llmStripHistoryImages: Boolean = true,
    /** Longest edge (px) of page/photo images sent to a vision model. */
    val llmImageMaxDimPx: Int = 1024,
    /** Ask OpenAI-compatible APIs for low-detail image tiles. */
    val llmImageLowDetail: Boolean = false,
    /** Keep static instructions first and use provider prompt caching where supported. */
    val llmPromptCaching: Boolean = true,
    /** Default role used for background summaries/intent: "light" | "reasoning". */
    val llmBackgroundModelRole: String = "light",
    /** Strip HTML/Markdown bloat before adding note text to prompts. */
    val llmTrimFormatting: Boolean = true,
    /** Hard cap on generated output tokens. */
    val llmMaxOutputTokens: Int = 4096,
    /** Per-tool VLM/LLM action policy: "allow", "deny" or "ask" (missing defaults to ask). */
    val vlmToolPolicies: Map<String, String> = emptyMap(),
    /** Tasks: opt-in background alarms/notifications and periodic sync; false means zero background work. */
    val taskBackgroundSync: Boolean = false,
    /** Tasks: optional custom notification sound URI; null uses the system default. */
    val taskAlarmSound: String? = null,
    /** Tasks: opt-in two-way Google Calendar sync for calendar-compatible tasks (disabled by default). */
    val taskCalendarSync: Boolean = false,
    /** Share of the editor pane width used by the floating chat pane. */
    val llmChatWidthFraction: Float = LLM_CHAT_WIDTH_DEFAULT,
    /** Share of the editor pane height used by the floating chat pane. */
    val llmChatHeightFraction: Float = LLM_CHAT_HEIGHT_DEFAULT,
    /** Floating chat pane horizontal travel: 0 is the left edge, 1 the right edge. */
    val llmChatXFraction: Float = LLM_CHAT_X_DEFAULT,
    /** Floating chat pane vertical travel: 0 is the top edge, 1 the bottom edge. */
    val llmChatYFraction: Float = LLM_CHAT_Y_DEFAULT,
    /** Share of the editor pane width used by the floating audio-transcript pane. */
    val transcriptWidthFraction: Float = TRANSCRIPT_WIDTH_DEFAULT,
    /** Share of the editor pane height used by the floating audio-transcript pane. */
    val transcriptHeightFraction: Float = TRANSCRIPT_HEIGHT_DEFAULT,
    /** Floating transcript pane horizontal travel: 0 is the left edge, 1 the right edge. */
    val transcriptXFraction: Float = TRANSCRIPT_X_DEFAULT,
    /** Floating transcript pane vertical travel: 0 is the top edge, 1 the bottom edge. */
    val transcriptYFraction: Float = TRANSCRIPT_Y_DEFAULT,
    /** Share of the editor pane width used by the floating Note TODOs pane. */
    val taskPaneWidthFraction: Float = TASK_PANE_WIDTH_DEFAULT,
    /** Share of the editor pane height used by the floating Note TODOs pane. */
    val taskPaneHeightFraction: Float = TASK_PANE_HEIGHT_DEFAULT,
    /** Floating task pane horizontal travel: 0 is the left edge, 1 the right edge. */
    val taskPaneXFraction: Float = TASK_PANE_X_DEFAULT,
    /** Floating task pane vertical travel: 0 is the top edge, 1 the bottom edge. */
    val taskPaneYFraction: Float = TASK_PANE_Y_DEFAULT,
    /** Tool the stylus side button activates while held; "none" disables it. */
    val penButtonTool: String = "eraser",
    /** Tool a two-button pen's second side button activates while held; "none" disables it. */
    val penButton2Tool: String = "pan",
    /** Whether the side-button tool also activates during hover (no contact needed); eraser/pan only. */
    val penButtonHover: Boolean = false,
    /** Stylus parallax correction, in dp: added to every stylus/eraser sample before the
     *  viewport→content transform. Set by the guided calibration, fine-tunable by hand. */
    val stylusOffsetXDp: Double = 0.0,
    val stylusOffsetYDp: Double = 0.0,
    /** Action mapped to a clean two-finger tap; "none" (default) disables it. */
    val twoFingerTap: String = "none",
    /** Action mapped to a clean three-finger tap; "none" (default) disables it. */
    val threeFingerTap: String = "none",
    /** Action mapped to a clean four-finger tap; the debug menu unless changed. */
    val fourFingerTap: String = "debug",
    /** Action mapped to a stylus barrel double-tap (pens with no side button, e.g. Huawei M-Pencil
     *  whose double-tap arrives as keycode 718); "none" (default) disables it. */
    val stylusDoubleTap: String = "none",
    /** Action mapped to a click of the first side button, for pens that report one as a key
     *  (HONOR's 333, Lenovo's 600-604, OnePlus, Xiaomi, Redmi's page up); "none" (default) disables it. */
    val stylusButtonTap: String = "none",
    /** Action mapped to a click of the second side button (Redmi's page down); "none" disables it. */
    val stylusButton2Tap: String = "none",
    /** Whether the volume keys turn pages in a note (up for the previous page, down for the next). */
    val volumeKeysTurnPages: Boolean = false,
    /** Horizontal margin (px) on each side of the page column; 0 ⇒ fit-width fills the screen. */
    val sideMargin: Double = 16.0,
    /** Whether the hairline outline around every page is left undrawn. */
    val hidePageBorders: Boolean = false,
    /** User zoom floor: when enabled, no zoom path goes below [minZoomPercent]%. */
    val minZoomEnabled: Boolean = false,
    val minZoomPercent: Int = 50,
    /** User zoom ceiling: when enabled, no zoom path goes above [maxZoomPercent]%. */
    val maxZoomEnabled: Boolean = false,
    val maxZoomPercent: Int = 400,
    /** Infinite canvas zoom range, as percentages. Far wider than a page's, since a canvas is
     *  read at both a wall's scale and a hair's. */
    val canvasMinZoomPercent: Int = 2,
    val canvasMaxZoomPercent: Int = 6400,
    /** Memory (MB) the page caches may hold, or 0 to size it to the device ([com.xnotes.canvas.CacheBudget]). */
    val cacheMemoryMb: Int = 0,
    /** Long-edge cap (px) for the on-screen page cache; kept for fork optimizations and older profiles. */
    val maxCacheResolution: Int = 2048,
    /** Memory (MB) the tabs off screen may hold, or 0 to size it to the heap ([com.xnotes.core.tabs.TabBudget]). */
    val tabMemoryMb: Int = 0,
    /** Whether wet ink keeps off the front buffer, so every stroke takes the ordinary canvas path. */
    val disableFrontBuffering: Boolean = false,
    /** Open in fullscreen; null ⇒ auto (on unless the display has a camera cutout). */
    val startFullscreen: Boolean? = null,
    /** Open every file in a tab of its own; off unless turned on. */
    val openInTabs: Boolean = false,
    /** Hold the screen awake while a note or canvas is open. */
    val keepScreenOn: Boolean = false,
    /** A flick keeps the page gliding after the finger lifts. */
    val scrollMomentum: Boolean = true,
    /** An imported Helix code theme's file path, or null for the built-in colours. */
    val codeThemePath: String? = null,
    /** The imported code theme's original file name, shown in preferences. */
    val codeThemeName: String? = null,
    /** Language "Paste as Code" assigns to pasted blocks; "plain" pastes unhighlighted. */
    val defaultCodeLanguage: String = "cpp",
    /** Language the format bar's code toggle last applied; "" until a language is picked. */
    val lastCodeLanguage: String = "",
    /** Whether typed markdown markers (# - ** `) convert the text as you write. */
    val markdownInput: Boolean = true,
    /** Whether typing "$...$", "$$...$$", "\\(...\\)" or "\\[...\\]" turns it into an equation. */
    val mathInput: Boolean = true,
    /** Handwritten-maths model: a MathOcrManifest model id ("texteller" default) or "custom-llm". */
    val mathOcrModel: String = "texteller",
    /** The custom handwriting-to-LaTeX API: OpenAI-compatible URL, model and optional prompt (key stored separately). */
    val mathLlmUrl: String = "",
    val mathLlmModel: String = "",
    val mathLlmPrompt: String = "",
    /** Whether typing "/" at a word start opens the command menu. */
    val slashCommands: Boolean = true,
    /** Whether callout titles follow the app language; off keeps them in English. */
    val translateCallouts: Boolean = true,
    /** Layouts the explorer header's switcher offers, in switcher order. */
    val switcherLayouts: List<ExplorerLayout> = ExplorerLayout.entries,
    val sidebarRecent: Boolean = true,
    /** Show the saved note templates view in the Home sidebar. */
    val sidebarTemplates: Boolean = true,
    val sidebarPinned: Boolean = true,
    val sidebarColours: Boolean = true,
    val sidebarTrash: Boolean = true,
    val sidebarFiles: Boolean = true,
    val sidebarAbout: Boolean = true,
    val sidebarSync: Boolean = true,
    /** Which cloud service sync uses: gdrive (default), nextcloud, filen, dropbox or webdav. */
    val syncService: String = "gdrive",
    /** When notes another device put on Drive come down: "open" (when tapped) or "auto" (as soon as they are seen). */
    val syncDownloads: String = "open",
    /** Minutes between sync checks while xnotes is on screen; 0 checks only when asked. */
    val syncInterval: Int = 3,
    /** Sync only over networks that are not metered. */
    val syncWifiOnly: Boolean = false,
    /** Where Home opens: "top" (the notes folder), "last" (the folder last shown) or "shelves" (the notes folder under Recent and Pinned). */
    val homeOpensTo: String = "top",
    /** How the explorer writes dates: "relative" (2 days ago), "day" (Wed 17:30) or "date" (16 Sep 2026). */
    val dateStyle: String = "day",
    /** Tapping a file previews it instead of opening it. */
    val tapPreviews: Boolean = false,
    /** What an imported PDF becomes: "ask" each time, "pdf" (kept as the PDF) or "note". */
    val importPdfAs: String = "ask",
    /** Automatically convert `.sdocx` files under the notes folder and delete each original after import. */
    val autoImportSdocx: Boolean = false,
    /** Days a deleted item waits in Trash: 0 deletes at once, [TRASH_FOREVER] keeps it until Trash is emptied. */
    val trashDays: Int = 30,
    /** Each folder keeps its own view instead of every folder sharing one. */
    val perFolderViews: Boolean = false,
    val showFolderCounts: Boolean = true,
    val showExtensions: Boolean = false,
    /** Hides files and folders whose name starts with a dot (.obsidian, .git) from the explorer. */
    val hideDotItems: Boolean = true,
    /** The reader's light/dark choice; null follows the app theme. Never written to the file. */
    val readerDark: Boolean? = null,
    /** Whether an exported PDF gets a bookmark for each heading of the note's text. */
    val pdfHeadingBookmarks: Boolean = true,
    /** Shape chips and picker pages, by key, left out of the shape popup. */
    val hiddenShapes: Set<String> = emptySet(),
    /** Which actions appear on the selection bar and in its 3-dot menu, in order. */
    val selectionBarLayout: SelectionBarLayout = SelectionBarLayout.DEFAULT,
    /** Serve notes over encrypted TLS on the LAN for the desktop companion. */
    val shareEnabled: Boolean = false,
    /** The View menu's autoscroll speed in tenths of a paper millimetre per second; autoscroll itself always starts off. */
    val autoScrollSpeed: Int = AUTOSCROLL_DEFAULT,
    /** Check GitHub Releases for a newer Polars build when the app opens. */
    val automaticUpdates: Boolean = true,
    /** Floating browser: the page loaded when it opens with no target, or the Home button is pressed. */
    val browserHomepage: String = BROWSER_DEFAULT_HOMEPAGE,
    /** Search engine id for a non-URL query: ddg | google | bing | brave. */
    val browserSearchEngine: String = "ddg",
    /** Enforce offline-only browsing for every browser session; no network leaves the device. */
    val browserOfflineOnly: Boolean = true,
    /** Block plain http:// navigation and subresources; HTTPS only by default. */
    val browserHttpsOnly: Boolean = true,
    /** Allow page JavaScript in the isolated floating browser. */
    val browserJavaScript: Boolean = true,
    /** Allow third-party cookies outside private mode (first-party cookies still need private mode off). */
    val browserThirdPartyCookies: Boolean = false,
    /** Keep no cookies, cache or history between browser windows. */
    val browserPrivateMode: Boolean = false,
    /** Ask the system WebView to run its Safe Browsing checks. */
    val browserSafeBrowsing: Boolean = true,
) {
    /**
     * A new note's page size in document pixels. A named size is laid out under
     * [orientation]; a custom one is taken as typed, since the two fields already say
     * which way round the page goes.
     */
    fun newPagePixels(dpi: Int = PageSize.DEFAULT_DPI, orientation: Orientation = defaultPageOrientation): Pair<Double, Double> =
        defaultPageChoice.copy(orientation = orientation).pixels(dpi)

    /** The default page size, orientation and custom sides as one choice. */
    val defaultPageChoice: PageSizeChoice
        get() = PageSizeChoice(defaultPageSize, defaultPageOrientation, customPageWidthMm, customPageHeightMm)

    /** The saved profile matching [id], or the first saved profile when the id is missing/stale. */
    fun llmModel(id: String?): LlmModel? = llmModels.firstOrNull { it.id == id } ?: llmModels.firstOrNull()

    fun lightLlmModel(): LlmModel? = llmModel(llmLightDefaultId)

    fun reasoningLlmModel(): LlmModel? = llmModel(llmReasoningDefaultId)

    fun toJson(): JSONObject = JSONObject()
        .put("ui_appearance", uiAppearance)
        .put("hide_window_decoration", hideWindowDecoration)
        .put("page_color", pageColor?.let { Rgba.toHex(it) } ?: JSONObject.NULL)
        .put("page_template_pdf", pageTemplatePdf ?: JSONObject.NULL)
        .put("default_template", defaultTemplate)
        .put("default_page_size", defaultPageSize.displayName)
        .put("new_note_name_template", newNoteNameTemplate)
        .put("default_page_orientation", defaultPageOrientation.toName())
        .put("custom_page_width_mm", customPageWidthMm)
        .put("custom_page_height_mm", customPageHeightMm)
        .put("finger_draws", fingerDraws)
        .put("zoom_lock_pan", zoomLockPan)
        .put("show_zoom_bar", showZoomBar)
        .put("show_pencilcase", showPencilcase)
        .put("pencilcase_width_mark", pencilcaseWidthMark)
        .put("detect_shapes", detectShapes)
        .put("snap_rotation", snapRotation)
        .put("snap_rotation_step", snapRotationStep)
        .put("ocr_language", ocrLanguage)
        .put("handwriting_search", handwritingSearch)
        .put("speech_use_system", speechUseSystem)
        .put("speech_language", speechLanguage)
        .put("prefs_categories", prefsCategories)
        .put("llm_models", org.json.JSONArray().apply { llmModels.forEach { put(it.toJson()) } })
        .put("llm_light_default", llmLightDefaultId)
        .put("llm_reasoning_default", llmReasoningDefaultId)
        .put("llm_use_rag", llmUseRag)
        .put("llm_rag_chunk_size", llmRagChunkSize)
        .put("llm_rag_top_k", llmRagTopK)
        .put("llm_embed_on_save", llmEmbedOnSave)
        .put("llm_lazy_note_tools", llmLazyNoteTools)
        .put("llm_chat_window", llmChatWindow)
        .put("llm_rolling_summary", llmRollingSummary)
        .put("llm_send_active_selection", llmSendActiveSelection)
        .put("llm_extract_images_once", llmExtractImagesOnce)
        .put("llm_strip_history_images", llmStripHistoryImages)
        .put("llm_image_max_dim_px", llmImageMaxDimPx)
        .put("llm_image_low_detail", llmImageLowDetail)
        .put("llm_prompt_caching", llmPromptCaching)
        .put("llm_background_model_role", llmBackgroundModelRole)
        .put("llm_trim_formatting", llmTrimFormatting)
        .put("llm_max_output_tokens", llmMaxOutputTokens)
        .put("vlm_tool_policies", JSONObject().apply { for ((k, v) in vlmToolPolicies) put(k, v) })
        .put("task_background_sync", taskBackgroundSync)
        .put("task_alarm_sound", taskAlarmSound ?: JSONObject.NULL)
        .put("task_calendar_sync", taskCalendarSync)
        .put("llm_chat_width_fraction", llmChatWidthFraction.toDouble())
        .put("llm_chat_height_fraction", llmChatHeightFraction.toDouble())
        .put("llm_chat_x_fraction", llmChatXFraction.toDouble())
        .put("llm_chat_y_fraction", llmChatYFraction.toDouble())
        .put("transcript_width_fraction", transcriptWidthFraction.toDouble())
        .put("transcript_height_fraction", transcriptHeightFraction.toDouble())
        .put("transcript_x_fraction", transcriptXFraction.toDouble())
        .put("transcript_y_fraction", transcriptYFraction.toDouble())
        .put("task_pane_width_fraction", taskPaneWidthFraction.toDouble())
        .put("task_pane_height_fraction", taskPaneHeightFraction.toDouble())
        .put("task_pane_x_fraction", taskPaneXFraction.toDouble())
        .put("task_pane_y_fraction", taskPaneYFraction.toDouble())
        .put("pen_button_tool", penButtonTool)
        .put("pen_button_2_tool", penButton2Tool)
        .put("pen_button_hover", penButtonHover)
        .apply {
            if (stylusOffsetXDp != 0.0 || stylusOffsetYDp != 0.0) {
                put("stylus_offset_x_dp", stylusOffsetXDp)
                put("stylus_offset_y_dp", stylusOffsetYDp)
            }
        }
        .put("two_finger_tap", twoFingerTap)
        .put("three_finger_tap", threeFingerTap)
        .put("four_finger_tap", fourFingerTap)
        .put("stylus_double_tap", stylusDoubleTap)
        .put("stylus_button_tap", stylusButtonTap)
        .put("stylus_button_2_tap", stylusButton2Tap)
        .put("volume_keys_turn_pages", volumeKeysTurnPages)
        .put("side_margin", sideMargin)
        .put("invert_colors_by_default", invertColorsByDefault)
        .put("hide_page_borders", hidePageBorders)
        .put("min_zoom_enabled", minZoomEnabled)
        .put("min_zoom_percent", minZoomPercent)
        .put("max_zoom_enabled", maxZoomEnabled)
        .put("max_zoom_percent", maxZoomPercent)
        .put("canvas_min_zoom_percent", canvasMinZoomPercent)
        .put("canvas_max_zoom_percent", canvasMaxZoomPercent)
        .put("cache_memory_mb", cacheMemoryMb)
        .put("max_cache_resolution", maxCacheResolution)
        .put("tab_memory_mb", tabMemoryMb)
        .put("disable_front_buffering", disableFrontBuffering)
        .apply {
            // Saved in the single and dual tone shape older versions read: no surface is single tone.
            val custom = materialMode == MaterialColourMode.CUSTOM
            put("material_mode", if (!custom) "system" else if (materialSurface == null) "single" else "dual")
            if (custom || materialAccent != DEFAULT_MATERIAL_ACCENT) {
                put("material_single_seed", Rgba.toHex(materialAccent)).put("material_dual_seed", Rgba.toHex(materialAccent))
            }
            if (custom) put("material_seed", Rgba.toHex(materialAccent))
            if (custom && materialSurface != null) put("material_dual_tone", true)
            if (materialStyle != MaterialStyle.VIBRANT) put("material_style", materialStyle.id)
            if (materialContrast != 0.0) put("material_contrast", materialContrast)
            if (materialSurface == null) put("material_surface_auto", true)
            else if (custom || materialSurface != DEFAULT_MATERIAL_SURFACE) put("material_surface_seed", Rgba.toHex(materialSurface))
            if (cornerStyle != CornerStyle.SOFT) put("corner_style", cornerStyle.id)
            if (toolbarLook.position != ToolbarPosition.TOP) put("toolbar_position", toolbarLook.position.id)
            if (toolbarLook.size != ToolbarSize.REGULAR) put("toolbar_size", toolbarLook.size.id)
            if (!sharedSplitToolbars) put("shared_split_toolbars", false)
            if (mixedSplitToolbar != com.xnotes.core.tools.SplitToolbarInterface.NOTE) put("mixed_split_toolbar", mixedSplitToolbar.id)
            if (toolbarLook.floating) put("toolbar_floating", true)
            if (liquidGlass) put("liquid_glass", true)
            if (glassIntensity != GLASS_DEFAULT) put("glass_intensity", glassIntensity)
            startFullscreen?.let { put("start_fullscreen", it) }
            if (openInTabs) put("open_in_tabs", true)
            if (keepScreenOn) put("keep_screen_on", true)
            if (!scrollMomentum) put("scroll_momentum", false)
            codeThemePath?.let { put("code_theme_path", it) }
            codeThemeName?.let { put("code_theme_name", it) }
            put("default_code_language", defaultCodeLanguage)
            lastCodeLanguage.takeIf { it.isNotEmpty() }?.let { put("last_code_language", it) }
            put("markdown_input", markdownInput)
            put("math_input", mathInput)
            put("math_model", mathOcrModel)
            put("math_llm_url", mathLlmUrl)
            put("math_llm_model", mathLlmModel)
            put("math_llm_prompt", mathLlmPrompt)
            put("slash_commands", slashCommands)
            put("translate_callouts", translateCallouts)
        }
        .put("switcher_layouts", org.json.JSONArray().apply { switcherLayouts.forEach { put(it.id) } })
        .put("sidebar_recent", sidebarRecent)
        .put("sidebar_templates", sidebarTemplates)
        .put("sidebar_pinned", sidebarPinned)
        .put("sidebar_colours", sidebarColours)
        .put("sidebar_trash", sidebarTrash)
        .put("sidebar_files", sidebarFiles)
        .put("sidebar_about", sidebarAbout)
        .put("sidebar_sync", sidebarSync)
        .put("sync_service", syncService)
        .put("sync_downloads", syncDownloads)
        .put("sync_interval", syncInterval)
        .put("sync_wifi_only", syncWifiOnly)
        .put("home_opens_to", homeOpensTo)
        .put("date_style", dateStyle)
        .put("tap_previews", tapPreviews)
        .put("import_pdf_as", importPdfAs)
        .put("auto_import_sdocx", autoImportSdocx)
        .put("trash_days", trashDays)
        .put("per_folder_views", perFolderViews)
        .put("show_folder_counts", showFolderCounts)
        .put("show_extensions", showExtensions)
        .put("hide_dot_items", hideDotItems)
        .apply { readerDark?.let { put("reader_dark", it) } }
        .put("pdf_heading_bookmarks", pdfHeadingBookmarks)
        .put("share_enabled", shareEnabled)
        .put("autoscroll_speed", autoScrollSpeed)
        .put("automatic_updates", automaticUpdates)
        .put("browser_homepage", browserHomepage)
        .put("browser_search_engine", browserSearchEngine)
        .put("browser_offline_only", browserOfflineOnly)
        .put("browser_https_only", browserHttpsOnly)
        .put("browser_javascript", browserJavaScript)
        .put("browser_third_party_cookies", browserThirdPartyCookies)
        .put("browser_private_mode", browserPrivateMode)
        .put("browser_safe_browsing", browserSafeBrowsing)
        .apply { if (hiddenShapes.isNotEmpty()) put("hidden_shapes", org.json.JSONArray(hiddenShapes.sorted())) }
        .apply {
            if (selectionBarLayout != SelectionBarLayout.DEFAULT) {
                put(
                    "selection_bar_layout",
                    JSONArray().apply {
                        selectionBarLayout.sections.forEach { section ->
                            put(
                                JSONArray().apply {
                                    section.forEach { e -> put(JSONObject().put("id", e.action.id).put("visible", e.visible)) }
                                },
                            )
                        }
                    },
                )
            }
        }

    companion object {
        private fun selectionBarLayout(arr: JSONArray?): SelectionBarLayout {
            if (arr == null) return SelectionBarLayout.DEFAULT
            val raw = (0 until arr.length()).map { i ->
                val row = arr.optJSONArray(i) ?: return@map emptyList()
                (0 until row.length()).mapNotNull { j ->
                    val o = row.optJSONObject(j) ?: return@mapNotNull null
                    val id = o.optString("id").ifEmpty { return@mapNotNull null }
                    id to o.optBoolean("visible", true)
                }
            }
            return SelectionBarLayout.fromRaw(raw)
        }

        /** The accent a two-tone setting saved without a seed of its own has always loaded as. */
        val LEGACY_ACCENT = Rgba(0, 230, 118, 255)
        /** The sync intervals offered, in minutes; 0 is manual only. */
        val SYNC_INTERVALS = listOf(1, 3, 5, 15, 30, 0)

        /** The degree steps Snap rotation offers. */
        val SNAP_ROTATION_STEPS = listOf(1, 15, 30, 45, 90, 180)

        /** The default accent: deep cyan-blue over a slate surface. */
        val DEFAULT_MATERIAL_ACCENT = Rgba(0, 141, 183, 255)
        /** Legacy alias kept for the existing tab-strip test and old settings. */
        val DEFAULT_MATERIAL_DUAL = DEFAULT_MATERIAL_ACCENT
        val DEFAULT_MATERIAL_SURFACE = Rgba(87, 113, 142, 255)

        /** The accent a single-tone setting saved without a seed of its own loads as. */
        private val SINGLE_TONE_ACCENT = Rgba(244, 67, 54, 255)

        /** Morning, the default two-tone theme before Bubblegum. */
        private val MORNING_ACCENT = Rgba(154, 124, 66, 255)
        private val MORNING_SURFACE = Rgba(61, 117, 230, 255)

        /** [glassIntensity] at the middle of its slider, where it starts. */
        const val GLASS_DEFAULT = 50

        /** [trashDays] for keeping deleted items until Trash is emptied by hand. */
        const val TRASH_FOREVER = -1

        /** Bounds and default for the floating LLM chat pane's share of the pane width. */
        const val LLM_CHAT_WIDTH_MIN = 0.28f
        const val LLM_CHAT_WIDTH_MAX = 1.0f
        const val LLM_CHAT_WIDTH_DEFAULT = 0.42f
        /** Bounds and default for the floating LLM chat pane's share of the pane height. */
        const val LLM_CHAT_HEIGHT_MIN = 0.35f
        const val LLM_CHAT_HEIGHT_MAX = 1.0f
        const val LLM_CHAT_HEIGHT_DEFAULT = 0.76f
        /** Default top-right placement (x travel 1, y travel 0). */
        const val LLM_CHAT_X_DEFAULT = 1.0f
        const val LLM_CHAT_Y_DEFAULT = 0.0f
        /** Bounds and default for the floating audio-transcript pane. */
        const val TRANSCRIPT_WIDTH_MIN = 0.28f
        const val TRANSCRIPT_WIDTH_MAX = 1.0f
        const val TRANSCRIPT_WIDTH_DEFAULT = 0.46f
        const val TRANSCRIPT_HEIGHT_MIN = 0.35f
        const val TRANSCRIPT_HEIGHT_MAX = 1.0f
        const val TRANSCRIPT_HEIGHT_DEFAULT = 0.68f
        /** Default top-left placement so chat (top-right) and transcript can sit side by side. */
        const val TRANSCRIPT_X_DEFAULT = 0.0f
        const val TRANSCRIPT_Y_DEFAULT = 0.0f
        /** Bounds and default for the floating Note TODOs pane. */
        const val TASK_PANE_WIDTH_MIN = 0.30f
        const val TASK_PANE_WIDTH_MAX = 1.0f
        const val TASK_PANE_WIDTH_DEFAULT = 0.44f
        const val TASK_PANE_HEIGHT_MIN = 0.30f
        const val TASK_PANE_HEIGHT_MAX = 1.0f
        const val TASK_PANE_HEIGHT_DEFAULT = 0.62f
        const val TASK_PANE_X_DEFAULT = 1.0f
        const val TASK_PANE_Y_DEFAULT = 0.0f

        /** Floating browser defaults. */
        const val BROWSER_DEFAULT_HOMEPAGE = "https://duckduckgo.com/"
        val BROWSER_SEARCH_ENGINES = listOf("ddg", "google", "bing", "brave")

        /** [autoScrollSpeed] bounds and default, in tenths of a mm per second. */
        const val AUTOSCROLL_MIN = 1
        const val AUTOSCROLL_MAX = 100
        const val AUTOSCROLL_DEFAULT = 20

        /** Settable range of the min/max zoom limits, in percent (within the hard zoom bounds). */
        const val ZOOM_LIMIT_MIN_PCT = 20
        const val ZOOM_LIMIT_MAX_PCT = 1600

        fun fromJson(o: JSONObject?): Preferences {
            if (o == null) return Preferences()
            val appearance = o.optString("ui_appearance", "dark")
                .let { if (it == "system" || it == "dark" || it == "light" || it == "oled") it else "dark" }
            val template = o.optString("default_template", "color").let { if (it == "pdf") "pdf" else "color" }
            val zoomLockPan = o.optString("zoom_lock_pan", "single").let { if (it == "double" || it == "none") it else "single" }
            val tapActions = setOf("none", "undo", "redo", "toggle_pan", "toggle_eraser", "toggle_lasso", "toggle_previous", "tool_settings", "hide_tabs", "debug")
            fun tapAction(key: String, default: String = "none") = o.optString(key, default).let { if (it in tapActions) it else default }
            val legacySeed = Rgba.fromHex(o.optString("material_seed"))
            val legacyDual = o.optBoolean("material_dual_tone", false)
            val legacyProvider = o.optString("latex_ai_provider", "gemini")
                .takeIf { it in LlmModel.PROVIDERS } ?: "gemini"
            val llmModels = if (o.has("llm_models")) {
                o.optJSONArray("llm_models")?.let { a ->
                    (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let(LlmModel::fromJson) }
                }.orEmpty().distinctBy { it.id }
            } else {
                // Settings written before named models existed carry one implicit profile.
                listOf(
                    LlmModel(
                        id = LlmModel.DEFAULT_ID,
                        name = "Default",
                        provider = legacyProvider,
                        model = LlmModel.normalizeModel(legacyProvider, o.optString("latex_ai_model", "")),
                        baseUrl = o.optString("latex_ai_base_url", "").trim(),
                    ),
                )
            }
            fun llmDefault(key: String): String {
                val wanted = o.optString(key, "")
                if (llmModels.any { it.id == wanted }) return wanted
                return llmModels.firstOrNull()?.id.orEmpty()
            }
            val llmLightDefaultId = llmDefault("llm_light_default")
            val llmReasoningDefaultId = llmDefault("llm_reasoning_default")
            val savedMode = o.optString("material_mode").takeIf { it == "system" || it == "single" || it == "dual" }
            // Single and dual tone are one custom mode now: single tone is the one without a surface colour.
            val singleTone = savedMode == "single" || (savedMode == null && !legacyDual && legacySeed != null)
            val materialMode = if (savedMode == "system") MaterialColourMode.SYSTEM else MaterialColourMode.CUSTOM
            val legacyDualAccent = legacySeed ?: Rgba.fromHex(o.optString("accent_color")) ?: LEGACY_ACCENT
            var dualSeed = Rgba.fromHex(o.optString("material_dual_seed"))
                ?: if (legacyDual) legacyDualAccent else DEFAULT_MATERIAL_ACCENT
            var surfaceSeed = Rgba.fromHex(o.optString("material_surface_seed"))
                ?: if (legacyDual && !o.has("material_mode")) Rgba(33, 150, 243, 255) else DEFAULT_MATERIAL_SURFACE
            // Settings that kept Morning while it was the default never wrote its accent; they move to the current default.
            if (!o.has("material_dual_seed") && dualSeed == MORNING_ACCENT && surfaceSeed == MORNING_SURFACE) {
                dualSeed = DEFAULT_MATERIAL_ACCENT
                surfaceSeed = DEFAULT_MATERIAL_SURFACE
            }
            return Preferences(
                uiAppearance = appearance,
                materialMode = materialMode,
                materialAccent = if (!singleTone) dualSeed
                else Rgba.fromHex(o.optString("material_single_seed")) ?: legacySeed ?: SINGLE_TONE_ACCENT,
                materialStyle = MaterialStyle.fromId(o.optString("material_style")),
                materialContrast = o.optDouble("material_contrast", 0.0).takeIf { it in -1.0..1.0 } ?: 0.0,
                materialSurface = surfaceSeed.takeUnless { singleTone || o.optBoolean("material_surface_auto", false) },
                cornerStyle = CornerStyle.fromId(o.optString("corner_style")),
                sharedSplitToolbars = o.optBoolean("shared_split_toolbars", true),
                mixedSplitToolbar = com.xnotes.core.tools.SplitToolbarInterface.fromId(o.optString("mixed_split_toolbar", "note")),
                toolbarLook = ToolbarLook(
                    position = ToolbarPosition.fromId(o.optString("toolbar_position")),
                    size = ToolbarSize.fromId(o.optString("toolbar_size")),
                    floating = o.optBoolean("toolbar_floating", false),
                ),
                liquidGlass = o.optBoolean("liquid_glass", false),
                glassIntensity = o.optInt("glass_intensity", GLASS_DEFAULT).coerceIn(0, 100),
                hideWindowDecoration = o.optBoolean("hide_window_decoration", false),
                pageColor = if (o.isNull("page_color")) null else Rgba.fromHex(o.optString("page_color")),
                pageTemplatePdf = if (o.isNull("page_template_pdf")) null else o.optString("page_template_pdf").ifEmpty { null },
                defaultTemplate = template,
                defaultPageSize = PageSize.fromName(o.optString("default_page_size", "A4")),
                newNoteNameTemplate = o.optString("new_note_name_template", NameTemplate.DEFAULT)
                    .ifBlank { NameTemplate.DEFAULT },
                defaultPageOrientation = Orientation.fromName(o.optString("default_page_orientation", "portrait")),
                customPageWidthMm = o.optDouble("custom_page_width_mm", 210.0)
                    .coerceIn(PageSize.CUSTOM_MIN_MM, PageSize.CUSTOM_MAX_MM),
                customPageHeightMm = o.optDouble("custom_page_height_mm", 297.0)
                    .coerceIn(PageSize.CUSTOM_MIN_MM, PageSize.CUSTOM_MAX_MM),
                fingerDraws = o.optBoolean("finger_draws", false),
                zoomLockPan = zoomLockPan,
                showZoomBar = o.optBoolean("show_zoom_bar", false),
                showPencilcase = o.optBoolean("show_pencilcase", false),
                pencilcaseWidthMark = o.optString("pencilcase_width_mark", "number").let { if (it == "none" || it == "dot") it else "number" },
                detectShapes = o.optBoolean("detect_shapes", true),
                snapRotation = if (o.has("snap_rotation")) o.optBoolean("snap_rotation", true) else o.optBoolean("snap_rotation_90", true),
                snapRotationStep = o.optInt("snap_rotation_step", if (o.optBoolean("snap_rotation_90", false)) 90 else 1).takeIf { it in SNAP_ROTATION_STEPS } ?: 1,
                ocrLanguage = o.optString("ocr_language", "pt-BR").takeIf { tag ->
                    tag.length in 2..16 && tag.all { it.isLetter() || it == '-' }
                } ?: "pt-BR",
                handwritingSearch = o.optBoolean("handwriting_search", false),
                speechUseSystem = o.optBoolean("speech_use_system", true),
                speechLanguage = o.optString("speech_language", "").takeIf { tag ->
                    tag.isEmpty() || (tag.length in 2..16 && tag.all { it.isLetterOrDigit() || it == '-' || it == '_' })
                }.orEmpty(),
                prefsCategories = o.optBoolean("prefs_categories", true),
                llmModels = llmModels,
                llmLightDefaultId = llmLightDefaultId,
                llmReasoningDefaultId = llmReasoningDefaultId,
                llmUseRag = o.optBoolean("llm_use_rag", true),
                llmRagChunkSize = o.optInt("llm_rag_chunk_size", 800).coerceIn(200, 4000),
                llmRagTopK = o.optInt("llm_rag_top_k", 4).coerceIn(1, 10),
                llmEmbedOnSave = o.optBoolean("llm_embed_on_save", true),
                llmLazyNoteTools = o.optBoolean("llm_lazy_note_tools", true),
                llmChatWindow = o.optInt("llm_chat_window", 6).coerceIn(2, 20),
                llmRollingSummary = o.optBoolean("llm_rolling_summary", true),
                llmSendActiveSelection = o.optBoolean("llm_send_active_selection", true),
                llmExtractImagesOnce = o.optBoolean("llm_extract_images_once", true),
                llmStripHistoryImages = o.optBoolean("llm_strip_history_images", true),
                llmImageMaxDimPx = o.optInt("llm_image_max_dim_px", 1024).coerceIn(256, 2048),
                llmImageLowDetail = o.optBoolean("llm_image_low_detail", false),
                llmPromptCaching = o.optBoolean("llm_prompt_caching", true),
                llmBackgroundModelRole = o.optString("llm_background_model_role", "light").let { if (it == "reasoning") "reasoning" else "light" },
                llmTrimFormatting = o.optBoolean("llm_trim_formatting", true),
                llmMaxOutputTokens = o.optInt("llm_max_output_tokens", 4096).coerceIn(128, 8192),
                taskBackgroundSync = o.optBoolean("task_background_sync", false),
                taskAlarmSound = o.optString("task_alarm_sound").takeIf { it.isNotBlank() && it != "null" },
                taskCalendarSync = o.optBoolean("task_calendar_sync", false),
                vlmToolPolicies = o.optJSONObject("vlm_tool_policies")?.let { map ->
                    buildMap {
                        val keys = map.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = map.optString(k, "")
                            if (v == "allow" || v == "deny" || v == "ask") put(k, v)
                        }
                    }
                } ?: emptyMap(),
                llmChatWidthFraction = o.optDouble("llm_chat_width_fraction", LLM_CHAT_WIDTH_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(LLM_CHAT_WIDTH_MIN, LLM_CHAT_WIDTH_MAX)
                    ?: LLM_CHAT_WIDTH_DEFAULT,
                llmChatHeightFraction = o.optDouble("llm_chat_height_fraction", LLM_CHAT_HEIGHT_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(LLM_CHAT_HEIGHT_MIN, LLM_CHAT_HEIGHT_MAX)
                    ?: LLM_CHAT_HEIGHT_DEFAULT,
                llmChatXFraction = o.optDouble("llm_chat_x_fraction", LLM_CHAT_X_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                    ?: LLM_CHAT_X_DEFAULT,
                llmChatYFraction = o.optDouble("llm_chat_y_fraction", LLM_CHAT_Y_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                    ?: LLM_CHAT_Y_DEFAULT,
                transcriptWidthFraction = o.optDouble("transcript_width_fraction", TRANSCRIPT_WIDTH_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(TRANSCRIPT_WIDTH_MIN, TRANSCRIPT_WIDTH_MAX)
                    ?: TRANSCRIPT_WIDTH_DEFAULT,
                transcriptHeightFraction = o.optDouble("transcript_height_fraction", TRANSCRIPT_HEIGHT_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(TRANSCRIPT_HEIGHT_MIN, TRANSCRIPT_HEIGHT_MAX)
                    ?: TRANSCRIPT_HEIGHT_DEFAULT,
                transcriptXFraction = o.optDouble("transcript_x_fraction", TRANSCRIPT_X_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                    ?: TRANSCRIPT_X_DEFAULT,
                transcriptYFraction = o.optDouble("transcript_y_fraction", TRANSCRIPT_Y_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                    ?: TRANSCRIPT_Y_DEFAULT,
                taskPaneWidthFraction = o.optDouble("task_pane_width_fraction", TASK_PANE_WIDTH_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(TASK_PANE_WIDTH_MIN, TASK_PANE_WIDTH_MAX)
                    ?: TASK_PANE_WIDTH_DEFAULT,
                taskPaneHeightFraction = o.optDouble("task_pane_height_fraction", TASK_PANE_HEIGHT_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(TASK_PANE_HEIGHT_MIN, TASK_PANE_HEIGHT_MAX)
                    ?: TASK_PANE_HEIGHT_DEFAULT,
                taskPaneXFraction = o.optDouble("task_pane_x_fraction", TASK_PANE_X_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                    ?: TASK_PANE_X_DEFAULT,
                taskPaneYFraction = o.optDouble("task_pane_y_fraction", TASK_PANE_Y_DEFAULT.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                    ?: TASK_PANE_Y_DEFAULT,
                penButtonTool = o.optString("pen_button_tool", "eraser").ifEmpty { "eraser" },
                penButton2Tool = o.optString("pen_button_2_tool", "pan").ifEmpty { "pan" },
                penButtonHover = o.optBoolean("pen_button_hover", false),
                stylusOffsetXDp = o.optDouble("stylus_offset_x_dp", 0.0)
                    .takeIf { it.isFinite() }?.coerceIn(-StylusCalibrator.MAX_OFFSET_DP, StylusCalibrator.MAX_OFFSET_DP) ?: 0.0,
                stylusOffsetYDp = o.optDouble("stylus_offset_y_dp", 0.0)
                    .takeIf { it.isFinite() }?.coerceIn(-StylusCalibrator.MAX_OFFSET_DP, StylusCalibrator.MAX_OFFSET_DP) ?: 0.0,
                twoFingerTap = tapAction("two_finger_tap"),
                threeFingerTap = tapAction("three_finger_tap"),
                fourFingerTap = tapAction("four_finger_tap", "debug"),
                stylusDoubleTap = tapAction("stylus_double_tap"),
                // Redmi's first button had its own setting before it became the first button's tap.
                stylusButtonTap = tapAction("stylus_button_tap").takeIf { it != "none" } ?: tapAction("stylus_button_1_tap"),
                stylusButton2Tap = tapAction("stylus_button_2_tap"),
                volumeKeysTurnPages = o.optBoolean("volume_keys_turn_pages", false),
                sideMargin = o.optDouble("side_margin", 16.0).coerceIn(0.0, 80.0),
                invertColorsByDefault = o.optBoolean("invert_colors_by_default", false),
                hidePageBorders = o.optBoolean("hide_page_borders", false),
                minZoomEnabled = o.optBoolean("min_zoom_enabled", false),
                minZoomPercent = o.optInt("min_zoom_percent", 50).coerceIn(ZOOM_LIMIT_MIN_PCT, ZOOM_LIMIT_MAX_PCT),
                maxZoomEnabled = o.optBoolean("max_zoom_enabled", false),
                maxZoomPercent = o.optInt("max_zoom_percent", 400).coerceIn(ZOOM_LIMIT_MIN_PCT, ZOOM_LIMIT_MAX_PCT),
                canvasMinZoomPercent = o.optInt("canvas_min_zoom_percent", 2).coerceIn(1, 100),
                canvasMaxZoomPercent = o.optInt("canvas_max_zoom_percent", 6400).coerceIn(200, 100000),
                cacheMemoryMb = o.optInt("cache_memory_mb", 0).let {
                    if (it <= 0) 0 else it.coerceIn(com.xnotes.canvas.CacheBudget.MIN_MB, com.xnotes.canvas.CacheBudget.MAX_MB)
                },
                maxCacheResolution = o.optInt("max_cache_resolution", 2048).coerceIn(1024, 4096),
                tabMemoryMb = o.optInt("tab_memory_mb", 0).let { if (it <= 0) 0 else it.coerceAtLeast(com.xnotes.core.tabs.TabBudget.MIN_MB) },
                disableFrontBuffering = o.optBoolean("disable_front_buffering", false),
                startFullscreen = if (o.has("start_fullscreen")) o.getBoolean("start_fullscreen") else null,
                openInTabs = o.optBoolean("open_in_tabs", false),
                keepScreenOn = o.optBoolean("keep_screen_on", false),
                scrollMomentum = o.optBoolean("scroll_momentum", true),
                codeThemePath = o.optString("code_theme_path").ifEmpty { null },
                codeThemeName = o.optString("code_theme_name").ifEmpty { null },
                defaultCodeLanguage = o.optString("default_code_language", "cpp")
                    .lowercase().trim().ifEmpty { "cpp" },
                lastCodeLanguage = o.optString("last_code_language").lowercase().trim(),
                markdownInput = o.optBoolean("markdown_input", true),
                mathInput = o.optBoolean("math_input", true),
                mathOcrModel = com.xnotes.platform.MathOcrManifest.normalizeId(
                    o.optString("math_model", com.xnotes.platform.MathOcrManifest.DEFAULT_MODEL),
                ),
                mathLlmUrl = o.optString("math_llm_url", "").trim().take(2048),
                mathLlmModel = o.optString("math_llm_model", "").trim().take(256),
                mathLlmPrompt = o.optString("math_llm_prompt", "").take(8000),
                slashCommands = o.optBoolean("slash_commands", true),
                translateCallouts = o.optBoolean("translate_callouts", true),
                switcherLayouts = o.optJSONArray("switcher_layouts")?.let { a ->
                    (0 until a.length()).mapNotNull { ExplorerLayout.fromId(a.optString(it)) }.distinct()
                } ?: ExplorerLayout.entries,
                sidebarRecent = o.optBoolean("sidebar_recent", true),
                sidebarTemplates = o.optBoolean("sidebar_templates", true),
                sidebarPinned = o.optBoolean("sidebar_pinned", true),
                sidebarColours = o.optBoolean("sidebar_colours", true),
                sidebarTrash = o.optBoolean("sidebar_trash", true),
                sidebarFiles = o.optBoolean("sidebar_files", true),
                sidebarAbout = o.optBoolean("sidebar_about", true),
                sidebarSync = o.optBoolean("sidebar_sync", true),
                syncService = o.optString("sync_service", "gdrive").let { id ->
                    if (id == "gdrive" || id == "nextcloud" || id == "filen" || id == "dropbox" || id == "webdav") id else "gdrive"
                },
                syncDownloads = o.optString("sync_downloads", "open").takeIf { it == "open" || it == "auto" } ?: "open",
                syncInterval = o.optInt("sync_interval", 3).takeIf { it in SYNC_INTERVALS } ?: 3,
                syncWifiOnly = o.optBoolean("sync_wifi_only", false),
                homeOpensTo = o.optString("home_opens_to", "top").let { if (it == "last" || it == "shelves") it else "top" },
                dateStyle = o.optString("date_style", "day").let { if (it == "relative" || it == "date") it else "day" },
                tapPreviews = o.optBoolean("tap_previews", false),
                importPdfAs = o.optString("import_pdf_as", "ask").let { if (it == "pdf" || it == "note") it else "ask" },
                autoImportSdocx = o.optBoolean("auto_import_sdocx", false),
                trashDays = o.optInt("trash_days", 30).let { if (it == TRASH_FOREVER || it in 0..365) it else 30 },
                perFolderViews = o.optBoolean("per_folder_views", false),
                showFolderCounts = o.optBoolean("show_folder_counts", true),
                showExtensions = o.optBoolean("show_extensions", false),
                hideDotItems = o.optBoolean("hide_dot_items", true),
                readerDark = if (o.has("reader_dark")) o.optBoolean("reader_dark") else null,
                pdfHeadingBookmarks = o.optBoolean("pdf_heading_bookmarks", true),
                shareEnabled = o.optBoolean("share_enabled", false),
                hiddenShapes = o.optJSONArray("hidden_shapes")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).ifEmpty { null } }.toSet() }.orEmpty(),
                selectionBarLayout = selectionBarLayout(o.optJSONArray("selection_bar_layout")),
                autoScrollSpeed = o.optInt("autoscroll_speed", AUTOSCROLL_DEFAULT).coerceIn(AUTOSCROLL_MIN, AUTOSCROLL_MAX),
                automaticUpdates = o.optBoolean("automatic_updates", true),
                browserHomepage = o.optString("browser_homepage", BROWSER_DEFAULT_HOMEPAGE).trim().take(2048).let { u ->
                    val low = u.lowercase()
                    if (low.startsWith("https://") || low.startsWith("http://") || low == "about:blank") u else BROWSER_DEFAULT_HOMEPAGE
                },
                browserSearchEngine = o.optString("browser_search_engine", "ddg").takeIf { it in BROWSER_SEARCH_ENGINES } ?: "ddg",
                browserOfflineOnly = o.optBoolean("browser_offline_only", true),
                browserHttpsOnly = o.optBoolean("browser_https_only", true),
                browserJavaScript = o.optBoolean("browser_javascript", true),
                browserThirdPartyCookies = o.optBoolean("browser_third_party_cookies", false),
                browserPrivateMode = o.optBoolean("browser_private_mode", false),
                browserSafeBrowsing = o.optBoolean("browser_safe_browsing", true),
            )
        }
    }
}
