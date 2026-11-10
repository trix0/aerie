package app.aerie.ui.canvas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import app.aerie.projects.domain.LinkRule
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.isMac
import app.aerie.ui.common.openLink
import app.aerie.ui.terminal.LocalLinkRules
import app.aerie.ui.terminal.TerminalLink
import app.aerie.ui.terminal.linksIn

/**
 * Links in a note's editable text: web links and what the project's link rules detect (e.g. `INT-14074`) are drawn
 * underlined, and Ctrl+click (Cmd+click on macOS) opens one; a plain click still places the cursor for editing.
 */
class NoteLinks(private val rules: List<LinkRule>) {
    var layout: TextLayoutResult? = null

    val transformation = VisualTransformation { text ->
        val links = linksIn(text.text, rules)
        if (links.isEmpty()) return@VisualTransformation TransformedText(text, OffsetMapping.Identity)
        val styled = AnnotatedString.Builder(text).apply {
            links.forEach { addStyle(LINK_STYLE(), it.columns.first, it.columns.last + 1) }
        }.toAnnotatedString()
        TransformedText(styled, OffsetMapping.Identity)
    }

    fun linkAt(text: String, position: Offset): TerminalLink? {
        val l = layout ?: return null
        if (position.y > l.size.height) return null
        val offset = l.getOffsetForPosition(position)
        // getOffsetForPosition gives the gap nearest the pointer: the character is the one it falls on.
        return linksIn(text, rules).firstOrNull { offset in it.columns && l.getBoundingBox(offset).contains(position) }
            ?: linksIn(text, rules).firstOrNull { (offset - 1) in it.columns && l.getBoundingBox(offset - 1).contains(position) }
    }

    private companion object {
        val LINK_STYLE = { SpanStyle(color = AerieColors.accent, textDecoration = TextDecoration.Underline) }
    }
}

@Composable
fun rememberNoteLinks(): NoteLinks {
    val rules = LocalLinkRules.current
    return remember(rules) { NoteLinks(rules) }
}

/**
 * Ctrl/Cmd+click on a link in [text] opens it (before the text field moves its cursor); with Ctrl/Cmd held over a
 * link the pointer is a hand.
 */
@Composable
fun Modifier.noteLinkClicks(links: NoteLinks, text: String): Modifier {
    val currentText by rememberUpdatedState(text)
    var overLink by remember { mutableStateOf(false) }
    return this
        .pointerHoverIcon(if (overLink) PointerIcon.Hand else PointerIcon.Text)
        .pointerInput(links) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull() ?: continue
                    val opener = if (isMac) event.keyboardModifiers.isMetaPressed else event.keyboardModifiers.isCtrlPressed
                    val link = if (opener) links.linkAt(currentText, change.position) else null
                    overLink = link != null
                    if (link != null && event.type == PointerEventType.Press && event.buttons.isPrimaryPressed) {
                        change.consume()
                        openLink(link.url)
                    }
                }
            }
        }
}
