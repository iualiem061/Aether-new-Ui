package com.aethergui.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethergui.app.R
import com.aethergui.app.core.ConnectionState
import com.aethergui.app.core.Countries
import com.aethergui.app.core.DailyDataLimitMode
import com.aethergui.app.core.DataUsageLimit
import com.aethergui.app.core.DayUsage
import com.aethergui.app.ui.components.Flag
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberAnimatedFloatState
import com.aethergui.app.ui.motion.rememberCappedPhaseState
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.util.Format

// Same palette as the approved Home cards (HomeCheckpoint), kept local so
// these two cards can live beside Home without widening its private helpers.
private fun routeInk(dark: Boolean) = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)
private fun routeMuted(dark: Boolean) = if (dark) Color(0xFF9AA3AF) else Color(0xFF5B6472)
private fun routeCardBg(dark: Boolean) = if (dark) Color(0xFF101318) else Color.White
private fun routeHairline(dark: Boolean) = if (dark) Color(0xFF262B34) else Color(0xFFE4E9F1)
private val RouteAmber = Color(0xFFF59E0B)

/** A measured two-letter country code, or "" - never a guessed one. */
private fun measuredCode(loc: String): String {
    val code = loc.trim().uppercase()
    return if (code.length == 2 && Countries.hasFlag(code)) code else ""
}

/**
 * Animated tunnel route card: origin (this device) on one end, the real
 * measured exit country on the other, dots travelling the arc while the
 * tunnel is up.
 *
 * Honesty rules, by construction:
 *  - the exit is ONLY [exitLoc] from the live IpInfo probe - a profile's
 *    requested exit is never shown as where traffic really leaves;
 *  - the origin country is ONLY [originLoc] from the direct probe; when
 *    that probe has no location (or IP lookup is off) the origin reads
 *    "This device · Location unknown" - no country is invented;
 *  - while connecting, the arc is dashed and the dots crawl; the exit
 *    reads "checking" until the probe actually answers.
 *
 * The diagram is pinned LTR (origin left, exit right on every locale, like
 * the hero gauge readout); labels stay in the app language. Dots ride the
 * frame-capped ambient clock and park still under reduced motion.
 */
@Composable
fun HomeTunnelRouteCard(
    state: ConnectionState,
    originLoc: String,
    exitLoc: String,
    ipLookup: Boolean,
    methodLabelText: String,
    latencyMs: Long?,
    dark: Boolean,
) {
    val connected = state == ConnectionState.CONNECTED
    val connecting = state == ConnectionState.CONNECTING ||
        state == ConnectionState.DISCONNECTING
    if (!connected && !connecting) return

    val originCode = measuredCode(originLoc)
    val exitCode = measuredCode(exitLoc)
    val locale = LocalConfiguration.current.locales[0]
    val reduced = rememberReducedMotion()
    // One lap of the travelling dots; slower while the tunnel negotiates.
    val phase = rememberCappedPhaseState(
        lapMillis = if (connected) 2600 else 4200,
        active = !reduced,
    )
    val arcColor by animateColorAsState(
        targetValue = if (connected) HomeTokens.Mint else HomeTokens.Accent,
        animationSpec = motionSpec(reduced, stiffness = 420f),
        label = "routeArc",
    )

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .softAppear(delayMillis = 225, rise = 10.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(routeCardBg(dark))
            .border(1.dp, routeHairline(dark), RoundedCornerShape(32.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Route, null,
                tint = HomeTokens.Accent, modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.route_title),
                color = routeInk(dark), fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
                modifier = Modifier.weight(1f),
            )
            // Live/connecting chip: method (+ real latency when measured).
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(arcColor.copy(alpha = if (dark) 0.18f else 0.12f))
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(7.dp).clip(CircleShape).background(arcColor),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (connected) R.string.route_live
                            else R.string.route_connecting,
                        ) + if (methodLabelText.isNotBlank()) " · $methodLabelText" else "",
                        color = routeInk(dark), fontSize = 11.sp, lineHeight = 15.sp,
                        fontWeight = FontWeight.Bold, softWrap = true,
                    )
                    if (connected && latencyMs != null) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides LayoutDirection.Ltr,
                        ) {
                            Text(
                                " · $latencyMs ms",
                                color = routeMuted(dark), fontSize = 11.sp,
                                lineHeight = 15.sp, fontWeight = FontWeight.Bold,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        TunnelWorldMap(
            originCode = originCode, exitCode = exitCode,
            connected = connected, dark = dark,
            phase = phase, reduced = reduced, arcColor = arcColor,
        )
        Spacer(Modifier.height(12.dp))

        // Endpoint labels, origin left / exit right like the diagram.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth()) {
                RouteEndpoint(
                    eyebrow = stringResource(R.string.route_origin),
                    code = originCode,
                    title = if (originCode.isNotBlank()) {
                        Countries.displayName(originCode, locale)
                    } else {
                        stringResource(R.string.route_origin_local)
                    },
                    subtitle = if (originCode.isNotBlank()) {
                        originCode
                    } else {
                        stringResource(R.string.route_origin_unknown)
                    },
                    dark = dark,
                    alignEnd = false,
                    modifier = Modifier.weight(1f),
                )
                RouteEndpoint(
                    eyebrow = stringResource(R.string.route_exit),
                    code = exitCode,
                    title = when {
                        exitCode.isNotBlank() -> Countries.displayName(exitCode, locale)
                        ipLookup -> stringResource(R.string.route_exit_checking)
                        else -> stringResource(R.string.route_exit_unknown)
                    },
                    subtitle = if (exitCode.isNotBlank()) exitCode else "",
                    dark = dark,
                    alignEnd = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RouteEndpoint(
    eyebrow: String,
    code: String,
    title: String,
    subtitle: String,
    dark: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        Text(
            eyebrow, color = routeMuted(dark), fontSize = 11.sp, lineHeight = 15.sp,
            softWrap = true,
            textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (code.isNotBlank()) {
                Flag(code, Modifier.size(width = 26.dp, height = 18.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(
                title, color = routeInk(dark), fontSize = 14.sp, lineHeight = 19.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
            )
        }
        if (subtitle.isNotBlank()) {
            Text(
                subtitle, color = routeMuted(dark), fontSize = 11.sp,
                lineHeight = 15.sp, softWrap = true,
                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
            )
        }
    }
}


// ---- Dotted world map (motion-graphic tunnel route) ----
// Coarse continent polygons in lon/lat; land dots are a fixed grid tested
// against them once. Country pins sit at real centroids; a country with no
// centroid entry, or no measured code at all, gets a ghost "?" pin that is
// deliberately NOT placed on a country.
private val LAND_POLYGONS: List<List<Pair<Float, Float>>> = listOf(
    // North America
    listOf(-168f to 66f,-140f to 70f,-125f to 71f,-110f to 68f,-95f to 69f,-85f to 66f,-80f to 73f,-70f to 62f,-65f to 50f,-70f to 44f,-74f to 40f,-76f to 35f,-81f to 26f,-84f to 30f,-90f to 21f,-97f to 16f,-105f to 20f,-110f to 24f,-117f to 33f,-122f to 37f,-124f to 46f,-132f to 56f,-152f to 60f,-165f to 60f),
    // Greenland
    listOf(-58f to 64f,-30f to 68f,-22f to 70f,-30f to 82f,-55f to 76f),
    // South America
    listOf(-78f to 7f,-72f to 12f,-64f to 10f,-52f to 5f,-44f to -3f,-35f to -8f,-39f to -15f,-48f to -26f,-57f to -35f,-65f to -41f,-68f to -50f,-71f to -54f,-74f to -50f,-73f to -37f,-71f to -20f,-75f to -15f,-80f to -5f,-80f to 1f),
    // Africa
    listOf(-17f to 15f,-10f to 31f,0f to 36f,10f to 37f,20f to 32f,32f to 31f,35f to 28f,38f to 22f,43f to 12f,51f to 12f,48f to 5f,42f to -5f,40f to -15f,36f to -22f,32f to -28f,20f to -35f,17f to -32f,12f to -18f,9f to -1f,-8f to 4f,-13f to 8f),
    // Eurasia
    listOf(-9f to 43f,-2f to 49f,0f to 51f,5f to 53f,8f to 57f,18f to 56f,21f to 60f,25f to 66f,30f to 70f,45f to 68f,60f to 69f,75f to 72f,90f to 75f,105f to 77f,120f to 73f,140f to 72f,160f to 70f,178f to 66f,170f to 60f,158f to 52f,142f to 50f,140f to 40f,129f to 33f,122f to 31f,120f to 25f,108f to 12f,103f to 6f,100f to 8f,98f to 16f,92f to 16f,88f to 22f,80f to 13f,77f to 8f,72f to 20f,66f to 25f,57f to 27f,52f to 26f,48f to 30f,44f to 29f,42f to 37f,36f to 36f,30f to 36f,27f to 37f,23f to 36f,19f to 40f,12f to 44f,3f to 43f,-9f to 37f),
    // Arabia
    listOf(35f to 29f,42f to 37f,48f to 30f,52f to 26f,59f to 22f,55f to 17f,45f to 12f,38f to 20f),
    // Britain / Ireland
    listOf(-5f to 50f,-3f to 53f,-5f to 56f,-3f to 58f,0f to 54f,1f to 51f),
    listOf(-10f to 52f,-6f to 52f,-6f to 55f,-10f to 55f),
    // Japan
    listOf(130f to 31f,133f to 34f,137f to 35f,140f to 37f,141f to 41f,142f to 44f,140f to 44f,138f to 38f,135f to 34f,131f to 33f),
    // Indonesia / SE Asia islands
    listOf(95f to 5f,105f to -6f,114f to -7f,120f to -9f,131f to -3f,141f to -3f,146f to -6f,141f to -8f,132f to -8f,119f to -10f,110f to -8f,100f to -3f,96f to 2f),
    listOf(109f to 1f,113f to 4f,119f to 1f,117f to -3f,110f to -3f),
    // Australia / New Zealand
    listOf(113f to -22f,114f to -32f,118f to -35f,124f to -33f,130f to -32f,136f to -35f,140f to -38f,145f to -38f,150f to -37f,153f to -27f,151f to -24f,146f to -19f,142f to -11f,142f to -17f,136f to -15f,132f to -11f,126f to -14f,122f to -17f,117f to -20f),
    listOf(167f to -45f,172f to -41f,174f to -37f,178f to -37f,176f to -40f,174f to -41f,169f to -46f),
    // Madagascar
    listOf(43f to -16f,47f to -15f,50f to -16f,47f to -24f,45f to -25f,43f to -22f),
)

private fun inPolygon(lon: Float, lat: Float, poly: List<Pair<Float, Float>>): Boolean {
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
        val (xi, yi) = poly[i]; val (xj, yj) = poly[j]
        if ((yi > lat) != (yj > lat) &&
            lon < (xj - xi) * (lat - yi) / (yj - yi) + xi
        ) inside = !inside
        j = i
    }
    return inside
}

/** Normalized (0..1, 0..1) land dots, lat cropped 78..-58. */
private val LAND_DOTS: List<Pair<Float, Float>> by lazy {
    buildList {
        var lat = 76f
        while (lat >= -56f) {
            var lon = -178f
            while (lon <= 178f) {
                if (LAND_POLYGONS.any { inPolygon(lon, lat, it) }) {
                    add((lon + 180f) / 360f to (78f - lat) / 136f)
                }
                lon += 3.4f
            }
            lat -= 3.4f
        }
    }
}

/** Real country centroids (lon, lat) for pin placement. */
private val CENTROIDS: Map<String, Pair<Float, Float>> = mapOf(
    "IR" to (53.7f to 32.4f), "NL" to (5.3f to 52.2f), "DE" to (10.4f to 51.1f),
    "GB" to (-3.4f to 55.4f), "FR" to (2.2f to 46.6f), "US" to (-98.6f to 39.8f),
    "CA" to (-106.3f to 56.1f), "FI" to (25.7f to 61.9f), "SE" to (18.6f to 60.1f),
    "NO" to (8.5f to 60.5f), "DK" to (9.5f to 56.3f), "CH" to (8.2f to 46.8f),
    "AT" to (14.1f to 47.6f), "BE" to (4.5f to 50.5f), "ES" to (-3.6f to 40.2f),
    "IT" to (12.6f to 42.8f), "PL" to (19.1f to 51.9f), "CZ" to (15.5f to 49.8f),
    "RO" to (25.0f to 45.9f), "BG" to (25.5f to 42.8f), "GR" to (22.0f to 39.1f),
    "TR" to (35.2f to 39.0f), "RU" to (90.0f to 60.0f), "UA" to (31.2f to 48.4f),
    "AE" to (54.3f to 24.2f), "SA" to (45.1f to 23.9f), "QA" to (51.2f to 25.3f),
    "IQ" to (43.7f to 33.2f), "AF" to (67.7f to 33.9f), "PK" to (69.3f to 30.4f),
    "IN" to (78.9f to 21.1f), "SG" to (103.8f to 1.35f), "HK" to (114.2f to 22.3f),
    "JP" to (138.3f to 36.2f), "KR" to (127.9f to 36.4f), "CN" to (104.2f to 35.9f),
    "AU" to (133.8f to -25.3f), "NZ" to (172.0f to -41.8f), "BR" to (-51.9f to -14.2f),
    "AR" to (-63.6f to -38.4f), "MX" to (-102.6f to 23.9f), "ZA" to (25.0f to -29.0f),
    "EG" to (30.8f to 26.8f), "NG" to (8.7f to 9.1f), "KE" to (37.9f to 0.5f),
    "IE" to (-8.2f to 53.4f), "PT" to (-8.2f to 39.6f), "HU" to (19.5f to 47.2f),
    "RS" to (20.8f to 44.0f), "HR" to (15.2f to 45.1f), "SK" to (19.7f to 48.7f),
    "SI" to (15.0f to 46.1f), "LT" to (24.0f to 56.0f), "LV" to (24.6f to 56.9f),
    "EE" to (25.0f to 58.6f), "IS" to (-19.0f to 65.0f), "LU" to (6.1f to 49.8f),
    "MD" to (28.4f to 47.4f), "BY" to (28.0f to 53.7f), "KZ" to (66.9f to 48.2f),
    "UZ" to (64.6f to 41.4f), "AM" to (44.8f to 40.1f), "GE" to (43.7f to 42.3f),
    "AZ" to (47.6f to 40.1f), "IL" to (34.9f to 31.0f), "JO" to (36.6f to 31.2f),
    "LB" to (35.9f to 33.9f), "KW" to (47.5f to 29.3f), "OM" to (57.0f to 21.5f),
    "BD" to (90.4f to 23.7f), "LK" to (80.7f to 7.9f), "NP" to (84.1f to 28.4f),
    "TH" to (101.0f to 15.9f), "VN" to (108.3f to 14.1f), "MY" to (102.0f to 4.2f),
    "ID" to (107.0f to -6.2f), "PH" to (122.0f to 12.9f), "TW" to (121.0f to 23.7f),
    "CL" to (-71.5f to -31.8f), "CO" to (-74.3f to 4.6f), "PE" to (-75.0f to -9.2f),
    "MA" to (-7.1f to 31.8f), "DZ" to (1.7f to 28.0f), "TN" to (9.6f to 33.9f),
    "GH" to (-1.2f to 7.9f), "ET" to (40.5f to 9.1f), "TZ" to (34.9f to -6.4f),
)

private fun pinFraction(code: String): Pair<Float, Float>? =
    CENTROIDS[code]?.let { (lon, lat) -> (lon + 180f) / 360f to (78f - lat) / 136f }

// ---- Pseudo-3D globe (motion-graphic tunnel route) ----
// Orthographic projection of the dotted continents onto a shaded sphere,
// centred between the measured endpoints, with a subtle parallax sway.
// The tunnel arc is lifted above the surface (altitude bulge) and packets
// ride it; pins sit at real country centroids on the sphere. An endpoint
// with no measured country gets a ghost "?" chip at the panel edge and its
// arc end parked off-globe - never placed on a country.

private data class Vec3(val x: Float, val y: Float, val z: Float)

private fun lonLatToVec(lonDeg: Float, latDeg: Float): Vec3 {
    val lon = Math.toRadians(lonDeg.toDouble())
    val lat = Math.toRadians(latDeg.toDouble())
    return Vec3(
        (kotlin.math.cos(lat) * kotlin.math.sin(lon)).toFloat(),
        kotlin.math.sin(lat).toFloat(),
        (kotlin.math.cos(lat) * kotlin.math.cos(lon)).toFloat(),
    )
}

@Composable
private fun TunnelWorldMap(
    originCode: String,
    exitCode: String,
    connected: Boolean,
    dark: Boolean,
    phase: androidx.compose.runtime.State<Float>,
    reduced: Boolean,
    arcColor: Color,
) {
    val originLL = CENTROIDS[originCode]
    val exitLL = CENTROIDS[exitCode]
    // Globe centre: midpoint of measured ends (clamped so the sphere reads
    // upright), else a neutral Atlantic/Europe view.
    val centerLon = when {
        originLL != null && exitLL != null -> (originLL.first + exitLL.first) / 2f
        exitLL != null -> exitLL.first
        originLL != null -> originLL.first
        else -> 20f
    }.coerceIn(-60f, 90f)
    val centerLat = when {
        originLL != null && exitLL != null -> (originLL.second + exitLL.second) / 2f
        exitLL != null -> exitLL.second
        originLL != null -> originLL.second
        else -> 30f
    }.coerceIn(5f, 55f)

    val panelBg = if (dark) {
        Brush.verticalGradient(listOf(Color(0xFF060D18), Color(0xFF0B1C30)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFEAF4FF), Color(0xFFCFE5FC)))
    }
    val dotColor = if (dark) Color(0xFF8FBEF2) else Color(0xFF3E7CC4)
    val height = 216.dp
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(height)
                .clip(RoundedCornerShape(26.dp))
                .background(panelBg)
                .border(1.dp, routeHairline(dark), RoundedCornerShape(26.dp)),
        ) {
            // Projected pin positions (fractions) for the flag chips; the
            // canvas recomputes the same projection with the live sway.
            fun projectFrac(ll: Pair<Float, Float>?): Pair<Float, Float>? {
                if (ll == null) return null
                val v = rotateGlobe(lonLatToVec(ll.first, ll.second), centerLon, centerLat, 0f)
                if (v.z < -0.05f) return null
                val r = 0.44f // sphere radius as fraction of height
                val aspect = maxWidth.value / height.value
                return (0.5f + v.x * r / aspect) to (0.52f - v.y * r)
            }
            val originFrac = projectFrac(originLL)
            val exitFrac = projectFrac(exitLL)

            Canvas(Modifier.fillMaxWidth().height(height)) {
                val sway = if (reduced) 0f
                    else kotlin.math.sin(phase.value * 2f * Math.PI).toFloat() * 4.5f
                val center = Offset(size.width / 2f, size.height * 0.52f)
                val radius = size.height * 0.44f
                fun project(v: Vec3): Offset =
                    Offset(center.x + v.x * radius, center.y - v.y * radius)
                fun surf(lon: Float, lat: Float): Vec3 =
                    rotateGlobe(lonLatToVec(lon, lat), centerLon, centerLat, sway)

                // Soft floor shadow + atmosphere halo.
                drawOval(
                    Color.Black.copy(alpha = if (dark) 0.45f else 0.16f),
                    topLeft = Offset(center.x - radius * 0.72f, center.y + radius * 0.88f),
                    size = androidx.compose.ui.geometry.Size(radius * 1.44f, radius * 0.22f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(HomeTokens.Accent.copy(alpha = 0.30f), Color.Transparent),
                        center, radius * 1.35f,
                    ),
                    radius = radius * 1.35f, center = center,
                )
                // Sphere body with depth shading (light from upper-left).
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = if (dark) listOf(
                            Color(0xFF1D3E63), Color(0xFF10263F), Color(0xFF081627),
                        ) else listOf(
                            Color(0xFFFFFFFF), Color(0xFFD6E9FC), Color(0xFFA9CDF3),
                        ),
                        center = Offset(center.x - radius * 0.42f, center.y - radius * 0.46f),
                        radius = radius * 1.55f,
                    ),
                    radius = radius, center = center,
                )
                // Graticule: latitude ellipses + longitude arcs, front only.
                val grat = dotColor.copy(alpha = if (dark) 0.20f else 0.22f)
                for (lat in -60..60 step 30) {
                    val pts = (0..48).mapNotNull { i ->
                        val v = surf(centerLon - 90f + i * 3.75f, lat.toFloat())
                        if (v.z > 0.02f) project(v) else null
                    }
                    if (pts.size > 1) drawPoints(pts, PointMode.Polygon, grat, 1.dp.toPx())
                }
                for (off in -60..60 step 30) {
                    val pts = (0..48).mapNotNull { i ->
                        val v = surf(centerLon + off, -84f + i * 3.5f)
                        if (v.z > 0.02f) project(v) else null
                    }
                    if (pts.size > 1) drawPoints(pts, PointMode.Polygon, grat, 1.dp.toPx())
                }
                // Dotted continents with depth: nearer dots bigger/brighter,
                // limb dots fade into the shading.
                for ((fx, fy) in LAND_DOTS) {
                    val lon = fx * 360f - 180f
                    val lat = 78f - fy * 136f
                    val v = surf(lon, lat)
                    if (v.z <= 0.015f) continue
                    val depth = v.z.coerceIn(0f, 1f)
                    drawCircle(
                        dotColor.copy(alpha = (0.18f + 0.72f * depth) * if (dark) 0.95f else 0.9f),
                        radius = (0.9f + 1.5f * depth).dp.toPx(),
                        center = project(v),
                    )
                }
                // Rim light.
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color.White.copy(alpha = 0.0f),
                            Color.White.copy(alpha = if (dark) 0.35f else 0.65f),
                            HomeTokens.Accent.copy(alpha = 0.25f),
                            Color.White.copy(alpha = 0.0f),
                        ), center,
                    ),
                    radius = radius, center = center,
                    style = Stroke(1.6.dp.toPx()),
                )

                // Arc endpoints in 3D; ghost ends park off-globe at edges.
                val startV = originLL?.let { surf(it.first, it.second) }
                val endV = exitLL?.let { surf(it.first, it.second) }
                val start = startV?.let { project(it) }
                    ?: Offset(size.width * 0.07f, size.height * 0.82f)
                val end = endV?.let { project(it) }
                    ?: Offset(size.width * 0.93f, size.height * 0.24f)
                fun arcPoint(t: Float): Offset {
                    if (startV != null && endV != null) {
                        // Slerp over the sphere, lifted by an altitude bulge.
                        val dot = (startV.x * endV.x + startV.y * endV.y + startV.z * endV.z)
                            .coerceIn(-1f, 1f)
                        val ang = kotlin.math.acos(dot)
                        val s = kotlin.math.sin(ang).coerceAtLeast(0.0001f)
                        val a = kotlin.math.sin((1f - t) * ang) / s
                        val b = kotlin.math.sin(t * ang) / s
                        val lift = 1f + 0.30f * kotlin.math.sin(t * Math.PI).toFloat()
                        val v = Vec3(
                            (startV.x * a + endV.x * b) * lift,
                            (startV.y * a + endV.y * b) * lift,
                            (startV.z * a + endV.z * b) * lift,
                        )
                        return project(v)
                    }
                    val mid = Offset((start.x + end.x) / 2f,
                        minOf(start.y, end.y) - size.height * 0.30f)
                    val u = 1f - t
                    return Offset(
                        u * u * start.x + 2f * u * t * mid.x + t * t * end.x,
                        u * u * start.y + 2f * u * t * mid.y + t * t * end.y,
                    )
                }
                val arc = Path().apply {
                    moveTo(start.x, start.y)
                    for (i in 1..48) {
                        val p = arcPoint(i / 48f); lineTo(p.x, p.y)
                    }
                }
                // Shadow of the arc on the surface, then glow + core.
                drawPath(arc, Color.Black.copy(alpha = if (dark) 0.35f else 0.14f),
                    style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
                drawPath(arc, arcColor.copy(alpha = 0.30f),
                    style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
                drawPath(
                    arc,
                    brush = Brush.linearGradient(
                        listOf(HomeTokens.Accent, arcColor), start, end,
                    ),
                    style = Stroke(
                        3.4.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = if (connected) null else PathEffect.dashPathEffect(
                            floatArrayOf(8.dp.toPx(), 7.dp.toPx()),
                            phase = -phase.value * 30.dp.toPx(),
                        ),
                    ),
                )
                // Packet dots with fading trails, swelling at the arc apex.
                val base = if (reduced) 0.35f else phase.value
                for (i in 0..3) {
                    val t = (base + i / 4f) % 1f
                    val fade = kotlin.math.sin(t * Math.PI).toFloat().coerceIn(0f, 1f)
                    val swell = 0.8f + 0.55f * fade
                    for (k in 1..4) {
                        val tt = t - k * 0.018f
                        if (tt < 0f) continue
                        drawCircle(arcColor.copy(alpha = 0.30f * fade * (1f - k / 5f)),
                            (3.4f - k * 0.55f).dp.toPx() * swell, arcPoint(tt))
                    }
                    drawCircle(Color.White.copy(alpha = fade), 4.8.dp.toPx() * swell, arcPoint(t))
                    drawCircle(arcColor.copy(alpha = fade), 3.5.dp.toPx() * swell, arcPoint(t))
                }
                // Pulsing pins with a raised bead (depth shadow + highlight).
                val pulse = if (reduced) 0.5f else phase.value
                listOf(start to HomeTokens.Accent, end to arcColor).forEach { (c, col) ->
                    for (r in 0..1) {
                        val u = (pulse + r * 0.5f) % 1f
                        drawCircle(col.copy(alpha = 0.38f * (1f - u)),
                            (7f + u * 18f).dp.toPx(), c,
                            style = Stroke(2.dp.toPx()))
                    }
                    drawCircle(Color.Black.copy(alpha = 0.22f), 7.dp.toPx(),
                        Offset(c.x + 1.5.dp.toPx(), c.y + 2.5.dp.toPx()))
                    drawCircle(col.copy(alpha = 0.28f), 11.dp.toPx(), c)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color.White, col, col),
                            Offset(c.x - 2.dp.toPx(), c.y - 2.5.dp.toPx()),
                            9.dp.toPx(),
                        ),
                        radius = 6.2.dp.toPx(), center = c,
                    )
                    drawCircle(Color.White, 2.2.dp.toPx(),
                        Offset(c.x - 1.6.dp.toPx(), c.y - 2.dp.toPx()))
                }
            }
            // Flag chips floating above measured pins; "?" at ghost edges.
            val chips = listOf(
                Triple(originFrac ?: (0.07f to 0.82f), originCode, originLL != null),
                Triple(exitFrac ?: (0.93f to 0.24f), exitCode, exitLL != null),
            )
            chips.forEach { (frac, code, measured) ->
                val x = (maxWidth * frac.first - 17.dp).coerceIn(4.dp, maxWidth - 38.dp)
                val y = (height * frac.second - 36.dp).coerceIn(4.dp, height - 30.dp)
                Box(
                    Modifier.offset(x = x, y = y)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (dark) Color(0xFF12233A) else Color.White)
                        .border(1.dp, routeHairline(dark), RoundedCornerShape(9.dp))
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                ) {
                    if (measured && code.isNotBlank()) {
                        Flag(code, Modifier.size(width = 24.dp, height = 16.dp))
                    } else {
                        Text("?", color = routeMuted(dark), fontSize = 12.sp,
                            lineHeight = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

/** Rotate a surface vector so (centerLon, centerLat) faces the viewer,
 *  plus a subtle parallax sway in degrees of longitude. */
private fun rotateGlobe(v: Vec3, centerLon: Float, centerLat: Float, swayDeg: Float): Vec3 {
    val lonR = Math.toRadians((centerLon + swayDeg).toDouble())
    val latR = Math.toRadians(centerLat.toDouble())
    // Yaw around Y so centre longitude comes to z+.
    val x1 = (v.x * kotlin.math.cos(lonR) - v.z * kotlin.math.sin(lonR)).toFloat()
    val z1 = (v.x * kotlin.math.sin(lonR) + v.z * kotlin.math.cos(lonR)).toFloat()
    // Pitch around X so centre latitude comes to the equator.
    val y2 = (v.y * kotlin.math.cos(latR) - z1 * kotlin.math.sin(latR)).toFloat()
    val z2 = (v.y * kotlin.math.sin(latR) + z1 * kotlin.math.cos(latR)).toFloat()
    return Vec3(x1, y2, z2)
}

/**
 * Data used today, from the real per-day tunnel counters, with the daily
 * limit's progress and warning. Shown in every state - today's usage is
 * real whether or not the tunnel is up right now. At 80% the card turns
 * amber, at 100% red; the matching notification is fired separately by
 * [DataUsageLimit.checkAndNotify]. OFF/UNLIMITED show the total with no
 * bar and say so plainly.
 */
@Composable
fun HomeDataUsageCard(
    today: DayUsage,
    limitMode: DailyDataLimitMode,
    limitBytes: Long?,
    dark: Boolean,
) {
    val used = today.total
    val level = DataUsageLimit.level(used, limitBytes)
    val fraction = DataUsageLimit.fraction(used, limitBytes)
    val percent = (fraction * 100).toInt()
    val reduced = rememberReducedMotion()
    val barFraction = rememberAnimatedFloatState(
        target = fraction.coerceIn(0f, 1f),
        label = "dataUsageBar",
        stiffness = 320f,
    )
    val levelColor by animateColorAsState(
        targetValue = when (level) {
            DataUsageLimit.Level.REACHED -> HomeTokens.Danger
            DataUsageLimit.Level.WARNING -> RouteAmber
            DataUsageLimit.Level.NONE -> HomeTokens.Accent
        },
        animationSpec = motionSpec(reduced, stiffness = 420f),
        label = "dataUsageLevel",
    )

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .softAppear(delayMillis = 255, rise = 10.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(routeCardBg(dark))
            .border(1.dp, routeHairline(dark), RoundedCornerShape(32.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.DataUsage, null,
                tint = levelColor, modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.data_today_title),
                color = routeInk(dark), fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, softWrap = true,
                modifier = Modifier.weight(1f),
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    Format.bytes(used),
                    color = routeInk(dark), fontSize = 17.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold, softWrap = false,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        // Download / upload split of the same real counters.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UsageSplitCell(
                label = stringResource(R.string.data_download),
                value = Format.bytes(today.rx),
                down = true, dark = dark, modifier = Modifier.weight(1f),
            )
            UsageSplitCell(
                label = stringResource(R.string.data_upload),
                value = Format.bytes(today.tx),
                down = false, dark = dark, modifier = Modifier.weight(1f),
            )
        }

        if (limitBytes != null) {
            Spacer(Modifier.height(14.dp))
            // Progress toward the cap; width glides as counters tick.
            Box(
                Modifier.fillMaxWidth().height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(routeHairline(dark)),
            ) {
                Box(
                    Modifier.fillMaxWidth(barFraction.value.coerceIn(0f, 1f))
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(HomeTokens.Accent, levelColor),
                            ),
                        ),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                ) {
                    Text(
                        stringResource(
                            R.string.data_usage_of_limit_fmt,
                            Format.bytes(used), Format.bytes(limitBytes), percent,
                        ),
                        color = routeMuted(dark), fontSize = 12.sp,
                        lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                        softWrap = true, modifier = Modifier.weight(1f),
                    )
                }
                if (level == DataUsageLimit.Level.NONE) {
                    Text(
                        stringResource(
                            R.string.data_usage_remaining_fmt,
                            Format.bytes((limitBytes - used).coerceAtLeast(0L)),
                        ),
                        color = routeMuted(dark), fontSize = 12.sp,
                        lineHeight = 17.sp, softWrap = true,
                    )
                }
            }
            if (level != DataUsageLimit.Level.NONE) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(levelColor.copy(alpha = if (dark) 0.18f else 0.12f))
                        .border(1.dp, levelColor.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber, null,
                        tint = levelColor, modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = if (level == DataUsageLimit.Level.REACHED) {
                            stringResource(
                                R.string.data_usage_reached_fmt,
                                Format.bytes(used), Format.bytes(limitBytes),
                            )
                        } else {
                            stringResource(
                                R.string.data_usage_warning_fmt,
                                percent, Format.bytes(limitBytes),
                            )
                        },
                        color = routeInk(dark), fontSize = 13.sp, lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold, softWrap = true,
                    )
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(
                    if (limitMode == DailyDataLimitMode.UNLIMITED) {
                        R.string.data_usage_no_limit_unlimited
                    } else {
                        R.string.data_usage_no_limit_off
                    },
                ),
                color = routeMuted(dark), fontSize = 12.sp, lineHeight = 17.sp,
                softWrap = true,
            )
        }
    }
}

@Composable
private fun UsageSplitCell(
    label: String,
    value: String,
    down: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(if (dark) Color(0xFF161B22) else Color(0xFFEEF1F5))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (down) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
            null, tint = HomeTokens.Accent, modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(7.dp))
        Column {
            Text(
                label, color = routeMuted(dark), fontSize = 11.sp,
                lineHeight = 15.sp, softWrap = true,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    value, color = routeInk(dark), fontSize = 13.sp,
                    lineHeight = 17.sp, fontWeight = FontWeight.Bold,
                    softWrap = false,
                )
            }
        }
    }
}
