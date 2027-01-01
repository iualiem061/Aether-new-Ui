package com.aethergui.app

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.ui.LocalVpnGate
import com.aethergui.app.ui.VpnGate
import com.aethergui.app.ui.components.InstagramIcon
import com.aethergui.app.ui.components.TelegramIcon
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPressed
import com.aethergui.app.ui.theme.AetherThemeHost

/**
 * Single activity. Owns the one-time VpnService consent flow and the theme
 * host; everything else lives in Compose. The biometric app lock was removed
 * in v1.0.13 on request - the app opens straight into the UI.
 */
class MainActivity : AppCompatActivity() {

    private var pendingConnect: (() -> Unit)? = null

    // External requests waiting for the user's explicit confirmation:
    // aether://import configs and automation/connect requests from
    // other apps NEVER apply silently.
    private val pendingImport = mutableStateOf<com.aethergui.app.core.Profile?>(null)
    private val pendingAutomation = mutableStateOf<Pair<String, String?>?>(null)

    private val vpnConsentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val onReady = pendingConnect
            pendingConnect = null
            if (result.resultCode == RESULT_OK) {
                onReady?.invoke()
            } else if (onReady != null) {
                // Consent refused: say so in the error banner instead of
                // silently doing nothing ("I tap connect, nothing happens").
                runCatching {
                    ConnectionManager.markError(
                        getString(com.aethergui.app.R.string.error_vpn_permission),
                    )
                }
            }
        }

    /**
     * v1.0.20 fix: the speed line in the shade never showed for anyone on
     * Android 13+ who (or whose ROM) had quietly refused POST_NOTIFICATIONS -
     * the system hides the whole app's notifications, service one included,
     * while the tunnel itself keeps working. Ask ONCE per install, politely,
     * at startup; the settings screen keeps a permanent deep-link row after
     * that (channels cannot be re-promoted programmatically).
     */
    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun maybeAskForNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        if (prefs.getBoolean("notif_prompted", false)) return
        if (com.aethergui.app.service.NotificationHelper.areEnabled(this)) {
            // Granted (or a pre-13 ROM): never ask, but remember it so an
            // OEM revocation later still gets the settings row, not a popup.
            prefs.edit().putBoolean("notif_prompted", true).apply()
            return
        }
        prefs.edit().putBoolean("notif_prompted", true).apply()
        runCatching {
            notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /**
     * Runs [onReady] once VPN consent is in place - VPN mode only.
     * SOCKS (proxy) mode opens no TUN interface and needs no consent;
     * gating it behind VpnService.prepare() meant a fresh install that
     * picked proxy mode got a VPN dialog, and refusing it (reasonably -
     * they asked for a proxy, not a VPN) silently never connected.
     * Every caller of this gate connects with the stored default mode,
     * so the stored mode is the honest thing to check here.
     */
    private val vpnGate: VpnGate = { onReady ->
        val mode = runCatching {
            ConnectionManager.settings.settings.value.defaultMode
        }.getOrNull()
        if (mode == com.aethergui.app.core.TrafficMode.SOCKS) {
            onReady()
        } else {
            val prepare = runCatching { VpnService.prepare(this) }.getOrNull()
            if (prepare == null) {
                onReady()
            } else {
                pendingConnect = onReady
                runCatching { vpnConsentLauncher.launch(prepare) }
                    .onFailure {
                        pendingConnect = null
                        runCatching {
                            ConnectionManager.markError(
                                getString(com.aethergui.app.R.string.error_vpn_permission),
                            )
                        }
                    }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent scrims on BOTH bars: the default enableEdgeToEdge()
        // paints a semi-transparent black/white rectangle behind the
        // navigation bar - the heavy dark slab seen under the floating
        // pill nav on device. The page wallpaper must run clean to the
        // screen edge; AetherThemeHost already syncs the bar icon
        // appearance with the in-app light/dark choice.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val settings by ConnectionManager.settings.settings.collectAsStateWithLifecycle()
            val state by ConnectionManager.state.collectAsStateWithLifecycle()

            // v1.0.16: the whole type scale rides the manual font-size slider,
            // on top of the system font scale (85%..130% in 5% steps).
            val base = LocalDensity.current
            val scaledDensity = remember(settings.fontScalePct, base) {
                Density(base.density, base.fontScale * (settings.fontScalePct / 100f))
            }

            // v1.0.15: keep the display awake while the tunnel is up when the
            // person asked for it; released the moment it drops.
            DisposableEffect(state, settings.keepScreenOn) {
                val window = this@MainActivity.window
                if (state == ConnectionState.CONNECTED && settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose { }
            }

            // v1.1.4: the screenshot-block privacy switch - FLAG_SECURE makes
            // the screen capture black and hides the app from the recents
            // preview. Applied live: flipping the switch moves the flag.
            DisposableEffect(settings.privacyScreen) {
                val window = this@MainActivity.window
                if (settings.privacyScreen) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                onDispose { }
            }

            // v1.1.5: the Instagram page is a rhythm, not a one-time gate -
            // it opens on every app entry while today's count is under the
            // daily cap (three shows a day, counted per calendar day so the
            // schedule survives restarts). Either button just closes it; the
            // rhythm, not the user, decides when it returns.
            var showInstaPage by remember { mutableStateOf(false) }
            var showTelegramPage by remember { mutableStateOf(false) }
            var telegramQueued by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                val prefs = getSharedPreferences("settings", MODE_PRIVATE)
                telegramQueued = TelegramPageRhythm.mayShowToday(prefs)
                if (InstaPageRhythm.mayShowToday(prefs)) {
                    InstaPageRhythm.countShow(prefs)
                    showInstaPage = true
                } else if (telegramQueued) {
                    TelegramPageRhythm.countShow(prefs)
                    telegramQueued = false
                    showTelegramPage = true
                }
            }
            fun closeInstaPage() {
                showInstaPage = false
                if (telegramQueued) {
                    val prefs = getSharedPreferences("settings", MODE_PRIVATE)
                    TelegramPageRhythm.countShow(prefs)
                    telegramQueued = false
                    showTelegramPage = true
                }
            }

            CompositionLocalProvider(
                LocalVpnGate provides vpnGate,
                LocalDensity provides scaledDensity,
            ) {
                AetherThemeHost(
                    themeMode = settings.themeMode,
                    accent = settings.accent,
                    dynamicColor = false, // fixed palette; option removed
                    amoled = settings.amoled,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        com.aethergui.app.ui.AppRoot()
                    }
                    // External-request confirmations (import/automation).
                    pendingImport.value?.let { profile ->
                        com.aethergui.app.ui.components.AetherAlertDialog(
                            onDismissRequest = { pendingImport.value = null },
                            title = { Text(stringResource(R.string.import_confirm_title)) },
                            text = {
                                Text(
                                    stringResource(
                                        R.string.import_confirm_body,
                                        profile.name,
                                        profile.methodLabel,
                                        listOf(profile.xrayAddress, profile.peer)
                                            .firstOrNull { it.isNotBlank() }.orEmpty() +
                                            if (profile.xrayPort > 0) ":${profile.xrayPort}" else "",
                                    ),
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    pendingImport.value = null
                                    confirmImport(profile)
                                }) { Text(stringResource(R.string.import_confirm_add)) }
                            },
                            dismissButton = {
                                TextButton(onClick = { pendingImport.value = null }) {
                                    Text(stringResource(R.string.cancel))
                                }
                            },
                        )
                    }
                    pendingAutomation.value?.let { (action, mode) ->
                        val actionLabel = stringResource(
                            when (action) {
                                "CONNECT" -> R.string.automation_action_connect
                                "DISCONNECT" -> R.string.automation_action_disconnect
                                else -> R.string.automation_action_toggle
                            },
                        )
                        com.aethergui.app.ui.components.AetherAlertDialog(
                            onDismissRequest = { pendingAutomation.value = null },
                            title = { Text(stringResource(R.string.automation_confirm_title)) },
                            text = {
                                Text(
                                    stringResource(
                                        R.string.automation_confirm_body, actionLabel,
                                    ),
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    pendingAutomation.value = null
                                    confirmAutomation(action, mode)
                                }) { Text(actionLabel) }
                            },
                            dismissButton = {
                                TextButton(onClick = { pendingAutomation.value = null }) {
                                    Text(stringResource(R.string.cancel))
                                }
                            },
                        )
                    }
                    // Inside the theme host so the page inherits the palette.
                    if (showInstaPage) {
                        InstagramFollowPage(
                            onFollow = {
                                closeInstaPage()
                                runCatching {
                                    startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://instagram.com/aliem061"),
                                        ),
                                    )
                                }
                            },
                            onDismiss = { closeInstaPage() },
                        )
                    }
                    if (showTelegramPage) {
                        TelegramFollowPage(
                            onJoin = {
                                showTelegramPage = false
                                runCatching {
                                    startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://t.me/batenian_iran"),
                                        ),
                                    )
                                }
                            },
                            onDismiss = { showTelegramPage = false },
                        )
                    }
                }
            }
        }
        maybeImportConfig(intent)
        maybeAutoConnect(intent)
        maybeAskForNotifications()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Do not setIntent: a consumed import link must not re-run
        // when the activity is recreated.
        maybeImportConfig(intent)
        maybeAutoConnect(intent)
    }

    /** Dashboard handoff: aether://import?config=<vless://...|vmess://...>
     *  The link is browsable, so ANY web page/app can fire it: parse,
     *  then ask. Only the user's confirm adds+selects the config
     *  (ready to connect, never auto-connected). A config already
     *  saved (same method+endpoint+identity) is selected, not
     *  duplicated. Invalid payloads say so honestly. */
    private fun maybeImportConfig(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "aether" || data.host != "import") return
        val link = data.getQueryParameter("config")?.trim().orEmpty()
        val parsed = com.aethergui.app.core.XrayConfig.parseLink(link)
        if (parsed == null) {
            android.widget.Toast.makeText(
                this, getString(R.string.dashboard_import_invalid),
                android.widget.Toast.LENGTH_LONG,
            ).show()
            return
        }
        pendingImport.value = parsed
    }

    private fun confirmImport(parsed: com.aethergui.app.core.Profile) {
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val existing = ConnectionManager.profiles.profiles.value.firstOrNull {
                it.method == parsed.method && it.peer == parsed.peer &&
                    it.xrayId == parsed.xrayId && it.sni == parsed.sni
            }
            val saved = existing ?: ConnectionManager.profiles.add(parsed)
            ConnectionManager.selectProfile(this@MainActivity, saved.id)
            launch(kotlinx.coroutines.Dispatchers.Main) {
                android.widget.Toast.makeText(
                    this@MainActivity,
                    getString(R.string.dashboard_import_done, saved.name),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun confirmAutomation(action: String, mode: String?) {
        when (action) {
            "CONNECT" -> {
                val trafficMode = mode?.let {
                    runCatching {
                        com.aethergui.app.core.TrafficMode.valueOf(it.uppercase())
                    }.getOrNull()
                }
                vpnGate { ConnectionManager.connect(this, trafficMode) }
            }
            "DISCONNECT" -> ConnectionManager.disconnect(this)
            "TOGGLE" -> vpnGate { ConnectionManager.toggle(this) }
        }
    }

    /** Tile/widget consent hand-off (internal token), automation
     *  confirmation taps, and aethergui://connect deep links. Only
     *  the internal hand-off connects directly - it is the user's
     *  own tile tap. Everything external asks first. */
    private fun maybeAutoConnect(intent: Intent?) {
        val automationAction = intent?.getStringExtra(
            com.aethergui.app.service.AutomationReceiver.EXTRA_ACTION,
        )
        if (automationAction != null) {
            pendingAutomation.value = automationAction to intent.getStringExtra(
                com.aethergui.app.service.AutomationReceiver.EXTRA_MODE,
            )
            return
        }
        val internal = intent?.getBooleanExtra("connect", false) == true &&
            intent.getStringExtra("internal_token") ==
            com.aethergui.app.service.InternalConnectToken.value
        val external = intent?.data?.host == "connect" ||
            (intent?.getBooleanExtra("connect", false) == true && !internal)
        if (external) {
            pendingAutomation.value = "CONNECT" to null
            return
        }
        if (!internal) return
        if (ConnectionManager.state.value != com.aethergui.app.core.ConnectionState.DISCONNECTED &&
            ConnectionManager.state.value != com.aethergui.app.core.ConnectionState.ERROR
        ) {
            return
        }
        // Give the compose tree a beat, then run through the consent gate.
        lifecycleScope.launchWhenResumed {
            vpnGate { ConnectionManager.connect(this@MainActivity) }
        }
    }
}

/**
 * Instagram invite, new-UI edition: same blob/pill language as the Home
 * hero - a small blue blob header (not a huge gradient block), the white
 * coin on it, the @aliem061 handle as a white pill overlapping the blob's
 * bottom edge like the diagnosis pill, pill chips, a gradient follow pill
 * and the quiet "later" button. Entrance beats keep riding softAppear;
 * no ambient clock loops anymore.
 */
@Composable
internal fun InstagramFollowPage(
    onFollow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val igColors = listOf(
        Color(0xFFF58529),
        Color(0xFFDD2A7B),
        Color(0xFF8134AF),
        Color(0xFF515BD4),
    )
    val igGradient = Brush.linearGradient(igColors)
    val scheme = MaterialTheme.colorScheme
    // Same asymmetric blob silhouette as the Home hero, scaled down.
    val blob = remember {
        androidx.compose.foundation.shape.GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            moveTo(w * 0.20f, 0f)
            lineTo(w * 0.86f, 0f)
            quadraticTo(w, 0f, w, h * 0.18f)
            lineTo(w, h * 0.82f)
            quadraticTo(w, h, w * 0.84f, h)
            cubicTo(w * 0.52f, h, w * 0.18f, h * 0.98f, 0f, h * 0.76f)
            lineTo(0f, h * 0.28f)
            quadraticTo(0f, 0f, w * 0.20f, 0f)
            close()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = scheme.surfaceContainerLow,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .softAppear(rise = 14.dp),
            ) {
                // Blob header: blue gradient like the hero, coin on the
                // visual left, handle pill overlapping the bottom edge.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(124.dp)
                            .clip(blob)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFFDCEEFF),
                                        Color(0xFF8FC6FF),
                                        Color(0xFF2B7FFF),
                                    ),
                                ),
                            ),
                    ) {
                        // White coin with an Instagram-gradient ring.
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 22.dp)
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(width = 3.dp, brush = igGradient, shape = CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = InstagramIcon,
                                contentDescription = null,
                                tint = Color(0xFFDD2A7B),
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                    // Handle pill overlapping the blob's bottom-left edge,
                    // like the hero's diagnosis pill.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 18.dp)
                            .offset(y = 14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White)
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AlternateEmail,
                            contentDescription = null,
                            tint = Color(0xFFDD2A7B),
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "aliem061",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF0B2A4A),
                            fontFamily = FontFamily(Font(R.font.jetbrains_mono)),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.insta_page_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 30.dp, start = 22.dp, end = 22.dp)
                        .softAppear(delayMillis = 90, rise = 8.dp),
                )
                Text(
                    text = stringResource(R.string.insta_page_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 7.dp, start = 22.dp, end = 22.dp)
                        .softAppear(delayMillis = 150, rise = 8.dp),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 16.dp)
                        .softAppear(delayMillis = 210, rise = 8.dp),
                ) {
                    InstaChip(
                        icon = Icons.Rounded.Newspaper,
                        label = stringResource(R.string.insta_chip_news),
                        modifier = Modifier.weight(1f),
                    )
                    InstaChip(
                        icon = Icons.Rounded.School,
                        label = stringResource(R.string.insta_chip_guides),
                        modifier = Modifier.weight(1f),
                    )
                    InstaChip(
                        icon = Icons.Rounded.SupportAgent,
                        label = stringResource(R.string.insta_chip_support),
                        modifier = Modifier.weight(1f),
                    )
                }
                // Follow: a gradient pill (small, like the hero accents),
                // pressed softly like everything else in the app.
                val followInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onFollow,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = Color.White,
                    ),
                    interactionSource = followInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 20.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(50))
                        .background(igGradient)
                        .softPressed(followInteraction)
                        .softAppear(delayMillis = 280, rise = 8.dp),
                ) {
                    Icon(
                        imageVector = InstagramIcon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(text = stringResource(R.string.insta_follow))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.softAppear(delayMillis = 340, rise = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.insta_later),
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/** Telegram channel invite, shown beside/after the Instagram invite. */
@Composable
internal fun TelegramFollowPage(
    onJoin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val telegramBlue = Color(0xFF229ED9)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = scheme.surfaceContainerLow,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().softAppear(rise = 14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(124.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF37AEE2), telegramBlue, Color(0xFF1E96C8)),
                                ),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 22.dp)
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = TelegramIcon,
                            contentDescription = null,
                            tint = telegramBlue,
                            modifier = Modifier.size(48.dp),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 18.dp)
                            .offset(y = 14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White)
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AlternateEmail,
                            contentDescription = null,
                            tint = telegramBlue,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "batenian_iran",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF0B2A4A),
                            fontFamily = FontFamily(Font(R.font.jetbrains_mono)),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.telegram_page_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 30.dp, start = 22.dp, end = 22.dp)
                        .softAppear(delayMillis = 90, rise = 8.dp),
                )
                Text(
                    text = stringResource(R.string.telegram_page_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 7.dp, start = 22.dp, end = 22.dp)
                        .softAppear(delayMillis = 150, rise = 8.dp),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 16.dp)
                        .softAppear(delayMillis = 210, rise = 8.dp),
                ) {
                    InstaChip(Icons.Rounded.Newspaper, stringResource(R.string.insta_chip_news), Modifier.weight(1f))
                    InstaChip(Icons.Rounded.School, stringResource(R.string.insta_chip_guides), Modifier.weight(1f))
                    InstaChip(Icons.Rounded.SupportAgent, stringResource(R.string.insta_chip_support), Modifier.weight(1f))
                }
                val joinInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onJoin,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = telegramBlue,
                        contentColor = Color.White,
                    ),
                    interactionSource = joinInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 20.dp)
                        .height(52.dp)
                        .softPressed(joinInteraction)
                        .softAppear(delayMillis = 280, rise = 8.dp),
                ) {
                    Icon(TelegramIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.telegram_join))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.softAppear(delayMillis = 340, rise = 6.dp),
                ) {
                    Text(stringResource(R.string.insta_later), color = scheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/** One honest chip in the invite row: icon + label on a quiet container. */
@Composable
private fun InstaChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 6.dp, vertical = 9.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/**
 * v1.1.5: the daily show counter for the Instagram page. One show is
 * counted per app entry, at most three per calendar day - the page comes
 * back with every fresh entry while today's count is under the cap, and a
 * new day key resets it at midnight local time. Nothing else is stored;
 * the old once-per-install seen flag is simply ignored.
 */
private object InstaPageRhythm {
    private const val DAILY_CAP = 3
    private const val KEY_DATE = "insta_shows_date"
    private const val KEY_COUNT = "insta_shows_count"

    /** True while today's counted shows are under the daily cap. */
    fun mayShowToday(prefs: SharedPreferences): Boolean = todayCount(prefs) < DAILY_CAP

    /** Counts one show for today. */
    fun countShow(prefs: SharedPreferences) {
        prefs.edit()
            .putString(KEY_DATE, todayKey())
            .putInt(KEY_COUNT, todayCount(prefs) + 1)
            .apply()
    }

    private fun todayCount(prefs: SharedPreferences): Int =
        if (prefs.getString(KEY_DATE, null) == todayKey()) prefs.getInt(KEY_COUNT, 0) else 0

    private fun todayKey(): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
}

/** Same daily rhythm as Instagram, counted separately for Telegram. */
private object TelegramPageRhythm {
    private const val DAILY_CAP = 3
    private const val KEY_DATE = "telegram_shows_date"
    private const val KEY_COUNT = "telegram_shows_count"
    fun mayShowToday(prefs: SharedPreferences): Boolean = todayCount(prefs) < DAILY_CAP
    fun countShow(prefs: SharedPreferences) {
        prefs.edit().putString(KEY_DATE, todayKey()).putInt(KEY_COUNT, todayCount(prefs) + 1).apply()
    }
    private fun todayCount(prefs: SharedPreferences): Int =
        if (prefs.getString(KEY_DATE, null) == todayKey()) prefs.getInt(KEY_COUNT, 0) else 0
    private fun todayKey(): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
}
