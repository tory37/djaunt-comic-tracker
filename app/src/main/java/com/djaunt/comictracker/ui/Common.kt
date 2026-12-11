package com.djaunt.comictracker.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import com.djaunt.comictracker.ui.theme.Comic
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.Optional
import com.djaunt.comictracker.model.ReadingList

data class Progress(val read: Int, val total: Int) {
    val fraction: Float get() = if (total == 0) 0f else read.toFloat() / total
    val percent: Int get() = (fraction * 100).toInt()
}

/** The list's main story: everything before its optional books (see [Optional]). */
val ReadingList.mainItems: List<Item> get() = Optional.mainItems(this)

/** How far through the main story: the optional books at the end aren't counted. */
fun ReadingList.progress(read: Map<String, Long>): Progress =
    mainItems.let { m -> Progress(m.count { it.key in read }, m.size) }

/** How many of the optional books at the end (outside continuity, Injustice) are read. */
fun ReadingList.optionalProgress(read: Map<String, Long>): Progress =
    Optional.extraItems(this).let { e -> Progress(e.count { it.key in read }, e.size) }

/** The first unread line of the main story; null once it's all read. */
fun ReadingList.upNext(read: Map<String, Long>) = mainItems.firstOrNull { it.key !in read }

/** "+ 3 of 12 optional books read", or null for a list without optional books. */
fun optionalLine(p: Progress): String? = when {
    p.total == 0 -> null
    p.read == 0 -> "+ ${p.total} optional ${if (p.total == 1) "book" else "books"} at the end"
    p.read == p.total -> "+ all ${p.total} optional ${if (p.total == 1) "book" else "books"} read"
    else -> "+ ${p.read} of ${p.total} optional books read"
}

fun shareText(context: Context, subject: String, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, subject))
}

private val urlRegex = Regex("""https?://[^\s)]+""")

/** Text with any URLs made tappable. */
@Composable
fun LinkifiedText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated = remember(text, linkColor) {
        buildAnnotatedString {
            var last = 0
            for (m in urlRegex.findAll(text)) {
                append(text.substring(last, m.range.first))
                withLink(
                    LinkAnnotation.Url(
                        m.value,
                        TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                    )
                ) { append(m.value) }
                last = m.range.last + 1
            }
            append(text.substring(last))
        }
    }
    Text(annotated, modifier = modifier, style = style, color = color)
}

/** A search box for the masthead: white text on the night sky. Takes the focus when it appears. */
@Composable
fun MastheadSearchField(query: String, onQueryChange: (String) -> Unit, placeholder: String, autoFocus: Boolean = true) {
    val c = Comic.colors
    val focus = remember { FocusRequester() }
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            cursorColor = c.accentBright,
            focusedIndicatorColor = c.accentBright,
            unfocusedIndicatorColor = Color.White.copy(alpha = 0.6f),
            focusedPlaceholderColor = Color.White.copy(alpha = 0.75f),
            unfocusedPlaceholderColor = Color.White.copy(alpha = 0.75f),
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
}
