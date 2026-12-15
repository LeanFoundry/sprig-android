package app.sprig.browser.ui

import app.sprig.browser.AddressInput

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.concept.storage.BookmarksStorage
import mozilla.components.concept.storage.HistoryStorage

data class Suggestion(val title: String, val url: String, val kind: Kind, val tabId: String? = null) {
    enum class Kind(val icon: ImageVector) {
        SEARCH(Icons.Filled.Search), ADDRESS(Icons.Filled.Public), TAB(Icons.Filled.Tab), BOOKMARK(Icons.Filled.Star), HISTORY(Icons.Filled.History)
    }
}

/** Address editing: a text field next to where the toolbar sits, with suggestions from tabs, bookmarks, history. */
@Composable
fun AddressEditor(
    initial: String,
    atBottom: Boolean,
    browserState: () -> BrowserState,
    history: HistoryStorage,
    bookmarks: BookmarksStorage,
    onGo: (String) -> Unit,
    onSwitchTab: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    var suggestions by remember { mutableStateOf(emptyList<Suggestion>()) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(value.text) {
        val q = value.text.trim()
        if (q.isEmpty() || q == initial) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(80)
        suggestions = buildSuggestions(q, browserState(), history, bookmarks)
    }

    val field = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
            IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cancel") }
            TextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                placeholder = { androidx.compose.material3.Text("Search or enter address") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                    autoCorrectEnabled = false,
                ),
                keyboardActions = KeyboardActions(onGo = { if (value.text.isNotBlank()) onGo(value.text) }),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            if (value.text.isNotEmpty()) {
                IconButton(onClick = { value = TextFieldValue("") }) { Icon(Icons.Filled.Close, "Clear") }
            }
            if (initial.isNotEmpty() && value.text == initial) {
                IconButton(onClick = { onCopy(initial) }) { Icon(Icons.Filled.ContentCopy, "Copy address") }
            }
        }
    }
    val list = @Composable { modifier: Modifier ->
        LazyColumn(modifier = modifier, reverseLayout = atBottom) {
            items(suggestions, key = { it.kind.name + it.url + it.tabId }) { s ->
                ListRow(
                    title = s.title,
                    subtitle = if (s.kind == Suggestion.Kind.SEARCH || s.kind == Suggestion.Kind.ADDRESS) null else s.url,
                    icon = s.kind.icon,
                    onClick = { if (s.tabId != null) onSwitchTab(s.tabId) else onGo(s.url) },
                )
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
            if (atBottom) {
                list(Modifier.weight(1f))
                HorizontalDivider()
                field()
            } else {
                field()
                HorizontalDivider()
                list(Modifier.weight(1f))
            }
        }
    }
}

private suspend fun buildSuggestions(
    q: String,
    state: BrowserState,
    history: HistoryStorage,
    bookmarks: BookmarksStorage,
): List<Suggestion> = withContext(Dispatchers.IO) {
    val first = if (AddressInput.isAddress(q)) Suggestion.Kind.ADDRESS else Suggestion.Kind.SEARCH
    val out = mutableListOf(Suggestion(q, q, first))
    val needle = q.lowercase()
    state.tabs.filter {
        it.content.url.lowercase().contains(needle) || it.content.title.lowercase().contains(needle)
    }.take(3).forEach {
        val shown = AddressInput.display(it.content.url)
        out += Suggestion(it.content.title.ifBlank { shown }, shown, Suggestion.Kind.TAB, it.id)
    }
    val seen = out.map { it.url }.toMutableSet()
    bookmarks.searchBookmarks(q, 5).getOrNull().orEmpty().forEach { b ->
        val url = b.url ?: return@forEach
        if (seen.add(url)) out += Suggestion(b.title?.ifBlank { url } ?: url, url, Suggestion.Kind.BOOKMARK)
    }
    runCatching { history.getSuggestions(q, 8) }.getOrDefault(emptyList()).forEach { h ->
        if (seen.add(h.url)) out += Suggestion(h.title?.ifBlank { h.url } ?: h.url, h.url, Suggestion.Kind.HISTORY)
    }
    out
}
