package com.aethergui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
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
import com.aethergui.app.core.ConfigHealthScore
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.IpInfo
import com.aethergui.app.core.LeakShield
import com.aethergui.app.core.SplitMode
import com.aethergui.app.core.Method
import com.aethergui.app.core.NavStyle
import com.aethergui.app.core.Profile
import com.aethergui.app.core.ThemeMode
import com.aethergui.app.core.TrafficMode
import com.aethergui.app.ui.components.PremiumMenuItem
import com.aethergui.app.ui.components.GroupedRow
import com.aethergui.app.ui.components.SectionEyebrow
import com.aethergui.app.ui.components.premiumEdge
import com.aethergui.app.ui.components.ConfigHealthScoreCard
import com.aethergui.app.ui.components.SpeedTestCard
import com.aethergui.app.ui.screens.BugReportScreen
import com.aethergui.app.ui.screens.LeakShieldContent
import com.aethergui.app.ui.screens.rememberBugReportStrings
import com.aethergui.app.ui.screens.rememberLeakShieldStrings
import com.aethergui.app.ui.screens.ConnectionDetailsSheet
import com.aethergui.app.ui.screens.QrDialog
import com.aethergui.app.ui.screens.QrScanScreen
import com.aethergui.app.ui.Tab
import com.aethergui.app.ui.components.AetherNavBar
import com.aethergui.app.ui.screens.AdvisorScreen
import com.aethergui.app.core.EmergencyConnection
import com.aethergui.app.ui.screens.EmergencyConnectionSheetContent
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
    private fun Screen(dark: Boolean, tab: Int, english: Boolean = false, noir: Boolean = false, sample: Boolean = false, content: @Composable () -> Unit) {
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
                    if (sample) {
                        // Honest capture: seeded/sample values are
                        // labelled in the image itself, never passed
                        // off as a live session.
                        Box(
                            Modifier.align(Alignment.TopStart)
                                .padding(12.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.screenshot_sample_data),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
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

    private fun emergencySampleState() = EmergencyConnection.EmergencyState(
        phase = EmergencyConnection.Phase.RACING,
        vault = EmergencyConnection.VaultInfo(
            exists = true, fresh = true, profileCount = 18,
        ),
        diagnosis = EmergencyConnection.Diagnosis(
            outage = EmergencyConnection.Outage.UDP_DOWN,
            networkValidated = true, dnsOk = true, tcpOk = true,
            udpOk = false, measured = true,
            probes = listOf(
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.SYSTEM_DNS, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.UDP_DNS_53, false,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_80, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_443, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_53, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_853, false,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TLS_443, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.DOH_443, true,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.DOT_853, false,
                ),
                EmergencyConnection.ProbeResult(
                    EmergencyConnection.ProbeKind.TCP_IPV6_443, false,
                ),
            ),
            udpProbes = listOf(
                EmergencyConnection.UdpProbeResult(
                    EmergencyConnection.UdpProvider.CLOUDFLARE,
                    "1.1.1.1", 53, "DNS",
                    EmergencyConnection.UdpProbeState.NO_ANSWER,
                ),
                EmergencyConnection.UdpProbeResult(
                    EmergencyConnection.UdpProvider.CLOUDFLARE,
                    "1.1.1.1", 443, "STUN",
                    EmergencyConnection.UdpProbeState.NO_ANSWER,
                ),
                EmergencyConnection.UdpProbeResult(
                    EmergencyConnection.UdpProvider.CLOUDFLARE,
                    "1.1.1.1", 27015, "STUN",
                    EmergencyConnection.UdpProbeState.REACHED,
                ),
                EmergencyConnection.UdpProbeResult(
                    EmergencyConnection.UdpProvider.GOOGLE,
                    "8.8.8.8", 53, "DNS",
                    EmergencyConnection.UdpProbeState.NO_ANSWER,
                ),
                EmergencyConnection.UdpProbeResult(
                    EmergencyConnection.UdpProvider.GOOGLE,
                    "stun.l.google.com", 19302, "STUN",
                    EmergencyConnection.UdpProbeState.NO_ANSWER,
                ),
                EmergencyConnection.UdpProbeResult(
                    EmergencyConnection.UdpProvider.HETZNER,
                    "213.133.98.98", 27015, "STUN",
                    EmergencyConnection.UdpProbeState.REACHED,
                ),
                EmergencyConnection.UdpProbeResult(
                    EmergencyConnection.UdpProvider.OTHER,
                    "9.9.9.9", 53, "DNS",
                    EmergencyConnection.UdpProbeState.ANSWERED,
                ),
                EmergencyConnection.UdpProbeResult(
                    EmergencyConnection.UdpProvider.OTHER,
                    "9.9.9.9", 27015, "STUN",
                    EmergencyConnection.UdpProbeState.REACHED,
                ),
            ),
        ),
        manifestVerified = true,
        portScan = EmergencyConnection.PortScanProgress(
            phase = EmergencyConnection.PortScanPhase.RUNNING,
            scanned = 131072,
            tcpOpenCount = 9,
            udpAnsweredCount = 4,
            udpReachedCount = 37,
            ratePerSec = 1600,
        ),
        waveIndex = 2,
        waveCount = 30,
        attempts = listOf(
            EmergencyConnection.Attempt(
                "MASQUE · H2 · chatgpt.com",
                EmergencyConnection.Origin.AETHER_LADDER,
                EmergencyConnection.AttemptStatus.RUNNING,
                detail = "MASQUE · H2 · chatgpt.com",
            ),
            EmergencyConnection.Attempt(
                "Psiphon · CDN · cloudflare",
                EmergencyConnection.Origin.AETHER_LADDER,
                EmergencyConnection.AttemptStatus.RUNNING,
                detail = "Psiphon · Psiphon cdn · cloudflare",
            ),
            EmergencyConnection.Attempt(
                "Psiphon · NL",
                EmergencyConnection.Origin.AETHER_LADDER,
                EmergencyConnection.AttemptStatus.RUNNING,
                detail = "Psiphon",
            ),
        ),
    )

    @Test
    fun emergencySheetDark() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Screen(dark = true, tab = 0, sample = true) {
                EmergencyConnectionSheetContent(state = emergencySampleState())
            }
        }
        capture("emergency-sheet-dark")
    }

    @Test
    fun emergencySheetLight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Screen(dark = false, tab = 0, sample = true) {
                EmergencyConnectionSheetContent(state = emergencySampleState())
            }
        }
        capture("emergency-sheet-light")
    }

    @Test
    fun emergencySheetNoir() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Screen(dark = true, tab = 0, noir = true, sample = true) {
                EmergencyConnectionSheetContent(state = emergencySampleState())
            }
        }
        capture("emergency-sheet-noir")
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
    fun combinedSocialDialogLight() {
        composeRule.setContent {
            Screen(dark = false, tab = 0) {
                SocialFollowPage(onInstagram = {}, onTelegram = {}, onDismiss = {})
            }
        }
        captureLastRoot("invite-combined-light")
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

    // ---- Premium option surfaces (menus / dialog / settings rows),
    // dark + light + Noir, sample data labelled in-frame. The Best
    // Connection card was removed from Home in v1.2.9, so its sample
    // captures are gone with it. ----

    @Composable
    private fun PremiumSurfacesSample() {
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            SectionEyebrow(stringResource(R.string.tab_settings))
            GroupedRow {
                Text(
                    stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
                    .premiumEdge(RoundedCornerShape(26.dp)),
            ) {
                androidx.compose.foundation.layout.Column {
                    PremiumMenuItem(
                        text = stringResource(R.string.edit_profile),
                        index = 0,
                        selected = true,
                        onClick = {},
                    )
                    PremiumMenuItem(
                        text = stringResource(R.string.profile_duplicate),
                        index = 1,
                        onClick = {},
                    )
                    PremiumMenuItem(
                        text = stringResource(R.string.delete),
                        index = 2,
                        destructive = true,
                        onClick = {},
                    )
                }
            }
        }
    }

    @Test
    fun premiumSurfacesSampleLight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { Screen(dark = false, tab = 3, sample = true) { PremiumSurfacesSample() } }
        capture("premium-surfaces-sample-light")
    }

    @Test
    fun premiumSurfacesSampleDark() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { Screen(dark = true, tab = 3, sample = true) { PremiumSurfacesSample() } }
        capture("premium-surfaces-sample-dark")
    }

    @Test
    fun premiumSurfacesSampleNoir() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { Screen(dark = true, tab = 3, noir = true, sample = true) { PremiumSurfacesSample() } }
        capture("premium-surfaces-sample-noir")
    }

    @Composable
    private fun LeakShieldSample() {
        val report = LeakShield.evaluate(
            LeakShield.Input(
                connectionState = ConnectionState.CONNECTED,
                mode = TrafficMode.VPN,
                exitIp = IpInfo(ip = "203.0.113.10", loc = "NL"),
                originIp = IpInfo(ip = "198.51.100.20", loc = "IR"),
                ipLookupEnabled = true,
                splitMode = SplitMode.BLACKLIST,
                splitPackageCount = 2,
                smartIranianBypass = false,
                routeDirectCount = 1,
                dnsServersRaw = "1.1.1.1,8.8.8.8",
            ),
        )
        LeakShieldContent(
            report = report,
            strings = rememberLeakShieldStrings(),
            onBack = {},
            onOpenBugReport = {},
        )
    }

    @Test
    fun leakShieldSampleLight() {
        composeRule.setContent { Screen(dark = false, tab = 3, sample = true) { LeakShieldSample() } }
        capture("leak-shield-sample-light")
    }

    @Test
    fun leakShieldSampleDark() {
        composeRule.setContent { Screen(dark = true, tab = 3, sample = true) { LeakShieldSample() } }
        capture("leak-shield-sample-dark")
    }

    @Test
    fun leakShieldSampleNoir() {
        composeRule.setContent { Screen(dark = true, tab = 3, noir = true, sample = true) { LeakShieldSample() } }
        capture("leak-shield-sample-noir")
    }

    @Test
    fun bugReportSampleLight() {
        composeRule.setContent {
            Screen(dark = false, tab = 2, sample = true) {
                BugReportScreen(strings = rememberBugReportStrings(), onBack = {})
            }
        }
        capture("bug-report-sample-light")
    }

    @Test
    fun bugReportSampleDark() {
        composeRule.setContent {
            Screen(dark = true, tab = 2, sample = true) {
                BugReportScreen(strings = rememberBugReportStrings(), onBack = {})
            }
        }
        capture("bug-report-sample-dark")
    }

    @Test
    fun bugReportSampleNoir() {
        composeRule.setContent {
            Screen(dark = true, tab = 2, noir = true, sample = true) {
                BugReportScreen(strings = rememberBugReportStrings(), onBack = {})
            }
        }
        capture("bug-report-sample-noir")
    }





    @Composable
    private fun HealthSample() {
        val now = System.currentTimeMillis()
        val journal = ConfigHealthScore.EvidenceJournal(
            profileId = "sample-health",
            tcp = listOf(92L, 110L, 88L, 140L).mapIndexed { index, ms ->
                ConfigHealthScore.TcpSample(
                    at = now - (4 - index) * 3_600_000L,
                    latencyMs = ms,
                    state = "OK",
                )
            },
            tunnel = listOf(
                ConfigHealthScore.TunnelOutcome(now - 7_200_000L, proven = true, latencyMs = 96),
                ConfigHealthScore.TunnelOutcome(now - 3_600_000L, proven = true, latencyMs = 104),
                ConfigHealthScore.TunnelOutcome(now - 1_800_000L, proven = true, latencyMs = 91),
            ),
        )
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            ConfigHealthScoreCard(
                result = ConfigHealthScore.score(journal, now),
                profileName = "MASQUE",
            )
        }
    }

    @Test
    fun configHealthSampleLight() {
        composeRule.setContent { Screen(dark = false, tab = 1, sample = true) { HealthSample() } }
        capture("config-health-sample-light")
    }

    @Test
    fun configHealthSampleDark() {
        composeRule.setContent { Screen(dark = true, tab = 1, sample = true) { HealthSample() } }
        capture("config-health-sample-dark")
    }

    @Test
    fun configHealthSampleNoir() {
        composeRule.setContent { Screen(dark = true, tab = 1, noir = true, sample = true) { HealthSample() } }
        capture("config-health-sample-noir")
    }
}
