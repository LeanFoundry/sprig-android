package app.sprig.browser.ui

import app.sprig.browser.AddressInput
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.browser.thumbnails.storage.ThumbnailStorage
import mozilla.components.concept.base.images.ImageLoadRequest

@Composable
fun TabSwitcher(
    tabs: List<TabSessionState>,
    selectedId: String?,
    startPrivate: Boolean,
    thumbnails: ThumbnailStorage,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onCloseAll: (private: Boolean) -> Unit,
    onNewTab: (private: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var private by remember { mutableStateOf(startPrivate) }
    val shown = tabs.filter { it.content.private == private }
    val grid = rememberLazyGridState()
    LaunchedEffect(private) {
        val i = shown.indexOfFirst { it.id == selectedId }
        if (i >= 0) grid.scrollToItem(i)
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to page") }
                    SingleChoiceSegmentedButtonRow(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        SegmentedButton(
                            selected = !private,
                            onClick = { private = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("Tabs (${tabs.count { !it.content.private }})") }
                        SegmentedButton(
                            selected = private,
                            onClick = { private = true },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text("Private (${tabs.count { it.content.private }})") }
                    }
                    IconButton(onClick = { onCloseAll(private) }, enabled = shown.isNotEmpty()) {
                        Icon(Icons.Filled.DeleteSweep, "Close all")
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    state = grid,
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 88.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(shown, key = { it.id }) { tab ->
                        TabCard(tab, tab.id == selectedId, thumbnails, { onSelect(tab.id) }, { onClose(tab.id) })
                    }
                }
            }
            ExtendedFloatingActionButton(
                onClick = { onNewTab(private) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(if (private) "Private tab" else "New tab") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}

@Composable
private fun TabCard(
    tab: TabSessionState,
    selected: Boolean,
    thumbnails: ThumbnailStorage,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val px = with(LocalDensity.current) { 240.dp.roundToPx() }
    var thumb by remember(tab.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(tab.id, tab.content.loading) {
        thumb = runCatching { thumbnails.loadThumbnail(ImageLoadRequest(tab.id, px, tab.content.private)).await() }
                .getOrNull()
    }
    val border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Column(
        Modifier
            .padding(6.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(border, RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onSelect),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                tab.content.title.ifBlank { AddressInput.display(tab.content.url) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f).padding(start = 10.dp),
            )
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Close, "Close tab", Modifier.size(18.dp))
            }
        }
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).background(MaterialTheme.colorScheme.surfaceVariant)) {
            thumb?.let {
                Image(
                    it.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
