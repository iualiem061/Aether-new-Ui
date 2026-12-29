package com.aethergui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aethergui.app.core.AetherProcess
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.Method
import com.aethergui.app.core.NavStyle
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.SpeedTestCard
import com.aethergui.app.ui.screens.ConnectionDetailsSheet
import com.aethergui.app.ui.screens.QrDialog
import com.aethergui.app.ui.screens.QrScanScreen
import com.aethergui.app.ui.Tab
import com.aethergui.app.ui.components.AetherNavBar
import com.aethergui.app.ui.screens.AdvisorScreen
import com.aethergui.app.ui.screens.LogsScreen
import com.aethergui.app.ui.screens.ProfileEditorSheet
import com.aethergui.app.ui.screens.ProfilesScreen
import com.aethergui.app.ui.screens.SettingsScreen
import com.aethergui.app.ui.screens.SplitTunnelScreen
import com.aethergui.app.ui.screens.HotspotScreen
import com.aethergui.app.ui.screens.ArgsEditorScreen
import com.aethergui.app.ui.theme.AetherTheme
import com.aethergui.app.ui.theme.LocalNeoUi
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real-screen screenshots for the creative-shape redesign: the actual
 * Configs / Logs / Settings / Editor / Diagnosis composables over seeded
 * stores (generic method-named profiles, raw core-style log lines), light
 * and dark, plus 320dp small-width guards against compressed Persian text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h1280dp-xxhdpi")
class ScreensScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun freezeClock() {
        // Active avatars/badges breathe forever; never wait for idle.
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun seed() {
            val context = RuntimeEnvironment.getApplication()
            ConnectionManager.init(
                context,
                CoroutineScope(SupervisorJob() + Dispatchers.Main),
            )
            val shotSub = ConnectionManager.subscriptions.subscriptions.value
                .firstOrNull { it.name == "kobabi" }
                ?: ConnectionManager.subscriptions.add(
                    "kobabi",
                    "https://raw.githubusercontent.com/liketolivefree/kobabi/main/sub.txt",
                )
            if (ConnectionManager.profiles.profiles.value.isEmpty()) {
                listOf(
                    Profile(id = "shot-masque", name = "MASQUE", method = Method.MASQUE, exitLoc = "NL"),
                    Profile(id = "shot-wg", name = "WireGuard", method = Method.WG, peer = "162.159.192.1:2408"),
                    Profile(id = "shot-gool", name = "gool", method = Method.GOOL),
                    Profile(id = "shot-vless", name = "VLESS · example.com:443", method = Method.VLESS, peer = "example.com:443", subscriptionId = shotSub.id),
                    Profile(id = "shot-ss1", name = "Shadowsocks · 203.0.113.7:8388", method = Method.SS, peer = "203.0.113.7:8388", subscriptionId = shotSub.id),
                    Profile(id = "shot-vless2", name = "VLESS · cdn.example.net:443", method = Method.VLESS, peer = "cdn.example.net:443", subscriptionId = shotSub.id),
                    Profile(id = "shot-trojan", name = "Trojan · relay.example.org:443", method = Method.TROJAN, peer = "relay.example.org:443", subscriptionId = shotSub.id),
                    Profile(id = "shot-ss2", name = "Shadowsocks · 198.51.100.9:1080", method = Method.SS, peer = "198.51.100.9:1080", subscriptionId = shotSub.id),
                    Profile(id = "shot-hy2", name = "Hysteria2 · hy.example.com:443", method = Method.HYSTERIA2, peer = "hy.example.com:443", subscriptionId = shotSub.id),
                    Profile(id = "shot-vless3", name = "VLESS · edge.example.io:8443", method = Method.VLESS, peer = "edge.example.io:8443", subscriptionId = shotSub.id),
                ).forEach { ConnectionManager.profiles.add(it) }
            }
            ConnectionManager.setActiveProfile("shot-masque")
            if (AetherProcess.logSnapshot().isEmpty()) {
                listOf(
                    "[+] aether core starting",
                    "[+] scanning for a usable endpoint",
                    "[+] gateway selected, handshake in progress",
                    "[+] tunnel up, exposing socks5 on 127.0.0.1:1819",
                    "warn: one endpoint timed out, retrying",
                    "[-] error: a probe failed, keeping the live tunnel",
                ).forEach { AetherProcess.append(it) }
            }
        }
    }

    @Composable
    private fun Screen(dark: Boolean, tab: Int, english: Boolean = false, noir: Boolean = false, content: @Composable () -> Unit) {
        AetherTheme(
            themeMode = if (noir) ThemeMode.NOIR else if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
            dynamicColor = false,
        ) {
            CompositionLocalProvider(
                LocalLayoutDirection provides if (english) LayoutDirection.Ltr else LayoutDirection.Rtl,
                LocalNeoUi provides true,
                // Real geometry: island bar (~86dp) + 8dp margin + 2dp
                // breathing, no system inset under Robolectric. The page
                // runs full-height behind the floating pill exactly like
                // the app, so the FAB's distance above the nav in these
                // captures is the distance on the phone.
                com.aethergui.app.ui.LocalNavClearance provides 96.dp,
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    Box(Modifier.fillMaxSize()) { content() }
                    Box(
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp),
                    ) {
                        AetherNavBar(
                            style = NavStyle.ISLAND,
                            tabs = Tab.entries.map { it.icon to it.labelRes },
                            current = tab,
                            connected = false,
                            onSelect = {},
                        )
                    }
                }
            }
        }
    }

    private fun capture(name: String) {
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onRoot().captureRoboImage("src/test/snapshots/$name.png")
    }

    @Test
    fun configsLight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 1) { ProfilesScreen(snackbar) }
        }
        capture("configs-light")
    }

    @Test
    fun configsDark() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = true, tab = 1) { ProfilesScreen(snackbar) }
        }
        capture("configs-dark")
    }

    @Test
    fun configsNoir() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = true, tab = 1, noir = true) { ProfilesScreen(snackbar) }
        }
        capture("configs-noir")
    }

    @Test
    fun logsNoir() {
        composeRule.setContent { Screen(dark = true, tab = 2, noir = true) { LogsScreen() } }
        capture("logs-noir")
    }

    @Test
    fun settingsNoir() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = true, tab = 3, noir = true) { SettingsScreen(snackbar) }
        }
        capture("settings-noir")
    }

    @Test
    fun diagnosisNoir() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = true, tab = 0, noir = true) { AdvisorScreen(snackbar, onBack = {}) }
        }
        capture("diagnosis-noir")
    }

    /** FAB geometry: the pill hugs the nav island - its bottom edge sits
     *  within a few dp of the island's top (never buried behind it,
     *  never floating high), and it stays inside the screen width. */
    @Test
    fun fabHugsNavGeometry() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = true, tab = 1) { ProfilesScreen(snackbar) }
        }
        composeRule.mainClock.advanceTimeBy(600)
        val fab = composeRule.onNodeWithTag("profiles-fab")
            .fetchSemanticsNode().boundsInRoot
        val nav = composeRule.onNodeWithTag("aether-nav")
            .fetchSemanticsNode().boundsInRoot
        val gapDp = with(composeRule.density) { (nav.top - fab.bottom).toDp().value }
        check(gapDp in -8f..20f) { "FAB-to-nav gap ${gapDp}dp outside -8..20" }
        check(fab.right <= nav.right + 1f) { "FAB escapes nav right edge" }
        check(fab.width > 0f && fab.height > 0f) { "FAB has no size" }
    }

    @Test
    fun addRepositoryDark() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AetherTheme(themeMode = if (true) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColor = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { com.aethergui.app.ui.screens.AddRepositoryDialogContent(busy = false, onDismiss = {}, onAdd = { _, _ -> }, readOnlyFields = true) }
                }
            }
        }
        capture("add-repository-dark")
    }

    @Test
    fun addRepositoryLight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AetherTheme(themeMode = if (false) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColor = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { com.aethergui.app.ui.screens.AddRepositoryDialogContent(busy = false, onDismiss = {}, onAdd = { _, _ -> }, readOnlyFields = true) }
                }
            }
        }
        capture("add-repository-light")
    }

    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w320dp-h1024dp-xxhdpi")
    fun configsSmallWidth() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 1) { ProfilesScreen(snackbar) }
        }
        capture("configs-small")
    }

    @Test
    fun logsLight() {
        composeRule.setContent { Screen(dark = false, tab = 2) { LogsScreen() } }
        capture("logs-light")
    }

    @Test
    fun logsDark() {
        composeRule.setContent { Screen(dark = true, tab = 2) { LogsScreen() } }
        capture("logs-dark")
    }

    @Test
    fun settingsLight() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 3) { SettingsScreen(snackbar) }
        }
        capture("settings-light")
    }

    @Test
    fun settingsDark() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = true, tab = 3) { SettingsScreen(snackbar) }
        }
        capture("settings-dark")
    }

    /** Tall viewport so the expanded Appearance group is fully in frame. */
    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h3000dp-xxhdpi")
    fun appearanceDarkTall() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = true, tab = 3) { SettingsScreen(snackbar) }
        }
        capture("appearance-dark")
    }

    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w320dp-h1024dp-xxhdpi")
    fun settingsSmallWidth() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 3) { SettingsScreen(snackbar) }
        }
        capture("settings-small")
    }

    @Test
    fun diagnosisLight() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 0) { AdvisorScreen(snackbar, onBack = {}) }
        }
        capture("diagnosis-light")
    }

    @Test
    fun diagnosisDark() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = true, tab = 0) { AdvisorScreen(snackbar, onBack = {}) }
        }
        capture("diagnosis-dark")
    }

    @Test
    fun editorLight() {
        composeRule.setContent {
            Screen(dark = false, tab = 1) {
                ProfileEditorSheet(
                    initial = Profile(id = "shot-masque", name = "MASQUE", method = Method.MASQUE, exitLoc = "NL"),
                    onDismiss = {},
                    onSave = {},
                )
            }
        }
        // The sheet lives in its own window root; capture the last root.
        composeRule.mainClock.advanceTimeBy(600)
        val roots = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val sheetRoot: SemanticsNode = roots.last()
        composeRule.onAllNodes(isRoot())[roots.lastIndex]
            .captureRoboImage("src/test/snapshots/editor-light.png")
        check(sheetRoot.children.isNotEmpty() || roots.isNotEmpty())
    }

    @Test
    fun editorDark() {
        composeRule.setContent {
            Screen(dark = true, tab = 1) {
                ProfileEditorSheet(
                    initial = Profile(id = "shot-masque", name = "MASQUE", method = Method.MASQUE, exitLoc = "NL"),
                    onDismiss = {},
                    onSave = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(600)
        val roots = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        composeRule.onAllNodes(isRoot())[roots.lastIndex]
            .captureRoboImage("src/test/snapshots/editor-dark.png")
    }

    @Test
    fun editorNoir() {
        composeRule.setContent {
            Screen(dark = true, tab = 1, noir = true) {
                ProfileEditorSheet(
                    initial = Profile(id = "shot-masque", name = "MASQUE", method = Method.MASQUE, exitLoc = "NL"),
                    onDismiss = {},
                    onSave = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(600)
        val roots = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        composeRule.onAllNodes(isRoot())[roots.lastIndex]
            .captureRoboImage("src/test/snapshots/editor-noir.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w412dp-h3000dp-xxhdpi")
    fun appearanceLightTall() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 3) { SettingsScreen(snackbar) }
        }
        capture("appearance-light")
    }

    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w320dp-h1024dp-xxhdpi")
    fun logsSmallWidth() {
        composeRule.setContent { Screen(dark = true, tab = 2) { LogsScreen() } }
        capture("logs-small")
    }

    @Test
    @Config(sdk = [35], qualifiers = "fa-rIR-w320dp-h1024dp-xxhdpi")
    fun diagnosisSmallWidth() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 0) { AdvisorScreen(snackbar, onBack = {}) }
        }
        capture("diagnosis-small")
    }

    private fun captureLastRoot(name: String) {
        composeRule.mainClock.advanceTimeBy(600)
        val roots = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        composeRule.onAllNodes(isRoot())[roots.lastIndex]
            .captureRoboImage("src/test/snapshots/$name.png")
    }

    @Test
    fun detailsSheetDark() {
        composeRule.setContent {
            Screen(dark = true, tab = 0) {
                ConnectionDetailsSheet(onDismiss = {}, onCopied = {})
            }
        }
        captureLastRoot("details-dark")
    }

    @Test
    fun qrDialogLight() {
        composeRule.setContent {
            Screen(dark = false, tab = 1) {
                QrDialog(text = "aether://profile/masque", title = "MASQUE", onDismiss = {})
            }
        }
        captureLastRoot("qr-dialog-light")
    }

    @Test
    fun qrScanLight() {
        composeRule.setContent {
            Screen(dark = false, tab = 1) { QrScanScreen(onResult = {}, onDismiss = {}) }
        }
        capture("qr-scan-light")
    }

    @Test
    fun instagramDialogLight() {
        composeRule.setContent {
            Screen(dark = false, tab = 0) {
                InstagramFollowPage(onFollow = {}, onDismiss = {})
            }
        }
        captureLastRoot("instagram-light")
    }

    @Test
    fun speedTestExpandedDark() {
        composeRule.setContent {
            Screen(dark = true, tab = 0) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    SpeedTestCard(mode = TrafficMode.VPN, socksPort = 1819, expandedOverride = true)
                }
            }
        }
        capture("speed-expanded-dark")
    }

    // Language purity: Configs/Settings in English must carry no Persian.
    @Test
    @Config(sdk = [35], qualifiers = "en-rUS-w412dp-h1280dp-xxhdpi")
    fun configsEnglishLight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 1, english = true) { ProfilesScreen(snackbar) }
        }
        capture("configs-en-light")
    }

    @Test
    @Config(sdk = [35], qualifiers = "en-rUS-w412dp-h1280dp-xxhdpi")
    fun settingsEnglishLight() {
        composeRule.setContent {
            val snackbar = remember { SnackbarHostState() }
            Screen(dark = false, tab = 3, english = true) { SettingsScreen(snackbar) }
        }
        capture("settings-en-light")
    }

    @Test
    fun hotspotLight() {
        composeRule.setContent { Screen(dark = false, tab = 3) { HotspotScreen(onBack = {}) } }
        capture("hotspot-light")
    }

    @Test
    fun argsEditorDark() {
        composeRule.setContent { Screen(dark = true, tab = 3) { ArgsEditorScreen(onBack = {}) } }
        capture("args-dark")
    }

    @Test
    fun splitTunnelLight() {
        composeRule.setContent { Screen(dark = false, tab = 3) { SplitTunnelScreen(onBack = {}) } }
        capture("split-light")
    }

    @Test
    fun editorVlessLight() {
        composeRule.setContent {
            Screen(dark = false, tab = 1) {
                ProfileEditorSheet(
                    initial = Profile(
                        id = "shot-vless-editor",
                        name = "VLESS",
                        method = Method.VLESS,
                        peer = "example.com:443",
                        xrayAddress = "example.com",
                        xrayPort = 443,
                    ),
                    onDismiss = {},
                    onSave = {},
                )
            }
        }
        captureLastRoot("editor-vless-light")
    }

    @Test
    fun speedTestExpandedLight() {
        composeRule.setContent {
            Screen(dark = false, tab = 0) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    SpeedTestCard(mode = TrafficMode.VPN, socksPort = 1819, expandedOverride = true)
                }
            }
        }
        capture("speed-expanded-light")
    }
}
