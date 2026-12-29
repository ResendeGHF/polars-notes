package com.xnotes.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons

/**
 * Floating "Go Back" + "Forget" buttons over the canvas's right-bottom corner, shown while any
 * in-note link jump can be undone ([Editor.pdfLinkBackStack] non-empty). The shared trail covers
 * self note-link buttons and PDF/clickable links to pages or coordinates in this note. "Go Back"
 * pops one jump at a time back to the start; "Forget" drops the whole trail and the buttons vanish.
 */
@Composable
fun BoxScope.PdfLinkBackButtons(editor: Editor) {
    if (!editor.canGoBackPdfLink) return
    FloatingSheetBar(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(LocalToolbarCover.current)
            .padding(end = 16.dp, bottom = 24.dp),
    ) {
        SheetButton(
            stringResource(R.string.pdf_link_back),
            kind = ButtonKind.CONFIRM,
            icon = XnotesIcons.undo,
        ) { editor.goBackPdfLink() }
        SheetButton(
            stringResource(R.string.pdf_link_forget),
            kind = ButtonKind.PLAIN,
            icon = XnotesIcons.close,
        ) { editor.forgetPdfLinkHistory() }
    }
}
