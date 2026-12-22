package com.medram.aurelplayer.player

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow

/** The texts on the screen that do not fit into their place. Those that end in dots there do so here. */
internal fun ComposeTestRule.cutTexts(): List<String> =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
        val layout = ArrayList<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layout)
        layout.firstOrNull()?.takeIf(::isCut)?.layoutInput?.let { if (it.overflow == TextOverflow.Ellipsis) "${it.text.text}…" else it.text.text }
    }

/** What the layout itself says of its overflow goes by the room there was and not by the place it took. Where a line is broken, the space at its end counts as well. */
private fun isCut(t: TextLayoutResult): Boolean = t.multiParagraph.let { p ->
    p.didExceedMaxLines || p.height > t.size.height + 1 || (0 until p.lineCount).any(t::isLineEllipsized) || p.lineCount == 1 && p.getLineWidth(0) > t.size.width + 1
}
