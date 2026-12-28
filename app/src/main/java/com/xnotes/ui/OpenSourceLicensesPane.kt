package com.xnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

/**
 * The in-app open-source licence browser, reached from About.
 *
 * The catalogue below lists the components bundled with the app (and the proprietary
 * SDK notices that ship alongside them); each row opens the full licence text stored in
 * `assets/licenses` or next to the bundled font. Keep this list in step with `REUSE.toml`
 * and `gradle/libs.versions.toml`.
 */
@Composable
fun OpenSourceLicensesPane(onClose: () -> Unit) {
    var selected by remember { mutableStateOf<LicenseEntry?>(null) }
    BackHandler {
        if (selected != null) selected = null else onClose()
    }
    val entry = selected
    if (entry == null) {
        LicenseList(onBack = onClose, onOpen = { selected = it })
    } else {
        LicenseDetail(entry, onBack = { selected = null })
    }
}

private data class LicenseEntry(
    val name: String,
    val license: String,
    val copyright: String? = null,
    val bodyAsset: String,
    val noteRes: Int? = null,
    val url: String? = null,
)

private data class LicenseSection(
    val titleRes: Int,
    val entries: List<LicenseEntry>,
)

private val licenseSections = listOf(
    LicenseSection(
        R.string.licenses_section_app,
        listOf(
            LicenseEntry(
                name = "Polars",
                license = "MIT License",
                copyright = "2026 Gustavo Henrique Freitas de Resende (ResendeGHF)",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_polars,
            ),
        ),
    ),
    LicenseSection(
        R.string.licenses_section_community,
        listOf(
            LicenseEntry(
                name = "xnotes-android",
                license = "MIT License",
                copyright = "2026 Shardul Vikram Singh",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_xnotes,
                url = "https://github.com/shardulvs/xnotes-android",
            ),
            LicenseEntry(
                name = "Sponka",
                license = "MIT License",
                copyright = "2026 Erik Vanek (NeDDy3z); 2026 Shardul Vikram Singh",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_sponka,
                url = "https://github.com/NeDDy3z/Sponka",
            ),
            LicenseEntry(
                name = "Cryptomator",
                license = "GPL-3.0-only (design inspiration; no code bundled)",
                copyright = "Skymatic GmbH and Cryptomator contributors",
                bodyAsset = "licenses/Cryptomator.txt",
                noteRes = R.string.license_note_cryptomator,
                url = "https://github.com/cryptomator/cryptomator",
            ),
        ),
    ),
    LicenseSection(
        R.string.licenses_section_libraries,
        listOf(
            LicenseEntry(
                name = "AndroidX & Jetpack Compose",
                license = "Apache License 2.0",
                copyright = "The Android Open Source Project",
                bodyAsset = "licenses/Apache-2.0.txt",
                noteRes = R.string.license_note_androidx,
            ),
            LicenseEntry(
                name = "Kotlin standard library",
                license = "Apache License 2.0",
                copyright = "JetBrains s.r.o.",
                bodyAsset = "licenses/Apache-2.0.txt",
            ),
            LicenseEntry(
                name = "kotlinx.coroutines",
                license = "Apache License 2.0",
                copyright = "JetBrains s.r.o.",
                bodyAsset = "licenses/Apache-2.0.txt",
            ),
            LicenseEntry(
                name = "Apache PDFBox for Android",
                license = "Apache License 2.0",
                copyright = "The Apache Software Foundation",
                bodyAsset = "licenses/Apache-2.0.txt",
                noteRes = R.string.license_note_pdfbox,
            ),
            LicenseEntry(
                name = "AndroidSVG",
                license = "Apache License 2.0",
                copyright = "AndroidSVG contributors",
                bodyAsset = "licenses/Apache-2.0.txt",
            ),
            LicenseEntry(
                name = "CommonMark & GFM extensions",
                license = "BSD 2-Clause License",
                copyright = "CommonMark contributors",
                bodyAsset = "licenses/BSD-2-Clause.txt",
                noteRes = R.string.license_note_commonmark,
            ),
            LicenseEntry(
                name = "LaTeX renderer",
                license = "MIT License",
                copyright = "huarangmeng",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_latex,
            ),
            LicenseEntry(
                name = "ONNX Runtime for Android",
                license = "MIT License",
                copyright = "Microsoft Corporation",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_onnx,
            ),
            LicenseEntry(
                name = "Bouncy Castle",
                license = "Bouncy Castle Licence",
                copyright = "The Legion of the Bouncy Castle Inc.",
                bodyAsset = "licenses/Bouncy-Castle.txt",
                noteRes = R.string.license_note_bouncy_castle,
            ),
            LicenseEntry(
                name = "RxJava 2 & RxAndroid",
                license = "Apache License 2.0",
                copyright = "RxJava contributors",
                bodyAsset = "licenses/Apache-2.0.txt",
            ),
            LicenseEntry(
                name = "HiddenApiBypass",
                license = "Apache License 2.0",
                copyright = "LSPosed contributors",
                bodyAsset = "licenses/Apache-2.0.txt",
            ),
            LicenseEntry(
                name = "Material Color Utilities",
                license = "Apache License 2.0",
                copyright = "Google LLC",
                bodyAsset = "licenses/material-color-utilities.txt",
                noteRes = R.string.license_note_material_color,
            ),
            LicenseEntry(
                name = "kuiver",
                license = "Apache License 2.0",
                copyright = "Justus Kreutzfeld (justdeko)",
                bodyAsset = "licenses/Apache-2.0.txt",
                noteRes = R.string.license_note_kuiver,
            ),
        ),
    ),
    LicenseSection(
        R.string.licenses_section_fonts,
        listOf(
            LicenseEntry(
                name = "Fira Code",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2014-2020 The Fira Code Project Authors (https://github.com/tonsky/FiraCode)",
                bodyAsset = "fonts/fira-code/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Fira Sans",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright (c) 2012-2015, The Mozilla Foundation and Telefonica S.A.",
                bodyAsset = "fonts/fira-sans/LICENSE.txt",
            ),
            LicenseEntry(
                name = "IBM Plex Mono",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright © 2017 IBM Corp. with Reserved Font Name \"Plex\"",
                bodyAsset = "fonts/ibm-plex-mono/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Inter",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2020 The Inter Project Authors (https://github.com/rsms/inter)",
                bodyAsset = "fonts/inter/LICENSE.txt",
            ),
            LicenseEntry(
                name = "JetBrains Mono",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2020 The JetBrains Mono Project Authors (https://github.com/JetBrains/JetBrainsMono)",
                bodyAsset = "fonts/jetbrains-mono/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Lato",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright (c) 2010-2014 by tyPoland Lukasz Dziedzic (team@latofonts.com) with Reserved Font Name \"Lato\"",
                bodyAsset = "fonts/lato/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Lora",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2011 The Lora Project Authors (https://github.com/cyrealtype/Lora-Cyrillic), with Reserved Font Name \"Lora\".",
                bodyAsset = "fonts/lora/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Montserrat",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2024 The Montserrat.Git Project Authors (https://github.com/JulietaUla/Montserrat.git)",
                bodyAsset = "fonts/montserrat/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Nunito",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2014 The Nunito Project Authors (https://github.com/googlefonts/nunito)",
                bodyAsset = "fonts/nunito/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Open Sans",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2020 The Open Sans Project Authors (https://github.com/googlefonts/opensans)",
                bodyAsset = "fonts/open-sans/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Playfair Display",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2017 The Playfair Display Project Authors (https://github.com/clauseggers/Playfair-Display), with Reserved Font Name \"Playfair Display\"",
                bodyAsset = "fonts/playfair-display/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Poppins",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2020 The Poppins Project Authors (https://github.com/itfoundry/Poppins)",
                bodyAsset = "fonts/poppins/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Raleway",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2010 The Raleway Project Authors (impallari@gmail.com), with Reserved Font Name \"Raleway\".",
                bodyAsset = "fonts/raleway/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Roboto",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2011 The Roboto Project Authors (https://github.com/googlefonts/roboto-classic)",
                bodyAsset = "fonts/roboto/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Roboto Mono",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2015 The Roboto Mono Project Authors (https://github.com/googlefonts/robotomono)",
                bodyAsset = "fonts/roboto-mono/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Source Code Pro",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2010, 2012 Adobe Systems Incorporated (http://www.adobe.com/), with Reserved Font Name 'Source'. All Rights Reserved. Source is a trademark of Adobe Systems Incorporated in the United States and/or other countries.",
                bodyAsset = "fonts/source-code-pro/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Source Sans 3",
                license = "SIL Open Font License 1.1",
                copyright = "Copyright 2010-2020 Adobe (http://www.adobe.com/), with Reserved Font Name 'Source'. All Rights Reserved. Source is a trademark of Adobe in the United States and/or other countries.",
                bodyAsset = "fonts/source-sans-3/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Ubuntu",
                license = "Ubuntu Font Licence 1.0",
                copyright = "Canonical Ltd.",
                bodyAsset = "fonts/ubuntu/LICENSE.txt",
            ),
            LicenseEntry(
                name = "Ubuntu Mono",
                license = "Ubuntu Font Licence 1.0",
                copyright = "Canonical Ltd.",
                bodyAsset = "fonts/ubuntu-mono/LICENSE.txt",
            ),
        ),
    ),
    LicenseSection(
        R.string.licenses_section_native,
        listOf(
            LicenseEntry(
                name = "PDFium",
                license = "BSD-3-Clause / Apache License 2.0",
                copyright = "The PDFium Authors",
                bodyAsset = "licenses/PDFium.txt",
                noteRes = R.string.license_note_pdfium,
            ),
            LicenseEntry(
                name = "tree-sitter",
                license = "MIT License",
                copyright = "2018-2024 Max Brunsfeld",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_tree_sitter,
            ),
            LicenseEntry(
                name = "tree-sitter grammars",
                license = "MIT License",
                copyright = "tree-sitter grammar authors",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_tree_sitter_grammars,
            ),
            LicenseEntry(
                name = "tree-sitter Unicode data",
                license = "Unicode License v3",
                copyright = "Unicode, Inc.",
                bodyAsset = "licenses/tree-sitter-unicode.txt",
            ),
            LicenseEntry(
                name = "Abseil C++",
                license = "Apache License 2.0",
                copyright = "The Abseil Authors",
                bodyAsset = "licenses/Apache-2.0.txt",
            ),
            LicenseEntry(
                name = "cpu_features",
                license = "Apache License 2.0",
                copyright = "The CPU Features Authors",
                bodyAsset = "licenses/Apache-2.0.txt",
            ),
            LicenseEntry(
                name = "Anti-Grain Geometry",
                license = "Anti-Grain Geometry License",
                copyright = "Maxim Shemanarev",
                bodyAsset = "licenses/AGG.txt",
            ),
            LicenseEntry(
                name = "Dragonbox",
                license = "Boost Software License 1.0",
                copyright = "Junekey Jeon",
                bodyAsset = "licenses/BSL-1.0.txt",
                noteRes = R.string.license_note_dragonbox,
            ),
            LicenseEntry(
                name = "fast_float",
                license = "MIT License",
                copyright = "The fast_float authors",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_fast_float,
            ),
            LicenseEntry(
                name = "FreeType",
                license = "FreeType Project License",
                copyright = "The FreeType Project",
                bodyAsset = "licenses/FTL.txt",
                noteRes = R.string.license_note_freetype,
            ),
            LicenseEntry(
                name = "HarfBuzz",
                license = "MIT License (Modern Variant)",
                copyright = "The HarfBuzz Project Authors",
                bodyAsset = "licenses/MIT-Modern-Variant.txt",
            ),
            LicenseEntry(
                name = "ICU",
                license = "Unicode License v3",
                copyright = "Unicode, Inc.",
                bodyAsset = "licenses/ICU.txt",
            ),
            LicenseEntry(
                name = "Little CMS",
                license = "MIT License",
                copyright = "Marti Maria Saguer",
                bodyAsset = "licenses/MIT.txt",
            ),
            LicenseEntry(
                name = "libjpeg-turbo",
                license = "IJG / BSD-3-Clause",
                copyright = "Thomas G. Lane and the libjpeg-turbo Project",
                bodyAsset = "licenses/libjpeg-turbo.txt",
            ),
            LicenseEntry(
                name = "OpenJPEG",
                license = "BSD 2-Clause License",
                copyright = "Université catholique de Louvain (UCL) and contributors",
                bodyAsset = "licenses/BSD-2-Clause.txt",
            ),
            LicenseEntry(
                name = "zlib",
                license = "zlib License",
                copyright = "Jean-loup Gailly and Mark Adler",
                bodyAsset = "licenses/Zlib.txt",
            ),
        ),
    ),
    LicenseSection(
        R.string.licenses_section_assets,
        listOf(
            LicenseEntry(
                name = "Base2Tone-nvim colour presets",
                license = "MIT License",
                copyright = "Bram de Haan",
                bodyAsset = "licenses/base2tone.txt",
            ),
            LicenseEntry(
                name = "gemoji emoji names",
                license = "MIT License",
                copyright = "2019 GitHub, Inc.",
                bodyAsset = "licenses/gemoji.txt",
            ),
            LicenseEntry(
                name = "nvim-treesitter highlight queries",
                license = "Apache License 2.0",
                copyright = "nvim-treesitter contributors",
                bodyAsset = "licenses/Apache-2.0.txt",
            ),
            LicenseEntry(
                name = "tree-sitter highlight queries",
                license = "MIT License",
                copyright = "tree-sitter grammar authors",
                bodyAsset = "licenses/MIT.txt",
            ),
        ),
    ),
    LicenseSection(
        R.string.licenses_section_notices,
        listOf(
            LicenseEntry(
                name = "Google ML Kit Digital Ink Recognition",
                license = "ML Kit Terms of Service",
                copyright = "Google LLC",
                bodyAsset = "licenses/ML-Kit.txt",
                noteRes = R.string.license_note_mlkit,
            ),
            LicenseEntry(
                name = "Onyx BOOX SDK",
                license = "Proprietary",
                copyright = "Onyx International Inc.",
                bodyAsset = "licenses/Onyx-SDK.txt",
                noteRes = R.string.license_note_onyx,
            ),
            LicenseEntry(
                name = "TexTeller 3.0 model",
                license = "Apache License 2.0",
                copyright = "OleehyO and TexTeller contributors",
                bodyAsset = "licenses/Apache-2.0.txt",
                noteRes = R.string.license_note_texteller,
            ),
            LicenseEntry(
                name = "pix2text-mfr 1.5 model",
                license = "MIT License",
                copyright = "Pix2Text contributors",
                bodyAsset = "licenses/MIT.txt",
                noteRes = R.string.license_note_pix2text,
            ),
            LicenseEntry(
                name = "PP-FormulaNet-L 1.0 model",
                license = "Apache License 2.0",
                copyright = "PaddlePaddle and PaddleOCR contributors",
                bodyAsset = "licenses/Apache-2.0.txt",
                noteRes = R.string.license_note_pp_formulanet,
            ),
            LicenseEntry(
                name = "Whisper Tiny ONNX model",
                license = "Apache License 2.0",
                copyright = "OpenAI Whisper; ONNX conversion by Xenova/Transformers.js",
                bodyAsset = "licenses/Apache-2.0.txt",
                noteRes = R.string.license_note_whisper,
            ),
        ),
    ),
)

@Composable
private fun LicenseList(onBack: () -> Unit, onOpen: (LicenseEntry) -> Unit) {
    val palette = LocalPalette.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        XnotesIcons.prev,
                        stringResource(R.string.back),
                        tint = palette.text.toComposeColor(),
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    stringResource(R.string.about_open_source_licenses),
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                stringResource(R.string.licenses_intro),
                color = palette.textDim.toComposeColor(),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                licenseSections.forEach { section ->
                    item(key = "header-${section.titleRes}") {
                        Text(
                            stringResource(section.titleRes),
                            color = palette.accent.toComposeColor(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
                        )
                    }
                    items(section.entries, key = { it.name + "|" + it.bodyAsset }) { entry ->
                        LicenseRow(entry) { onOpen(entry) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LicenseRow(entry: LicenseEntry, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.name, color = palette.text.toComposeColor(), fontSize = 14.sp)
            Spacer(Modifier.height(2.dp))
            Text(entry.license, color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        }
        Icon(
            XnotesIcons.chevronRight,
            null,
            tint = palette.textDim.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun LicenseDetail(entry: LicenseEntry, onBack: () -> Unit) {
    val palette = LocalPalette.current
    val ctx = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val body = remember(entry.bodyAsset) {
        runCatching {
            ctx.assets.open(entry.bodyAsset).bufferedReader().use { it.readText() }
        }.getOrElse {
            ctx.getString(R.string.license_text_unavailable)
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        XnotesIcons.prev,
                        stringResource(R.string.licenses_back_to_list),
                        tint = palette.text.toComposeColor(),
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    entry.name,
                    color = palette.text.toComposeColor(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 28.dp),
            ) {
                Text(entry.license, color = palette.accent.toComposeColor(), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                entry.copyright?.let {
                    Spacer(Modifier.height(3.dp))
                    Text(it, color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                }
                entry.noteRes?.let {
                    Spacer(Modifier.height(3.dp))
                    Text(stringResource(it), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                }
                entry.url?.let { url ->
                    Spacer(Modifier.height(3.dp))
                    Text(
                        url,
                        color = palette.accent.toComposeColor(),
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { uriHandler.openUri(url) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(palette.surface.toComposeColor())
                        .padding(12.dp),
                ) {
                    SelectionContainer {
                        Text(
                            body,
                            color = palette.text.toComposeColor(),
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}
