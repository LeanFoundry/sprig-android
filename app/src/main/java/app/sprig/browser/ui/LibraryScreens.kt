package app.sprig.browser.ui

import mozilla.components.browser.state.action.DownloadAction
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sprig.browser.BrowserActivity
import app.sprig.browser.Components
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.state.content.DownloadState
import mozilla.components.concept.storage.BookmarkNode
import mozilla.components.concept.storage.BookmarkNodeType
import app.sprig.browser.Places
import mozilla.components.concept.storage.VisitInfo
import mozilla.components.concept.storage.VisitType
import mozilla.components.lib.state.ext.observeAsComposableState

private const val HISTORY_PAGE = 100L

/** Visits that are not pages the user opened. */
internal val HIDDEN_VISITS = listOf(VisitType.REDIRECT_PERMANENT, VisitType.REDIRECT_TEMPORARY, VisitType.EMBED,
    VisitType.RELOAD, VisitType.DOWNLOAD, VisitType.FRAMED_LINK)

@Composable
fun HistoryScreen(components: Components, onOpen: (String) -> Unit, onBack: () -> Unit) {
    var visits by remember { mutableStateOf(emptyList<VisitInfo>()) }
    var exhausted by remember { mutableStateOf(false) }
    var reloads by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()

    suspend fun loadMore(reset: Boolean) {
        val offset = if (reset) 0L else visits.size.toLong()
        val page = withContext(Dispatchers.IO) { components.history.getVisitsPaginated(offset, HISTORY_PAGE, HIDDEN_VISITS) }
        visits = if (reset) page else visits + page
        exhausted = page.size < HISTORY_PAGE
    }
    LaunchedEffect(reloads) { loadMore(reset = true) }
    val nearEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
    LaunchedEffect(nearEnd) { if (!exhausted && visits.isNotEmpty() && nearEnd >= visits.size - 10) loadMore(false) }

    ScreenScaffold("History", onBack, actions = {
        IconButton(onClick = {
            scope.launch {
                withContext(Dispatchers.IO) { components.history.deleteEverything() }
                reloads++
            }
        }) { Icon(Icons.Filled.Delete, "Clear history") }
    }) {
        if (visits.isEmpty()) {
            EmptyText("Pages you visit appear here.")
        } else {
            LazyColumn(state = list) {
                items(visits.distinctBy { it.url to it.visitTime / 60_000 }, key = { it.url + it.visitTime }) { v ->
                    ListRow(
                        title = v.title?.takeIf { it.isNotBlank() } ?: v.url,
                        subtitle = visitedAgo(v.visitTime) + " · " + v.url.substringAfter("://"),
                        subtitleOneLine = true,
                        icon = Icons.Filled.History,
                        trailing = {
                            IconButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { components.history.deleteVisitsFor(v.url) }
                                    visits = visits.filter { it.url != v.url }
                                }
                            }) { Icon(Icons.Filled.Close, "Remove") }
                        },
                        onClick = { onOpen(v.url) },
                    )
                }
            }
        }
    }
}

@Composable
fun BookmarksScreen(components: Components, onOpen: (String) -> Unit, onBack: () -> Unit) {
    var folder by remember { mutableStateOf(Places.MOBILE_ROOT) }
    var node by remember { mutableStateOf<BookmarkNode?>(null) }
    var reloads by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(folder, reloads) {
        node = withContext(Dispatchers.IO) { components.bookmarks.getTree(folder, recursive = false).getOrNull() }
    }
    val atRoot = folder == Places.MOBILE_ROOT
    val title = if (atRoot) "Bookmarks" else node?.title?.ifBlank { null } ?: "Folder"
    ScreenScaffold(title, onBack = {
        val parent = node?.parentGuid
        if (atRoot || parent == null || parent == Places.ROOT) {
            if (atRoot) onBack() else folder = Places.MOBILE_ROOT
        } else {
            folder = parent
        }
    }) {
        val children = node?.children.orEmpty().filter { it.type != BookmarkNodeType.SEPARATOR }
        if (children.isEmpty()) {
            EmptyText("Use ⋮ → Bookmark to save the page you're on.")
        } else {
            LazyColumn {
                items(children, key = { it.guid }) { b ->
                    if (b.type == BookmarkNodeType.FOLDER) {
                        ListRow(b.title?.ifBlank { null } ?: "Folder", icon = Icons.Filled.Folder,
                            onClick = { folder = b.guid })
                    } else {
                        ListRow(
                            title = b.title?.ifBlank { null } ?: b.url.orEmpty(),
                            subtitle = b.url,
                            icon = Icons.Filled.Star,
                            trailing = {
                                IconButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { components.bookmarks.deleteNode(b.guid) }
                                        reloads++
                                    }
                                }) { Icon(Icons.Filled.Delete, "Delete bookmark") }
                            },
                            onClick = { b.url?.let(onOpen) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(activity: BrowserActivity, components: Components, onBack: () -> Unit) {
    // Drops entries whose file was deleted outside the app.
    LaunchedEffect(Unit) { components.store.dispatch(DownloadAction.RemoveDeletedDownloads) }
    val downloads by components.store.observeAsComposableState { it.downloads }
    val sorted = downloads.values.filter { !it.private }.sortedByDescending { it.createdTime }
    ScreenScaffold("Downloads", onBack, actions = {
        if (sorted.isNotEmpty()) {
            IconButton(onClick = { components.downloadsUseCases.removeAllDownloads() }) {
                Icon(Icons.Filled.Delete, "Clear list")
            }
        }
    }) {
        if (sorted.isEmpty()) {
            EmptyText("Files you download appear here.")
        } else {
            LazyColumn {
                items(sorted, key = { it.id }) { d -> DownloadRow(activity, components, d) }
            }
        }
    }
}

@Composable
private fun DownloadRow(activity: BrowserActivity, components: Components, d: DownloadState) {
    val total = d.contentLength
    val status = when (d.status) {
        DownloadState.Status.COMPLETED -> total?.let { components.fileSizeFormatter.formatSizeInBytes(it) } ?: "Done"
        DownloadState.Status.DOWNLOADING, DownloadState.Status.INITIATED ->
            components.fileSizeFormatter.formatSizeInBytes(d.currentBytesCopied) +
                (total?.let { " of " + components.fileSizeFormatter.formatSizeInBytes(it) } ?: "")
        DownloadState.Status.PAUSED -> "Paused"
        DownloadState.Status.CANCELLED -> "Cancelled"
        DownloadState.Status.FAILED -> "Failed"
    }
    ListRow(
        title = d.fileName ?: d.url,
        subtitle = status,
        icon = Icons.Outlined.FileDownload,
        trailing = {
            IconButton(onClick = { components.downloadsUseCases.removeDownload(d.id, removeFromDisk = false) }) {
                Icon(Icons.Filled.Close, "Remove from list")
            }
        },
        onClick = {
            if (d.status == DownloadState.Status.COMPLETED) {
                val opened = components.downloadFileUtils.openFile(d.fileName, d.directoryPath, d.contentType)
                if (!opened) activity.ui.message = "No app can open this file"
            }
        },
    )
    if (d.status == DownloadState.Status.DOWNLOADING && total != null && total > 0) {
        LinearProgressIndicator(
            progress = { d.currentBytesCopied.toFloat() / total },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
fun EmptyText(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text(text) }
}

private fun visitedAgo(time: Long): String =
    if (System.currentTimeMillis() - time < DateUtils.MINUTE_IN_MILLIS) {
        "Just now"
    } else {
        DateUtils.getRelativeTimeSpanString(time).toString()
    }
