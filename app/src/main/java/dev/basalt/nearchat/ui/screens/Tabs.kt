package dev.basalt.nearchat.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.basalt.nearchat.MainActivity
import dev.basalt.nearchat.core.Mesh
import dev.basalt.ui.components.BHeader
import dev.basalt.ui.components.BNavBar
import dev.basalt.ui.components.BNavItem
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap

@Composable
fun TabsScreen(nav: NavHostController, tab: Int, onTab: (Int) -> Unit, activity: MainActivity) {
    val unread by Mesh.db.chats().totalUnread().collectAsState(initial = 0)
    val requests by Mesh.db.contacts().requests().collectAsState(initial = emptyList())
    BackHandler(enabled = tab != 0) { onTab(0) }
    Scaffold(
        containerColor = Basalt.colors.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            BNavBar(
                items = listOf(
                    BNavItem("Chats", Icons.Outlined.ChatBubbleOutline, Icons.AutoMirrored.Rounded.Chat, badge = unread),
                    BNavItem("Nearby", Icons.Outlined.Radar, Icons.Rounded.Radar, badge = requests.count { it.incoming }),
                    BNavItem("Contacts", Icons.Outlined.Contacts, Icons.Rounded.Contacts),
                    BNavItem("Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
                ),
                index = tab,
                onSelect = onTab,
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                FloatingActionButton(
                    onClick = { nav.navigate("newchat") },
                    containerColor = Basalt.colors.accent,
                    contentColor = Basalt.colors.onAccent,
                    modifier = Modifier.semantics { contentDescription = "New chat" },
                ) { Icon(Icons.Rounded.Edit, null) }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (tab) {
                0 -> ChatsTab(nav)
                1 -> NearbyTab(nav)
                2 -> ContactsTab(nav)
                else -> SettingsTab(nav, activity)
            }
        }
    }
}

/** Scrollable tab page with the large Basalt header. */
@Composable
fun TabPage(title: String, subtitle: String? = null, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}, content: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = Gap.lg, end = Gap.lg, bottom = 96.dp),
    ) {
        item { BHeader(title, subtitle, actions) }
        content()
    }
}

@Composable
fun MetaLine(text: String, modifier: Modifier = Modifier) {
    Text(text, style = BasaltType.caption, color = Basalt.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

