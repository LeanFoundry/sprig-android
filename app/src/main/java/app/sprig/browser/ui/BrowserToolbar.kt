package app.sprig.browser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sprig.browser.AddressInput
import mozilla.components.browser.state.state.WebExtensionState
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.concept.engine.webextension.Action

/** What the toolbar needs to draw; built by the activity from the browser store. */
data class ToolbarModel(
    val tab: TabSessionState?,
    val tabCount: Int,
    val pinnedActions: List<Pair<WebExtensionState, Action>> = emptyList(),
)

const val TOOLBAR_ROW_DP = 48

@Composable
fun BrowserToolbar(
    model: ToolbarModel,
    atBottom: Boolean,
    onTabs: () -> Unit,
    onAddress: () -> Unit,
    onMenu: () -> Unit,
    onAction: (WebExtensionState, Action) -> Unit,
) {
    val tab = model.tab
    val private = tab?.content?.private == true
    val barColor = if (private) PrivateBar else MaterialTheme.colorScheme.surfaceContainer
    val onBar = if (private) OnPrivateBar else MaterialTheme.colorScheme.onSurface
    val insets = if (atBottom) {
        WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    } else {
        WindowInsets(0)
    }
    Surface(color = barColor, contentColor = onBar, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.windowInsetsPadding(insets)) {
            val loading = tab?.content?.loading == true
            if (atBottom) Progress(loading, tab?.content?.progress ?: 0)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(TOOLBAR_ROW_DP.dp)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 4.dp),
            ) {
                AddressPill(tab, onBar, Modifier.weight(1f), onAddress)
                model.pinnedActions.forEach { (ext, action) ->
                    ActionButton(ext, action, onAction)
                }
                TabCount(model.tabCount, onBar, onTabs)
                IconButton(onClick = onMenu) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                }
            }
            if (!atBottom) Progress(loading, tab?.content?.progress ?: 0)
        }
    }
}

@Composable
private fun Progress(loading: Boolean, progress: Int) {
    if (loading) {
        LinearProgressIndicator(
            progress = { (progress.coerceIn(5, 100)) / 100f },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            drawStopIndicator = {},
        )
    } else {
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun TabCount(count: Int, color: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "$count tabs" },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .border(BorderStroke(2.dp, color), RoundedCornerShape(5.dp)),
        ) {
            Text(
                text = if (count > 99) ":D" else count.toString(),
                fontSize = if (count > 9) 11.sp else 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun AddressPill(tab: TabSessionState?, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val url = tab?.content?.url.orEmpty()
    val title = tab?.content?.title.orEmpty()
    val host = AddressInput.host(url)
    val loading = tab?.content?.loading == true
    // While a page loads its address matters more than the old title.
    val text = when {
        url.isEmpty() || url == "about:blank" -> "Search or enter address"
        loading || title.isBlank() -> AddressInput.localFileName(url) ?: host.ifEmpty { AddressInput.display(url) }
        else -> title
    }
    val secure = tab?.content?.securityInfo?.isSecure == true
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(horizontal = 4.dp)
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(color.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        if (url.startsWith("http")) {
            Icon(
                if (secure) Icons.Filled.Lock else Icons.Outlined.Info,
                contentDescription = if (secure) "Secure connection" else "Connection not secure",
                modifier = Modifier.size(14.dp),
                tint = color.copy(alpha = 0.7f),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
    }
}

@Composable
private fun ActionButton(ext: WebExtensionState, action: Action, onAction: (WebExtensionState, Action) -> Unit) {
    val icon = rememberActionIcon(action)
    IconButton(onClick = { onAction(ext, action) }) {
        Box {
            if (icon != null) {
                Image(icon.asImageBitmap(), contentDescription = action.title ?: ext.name, Modifier.size(22.dp))
            } else {
                Text((ext.name ?: "?").take(1), fontWeight = FontWeight.Bold)
            }
            val badge = action.badgeText
            if (!badge.isNullOrEmpty()) {
                Text(
                    badge.take(4),
                    fontSize = 8.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .clip(RoundedCornerShape(4.dp))
                        .background(action.badgeBackgroundColor?.let { Color(it) } ?: Color(0xFF555555))
                        .padding(horizontal = 2.dp),
                )
            }
        }
    }
}
