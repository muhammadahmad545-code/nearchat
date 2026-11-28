package dev.basalt.nearchat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.basalt.nearchat.MainActivity
import dev.basalt.nearchat.core.CallPhase
import dev.basalt.nearchat.core.Calls
import dev.basalt.nearchat.core.Mesh
import dev.basalt.nearchat.core.Prefs
import dev.basalt.nearchat.ui.screens.CallScreen
import dev.basalt.nearchat.ui.screens.ChatScreen
import dev.basalt.nearchat.ui.screens.LockScreen
import dev.basalt.nearchat.ui.screens.MyQrScreen
import dev.basalt.nearchat.ui.screens.NewChatScreen
import dev.basalt.nearchat.ui.screens.NewGroupScreen
import dev.basalt.nearchat.ui.screens.PermissionsScreen
import dev.basalt.nearchat.ui.screens.allPermissionsGranted
import dev.basalt.nearchat.ui.screens.ProfileSetupScreen
import dev.basalt.nearchat.ui.screens.ScanScreen
import dev.basalt.nearchat.ui.screens.TabsScreen
import dev.basalt.nearchat.ui.screens.IntroScreen
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltAccent
import dev.basalt.ui.theme.BasaltTheme
import dev.basalt.ui.theme.ThemeMode

@Composable
fun NearchatApp(activity: MainActivity) {
    val theme by Prefs.theme.collectAsState()
    BasaltTheme(accent = BasaltAccent.Emerald, mode = ThemeMode.entries[theme.coerceIn(0, 2)]) {
        Box(Modifier.fillMaxSize().background(Basalt.colors.bg)) {
            val intro by Prefs.introDone.collectAsState()
            val profile by Prefs.profile.collectAsState()
            val asked by Prefs.permissionsAsked.collectAsState()
            val locked by MainActivity.locked.collectAsState()
            when {
                !intro -> IntroScreen(onDone = { Prefs.setIntroDone() })
                profile == null -> ProfileSetupScreen(onDone = {})
                !asked && !allPermissionsGranted(activity) -> PermissionsScreen(activity, onDone = { Prefs.setPermissionsAsked() })
                locked -> LockScreen(activity)
                else -> MainNav(activity)
            }
        }
    }
}

object Routes {
    const val TABS = "tabs"
    const val CHAT = "chat/{id}"
    const val QR = "qr"
    const val SCAN = "scan"
    const val NEW_CHAT = "newchat"
    const val NEW_GROUP = "newgroup"
    const val CALL = "call"
    const val PERMISSIONS = "permissions"
    fun chat(id: String) = "chat/$id"
}

@Composable
private fun MainNav(activity: MainActivity) {
    val nav = rememberNavController()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val link by MainActivity.pendingLink.collectAsState()
    val call by Calls.state.collectAsState()
    val entry by nav.currentBackStackEntryAsState()

    LaunchedEffect(link) {
        val l = link ?: return@LaunchedEffect
        MainActivity.pendingLink.value = null
        when {
            l.startsWith("chat/") -> nav.navigate(l) { launchSingleTop = true }
            l == "room" -> nav.navigate(Routes.chat(Mesh.PUBLIC_CHAT)) { launchSingleTop = true }
            l == "scan" -> nav.navigate(Routes.SCAN) { launchSingleTop = true }
            l == "newchat" -> nav.navigate(Routes.NEW_CHAT) { launchSingleTop = true }
            l == "sos" -> nav.navigate("sos") { launchSingleTop = true }
            l == "nearby" -> { nav.popBackStack(Routes.TABS, false); tab = 1 }
            l == "call" -> if (Calls.state.value.phase != CallPhase.Idle) nav.navigate(Routes.CALL) { launchSingleTop = true }
        }
    }
    LaunchedEffect(call.phase) {
        if ((call.phase == CallPhase.Ringing || call.phase == CallPhase.Calling) && entry?.destination?.route != Routes.CALL) {
            nav.navigate(Routes.CALL) { launchSingleTop = true }
        }
    }

    NavHost(navController = nav, startDestination = Routes.TABS) {
        composable(Routes.TABS) {
            TabsScreen(nav, tab, onTab = { tab = it }, activity = activity)
        }
        composable(Routes.CHAT) { e ->
            ChatScreen(nav, e.arguments?.getString("id") ?: "", activity)
        }
        composable(Routes.QR) { MyQrScreen(nav) }
        composable(Routes.SCAN) { ScanScreen(nav) }
        composable(Routes.NEW_CHAT) { NewChatScreen(nav) }
        composable(Routes.NEW_GROUP) { NewGroupScreen(nav) }
        composable(Routes.CALL) { CallScreen(nav) }
        composable("sos") { dev.basalt.nearchat.ui.screens.SosScreen(nav) }
        composable("network") { dev.basalt.nearchat.ui.screens.NetworkScreen(nav) }
        composable("find/{hash}") { e -> dev.basalt.nearchat.ui.screens.FindScreen(nav, e.arguments?.getString("hash") ?: "") }
        composable("profile") {
            val current by Prefs.profile.collectAsState()
            ProfileSetupScreen(onDone = { nav.popBackStack() }, existing = current)
        }
        composable("appearance") {
            val theme by Prefs.theme.collectAsState()
            dev.basalt.ui.components.AppearanceScreen(
                appName = "Nearchat",
                themeMode = ThemeMode.entries[theme.coerceIn(0, 2)],
                onThemeMode = { Prefs.setTheme(it.ordinal) },
                onBack = { nav.popBackStack() },
                backHandler = { enabled, back -> androidx.activity.compose.BackHandler(enabled, back) },
            )
        }
        composable(Routes.PERMISSIONS) { PermissionsScreen(activity, onDone = { nav.popBackStack() }, standalone = true) }
    }
}

fun NavHostController.openChat(id: String) = navigate(Routes.chat(id)) { launchSingleTop = true }
