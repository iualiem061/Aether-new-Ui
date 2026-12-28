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
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
private fun routeInk(dark: Boolean) = if (dark) Color.White else Color(0xFF0B0D10)
private fun routeMuted(dark: Boolean) = if (dark) Color(0xFF9A9A9A) else Color(0xFF5B6472)
private fun routeCardBg(dark: Boolean) = if (dark) Color(0xFF0A0A0A) else Color.White
private fun routeHairline(dark: Boolean) = if (dark) Color(0xFF222222) else Color(0xFFE4E9F1)
private val RouteAmber = Color(0xFFF59E0B)
// Palette adapted from the user-supplied Global Optical Backbone source:
// sapphire subsea strands, ice sheen, white pulse core, vermilion fault.
private val GobSapphire = Color(0xFF52B2FF)
private val GobSapphireDeep = Color(0xFF3C93FF)
private val GobIce = Color(0xFF74CEFF)
private val GobVermilion = Color(0xFFFF4260)
private val GobVermilionDeep = Color(0xFFD9304E)

/** Tunnel line styles; variants are screenshot-harness proposals. */
enum class TunnelLineStyle { CURRENT, WHITE_CLEAN, ICE_BLUE_THIN, DASHED_WHITE, GOLD_AMBER }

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
    lineStyle: TunnelLineStyle = TunnelLineStyle.CURRENT,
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
                        Modifier.size(7.dp).clip(CircleShape).background(arcColor.copy(alpha = if (reduced) 1f else 0.55f + 0.45f * kotlin.math.sin(phase.value * 6.2832f))),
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
            phase = phase, reduced = reduced, arcColor = arcColor, lineStyle = lineStyle,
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


// ---- World map data (motion-graphic tunnel route) ----
// Country borders/coastlines and the land-dot grid are real Natural Earth
// 110m geometry, embedded in WorldBorders.kt (source + licence cited there).
// Country pins sit at real centroids; a country with no centroid entry, or
// no measured code at all, gets a ghost "?" pin that is deliberately NOT
// placed on a country.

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

// ---- Pseudo-3D globe (motion-graphic tunnel route) ----
// Orthographic projection of the dotted continents and real country
// borders (WorldBorders) onto a shaded sphere,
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
    lineStyle: TunnelLineStyle = TunnelLineStyle.CURRENT,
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
        Brush.radialGradient(
            listOf(Color(0xFF0B1626), Color(0xFF02040A), Color(0xFF000000)),
        )
    } else {
        Brush.radialGradient(
            listOf(Color(0xFFF4FAFF), Color(0xFFDCEEFF), Color(0xFFB9D9F8)),
        )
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

                // Cinematic key light from upper-left; every surface element
                // below (dots, borders) is shaded by its real 3D normal
                // against this direction, so the terminator falls where it
                // physically should instead of being painted on.
                val lx = -0.52f; val ly = 0.62f; val lz = 0.59f
                // Soft floor shadow + layered atmosphere halo.
                drawOval(
                    Color.Black.copy(alpha = if (dark) 0.55f else 0.18f),
                    topLeft = Offset(center.x - radius * 0.74f, center.y + radius * 0.90f),
                    size = androidx.compose.ui.geometry.Size(radius * 1.48f, radius * 0.20f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(
                            Color.Transparent,
                            HomeTokens.Accent.copy(alpha = if (dark) 0.34f else 0.22f),
                            Color.Transparent,
                        ),
                        center, radius * 1.42f,
                    ),
                    radius = radius * 1.42f, center = center,
                )
                // Sphere body: bright specular shoulder toward the light,
                // deep ocean falloff into the night side.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = if (dark) listOf(
                            Color(0xFF3D6FA8), Color(0xFF1B3A5E),
                            Color(0xFF0A1B30), Color(0xFF030A16),
                        ) else listOf(
                            Color(0xFFFFFFFF), Color(0xFFE3F1FE),
                            Color(0xFFB7D8F7), Color(0xFF8FBDEE),
                        ),
                        center = Offset(center.x - radius * 0.46f, center.y - radius * 0.52f),
                        radius = radius * 1.62f,
                    ),
                    radius = radius, center = center,
                )
                // Graticule: latitude ellipses + longitude arcs, front only.
                val grat = dotColor.copy(alpha = if (dark) 0.14f else 0.16f)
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
                // Rotation trig once per frame; the precomputed unit
                // vectors of dots/borders rotate inline, no allocation.
                val cosLon = kotlin.math.cos(
                    Math.toRadians((centerLon + sway).toDouble()),
                ).toFloat()
                val sinLon = kotlin.math.sin(
                    Math.toRadians((centerLon + sway).toDouble()),
                ).toFloat()
                val cosLat = kotlin.math.cos(Math.toRadians(centerLat.toDouble())).toFloat()
                val sinLat = kotlin.math.sin(Math.toRadians(centerLat.toDouble())).toFloat()
                var rx = 0f; var ry = 0f; var rz = 0f
                fun rotate(x: Float, y: Float, z: Float) {
                    val z1 = x * sinLon + z * cosLon
                    rx = x * cosLon - z * sinLon
                    ry = y * cosLat - z1 * sinLat
                    rz = y * sinLat + z1 * cosLat
                }
                // Dotted continents with depth: nearer dots bigger/brighter,
                // limb dots fade into the shading.
                val dots = WorldBorders.landDots
                var di = 0
                while (di < dots.size) {
                    rotate(dots[di], dots[di + 1], dots[di + 2]); di += 3
                    if (rz <= 0.015f) continue
                    val depth = rz.coerceIn(0f, 1f)
                    // Diffuse term from the surface normal (rx, ry, rz):
                    // dots on the night side sink into shadow, dots near
                    // the specular shoulder flare.
                    val diffuse = (rx * lx + ry * ly + rz * lz).coerceIn(0f, 1f)
                    val lit = 0.10f + 0.90f * diffuse * diffuse
                    drawCircle(
                        dotColor.copy(
                            alpha = ((0.10f + 0.85f * depth) * lit)
                                .coerceIn(0f, 1f) * if (dark) 1f else 0.92f,
                        ),
                        radius = (0.75f + 1.65f * depth * (0.55f + 0.45f * diffuse)).dp.toPx(),
                        center = Offset(center.x + rx * radius, center.y - ry * radius),
                    )
                }
                // Real country borders/coastlines (Natural Earth, see
                // WorldBorders) over the dots. Segments are clipped at the
                // limb (z = 0) and bucketed by depth into four paths, so
                // borders fade into the shading like the dots do; long
                // straight borders are slerp-subdivided so they follow the
                // sphere instead of cutting across it. Antimeridian rings
                // were longitude-unwrapped in the data, and projection is
                // through 3D vectors, so no segment streaks across the globe.
                val borderColor = if (dark) Color(0xFFCFE6FF) else Color(0xFF155E9E)
                val buckets = Array(8) { Path() }
                fun emit(
                    ax: Float, ay: Float, az: Float,
                    bx: Float, by: Float, bz: Float,
                ) {
                    if (az <= 0f && bz <= 0f) return
                    var x0 = ax; var y0 = ay; var z0 = az
                    var x1 = bx; var y1 = by; var z1 = bz
                    if (az <= 0f || bz <= 0f) {
                        // Clip at the limb and renormalize onto the sphere.
                        val t = az / (az - bz)
                        var ix = ax + (bx - ax) * t
                        var iy = ay + (by - ay) * t
                        val len = kotlin.math.sqrt(ix * ix + iy * iy)
                            .coerceAtLeast(0.0001f)
                        ix /= len; iy /= len
                        if (az <= 0f) { x0 = ix; y0 = iy; z0 = 0f }
                        else { x1 = ix; y1 = iy; z1 = 0f }
                    }
                    val mx = (x0 + x1) / 2f; val my = (y0 + y1) / 2f
                    val mz = (z0 + z1) / 2f
                    val diffuse = (mx * lx + my * ly + mz * lz).coerceIn(0f, 1f)
                    val shade = (mz.coerceIn(0f, 1f) * 0.45f + diffuse * 0.55f)
                    val path = buckets[(shade * 8f).toInt().coerceAtMost(7)]
                    path.moveTo(center.x + x0 * radius, center.y - y0 * radius)
                    path.lineTo(center.x + x1 * radius, center.y - y1 * radius)
                }
                fun segment(
                    ax: Float, ay: Float, az: Float,
                    bx: Float, by: Float, bz: Float,
                ) {
                    val dot = (ax * bx + ay * by + az * bz).coerceIn(-1f, 1f)
                    if (dot > 0.9986f) { // under ~3 degrees: straight is fine
                        emit(ax, ay, az, bx, by, bz); return
                    }
                    val ang = kotlin.math.acos(dot)
                    val s = kotlin.math.sin(ang).coerceAtLeast(0.0001f)
                    val steps = (ang / 0.035f).toInt().coerceIn(2, 12)
                    var px = ax; var py = ay; var pz = az
                    for (k in 1..steps) {
                        val t = k.toFloat() / steps
                        val a = kotlin.math.sin((1f - t) * ang) / s
                        val b = kotlin.math.sin(t * ang) / s
                        val cx = ax * a + bx * b
                        val cy = ay * a + by * b
                        val cz = az * a + bz * b
                        emit(px, py, pz, cx, cy, cz)
                        px = cx; py = cy; pz = cz
                    }
                }
                for (ring in WorldBorders.rings) {
                    val n = ring.size / 3
                    if (n < 2) continue
                    rotate(ring[(n - 1) * 3], ring[(n - 1) * 3 + 1], ring[(n - 1) * 3 + 2])
                    var px = rx; var py = ry; var pz = rz
                    for (i in 0 until n) {
                        rotate(ring[i * 3], ring[i * 3 + 1], ring[i * 3 + 2])
                        segment(px, py, pz, rx, ry, rz)
                        px = rx; py = ry; pz = rz
                    }
                }
                // Glow underlay for the lit half, then crisp hairlines:
                // eight shade buckets give a smooth terminator falloff.
                val bucketAlpha = floatArrayOf(
                    0.05f, 0.12f, 0.22f, 0.36f, 0.52f, 0.68f, 0.84f, 0.98f,
                )
                buckets.forEachIndexed { i, path ->
                    if (i >= 4) drawPath(
                        path,
                        HomeTokens.Accent.copy(alpha = 0.10f + 0.05f * (i - 4)),
                        style = Stroke(
                            3.2.dp.toPx(),
                            cap = StrokeCap.Round, join = StrokeJoin.Round,
                        ),
                    )
                }
                buckets.forEachIndexed { i, path ->
                    drawPath(
                        path,
                        borderColor.copy(
                            alpha = bucketAlpha[i] * if (dark) 1f else 0.88f,
                        ),
                        style = Stroke(
                            0.95.dp.toPx(),
                            cap = StrokeCap.Round, join = StrokeJoin.Round,
                        ),
                    )
                }
                // Terminator shadow + specular sheen, clipped to the disc
                // by drawing inside the sphere radius only.
                drawCircle(
                    brush = Brush.linearGradient(
                        listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = if (dark) 0.42f else 0.16f),
                        ),
                        Offset(center.x - radius * 0.25f, center.y - radius * 0.35f),
                        Offset(center.x + radius, center.y + radius * 0.85f),
                    ),
                    radius = radius, center = center,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.34f else 0.55f),
                            Color.Transparent,
                        ),
                        Offset(center.x - radius * 0.48f, center.y - radius * 0.55f),
                        radius * 0.72f,
                    ),
                    radius = radius, center = center,
                )
                // Rim light.
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color.White.copy(alpha = 0.0f),
                            Color.White.copy(alpha = if (dark) 0.75f else 0.85f),
                            HomeTokens.Accent.copy(alpha = 0.55f),
                            Color.White.copy(alpha = 0.0f),
                        ), center,
                    ),
                    radius = radius, center = center,
                    style = Stroke(2.0.dp.toPx()),
                )

                // Optical backbone strands (adapted from the supplied GOB
                // source): thin sapphire great-circle fibres between hub
                // cities, each carrying a micro-packet with an exponential
                // tail (its opticalMicroPacket falloff), white nose.
                val hubs = listOf(
                    -0.13f to 51.5f, 4.9f to 52.37f, 8.68f to 50.11f,
                    2.35f to 48.86f, 28.98f to 41.01f, 55.27f to 25.2f,
                    51.53f to 35.69f, 67.0f to 24.86f, 72.88f to 19.08f,
                    80.27f to 13.08f, 100.5f to 13.76f, 103.85f to 1.29f,
                    114.17f to 22.32f, 121.47f to 31.23f, 126.98f to 37.57f,
                    139.69f to 35.69f, 151.21f to -33.87f, -74.01f to 40.71f,
                    -87.63f to 41.88f, -122.42f to 37.77f, -46.63f to -23.55f,
                    18.42f to -33.92f, 31.24f to 30.06f, 3.39f to 6.45f,
                )
                val links = listOf(
                    0 to 1, 0 to 2, 0 to 3, 1 to 2, 2 to 4, 3 to 4, 4 to 5,
                    4 to 6, 5 to 6, 5 to 7, 6 to 7, 7 to 8, 8 to 9, 9 to 10,
                    10 to 11, 11 to 12, 12 to 13, 13 to 14, 14 to 15, 12 to 15,
                    11 to 16, 0 to 17, 17 to 18, 18 to 19, 19 to 15, 17 to 20,
                    0 to 22, 22 to 21, 22 to 23, 3 to 22, 5 to 9, 1 to 17,
                )
                fun slerpV(a: Vec3, b: Vec3, t: Float): Vec3 {
                    val d = (a.x * b.x + a.y * b.y + a.z * b.z).coerceIn(-1f, 1f)
                    val ang = kotlin.math.acos(d)
                    val sn = kotlin.math.sin(ang).coerceAtLeast(0.0001f)
                    val wa = kotlin.math.sin((1f - t) * ang) / sn
                    val wb = kotlin.math.sin(t * ang) / sn
                    return Vec3(a.x * wa + b.x * wb, a.y * wa + b.y * wb, a.z * wa + b.z * wb)
                }
                links.forEachIndexed { li, (ai, bi) ->
                    val a = surf(hubs[ai].first, hubs[ai].second)
                    val b = surf(hubs[bi].first, hubs[bi].second)
                    val strand = Path(); var pen = false
                    for (i in 0..28) {
                        val v = slerpV(a, b, i / 28f)
                        if (v.z <= 0.01f) { pen = false; continue }
                        val pt = project(v)
                        if (!pen) { strand.moveTo(pt.x, pt.y); pen = true }
                        else strand.lineTo(pt.x, pt.y)
                    }
                    drawPath(strand, GobSapphire.copy(alpha = if (dark) 0.34f else 0.30f),
                        style = Stroke(0.9.dp.toPx(), cap = StrokeCap.Round))
                    // Micro-packet: bright nose, exponential tail behind it.
                    val hash = ((li * 37) % 100) / 100f
                    val head = if (reduced) hash else (phase.value * (0.7f + hash * 0.6f) + hash) % 1.25f - 0.12f
                    for (k in 0..7) {
                        val t0 = head - k * 0.022f; val t1 = head - (k + 1) * 0.022f
                        if (t1 < 0f || t0 > 1f) continue
                        val v0 = slerpV(a, b, t0.coerceIn(0f, 1f))
                        val v1 = slerpV(a, b, t1.coerceIn(0f, 1f))
                        if (v0.z <= 0.01f || v1.z <= 0.01f) continue
                        val tail = kotlin.math.exp(-k * 0.55f)
                        drawLine(
                            if (k == 0) Color.White else GobIce,
                            project(v1), project(v0),
                            strokeWidth = (1.7f - k * 0.14f).dp.toPx(),
                            cap = StrokeCap.Round,
                            alpha = (if (dark) 0.95f else 0.85f) * tail,
                        )
                    }
                }
                // Hub nodes.
                hubs.forEach { (lon, lat) ->
                    val v = surf(lon, lat)
                    if (v.z > 0.03f) drawCircle(
                        GobIce.copy(alpha = 0.35f + 0.6f * v.z.coerceIn(0f, 1f)),
                        1.6.dp.toPx(), project(v),
                    )
                }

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
                // Route fibre: sapphire when live; while connecting it
                // breathes vermilion with opposing fault waves (GOB fault
                // shader), never a fake green.
                val breath = if (reduced) 0.85f
                    else 0.72f + 0.28f * kotlin.math.sin(phase.value * 6.2832f * 2f)
                // Dark casing separates the main route from the thin backbone fibres.
                drawPath(
                    arc,
                    color = if (dark) Color.Black.copy(alpha = 0.72f)
                    else Color.White.copy(alpha = 0.88f),
                    style = Stroke(6.2.dp.toPx(), cap = StrokeCap.Round),
                )
                val lineBrush = Brush.linearGradient(
                    when {
                        !connected -> listOf(Color(0xFFEF4444), Color(0xFFF97316), Color(0xFFFACC15))
                        lineStyle == TunnelLineStyle.WHITE_CLEAN -> listOf(Color.White, Color.White)
                        lineStyle == TunnelLineStyle.ICE_BLUE_THIN -> listOf(GobIce, GobIce)
                        lineStyle == TunnelLineStyle.DASHED_WHITE -> listOf(Color.White, Color.White)
                        lineStyle == TunnelLineStyle.GOLD_AMBER -> listOf(Color(0xFFF59E0B), Color(0xFFFCD34D))
                        else -> listOf(Color(0xFF2563EB), Color(0xFF06B6D4), Color(0xFF22C55E), Color(0xFFA3E635))
                    }, start, end,
                )
                drawPath(
                    arc, brush = lineBrush,
                    alpha = if (connected) 1f else breath,
                    style = Stroke(
                        when (lineStyle) {
                            TunnelLineStyle.ICE_BLUE_THIN -> 2.0.dp.toPx()
                            TunnelLineStyle.WHITE_CLEAN -> 3.0.dp.toPx()
                            TunnelLineStyle.DASHED_WHITE -> 2.6.dp.toPx()
                            TunnelLineStyle.GOLD_AMBER -> 3.0.dp.toPx()
                            TunnelLineStyle.CURRENT -> 3.7.dp.toPx()
                        }, cap = StrokeCap.Round,
                        pathEffect = if (!connected || lineStyle == TunnelLineStyle.DASHED_WHITE) PathEffect.dashPathEffect(
                            floatArrayOf(7.dp.toPx(), 6.dp.toPx()),
                            phase = -phase.value * 24.dp.toPx(),
                        ) else null,
                    ),
                )
                // Optical packets: white nose + exponential tail segments.
                val base = if (reduced) 0.35f else phase.value
                for (i in 0..2) {
                    val head = (base + i / 3f) % 1f
                    for (k in 0..8) {
                        val t0 = head - k * 0.018f; val t1 = head - (k + 1) * 0.018f
                        if (t1 < 0f) continue
                        val fade = kotlin.math.sin(head * Math.PI).toFloat().coerceIn(0f, 1f)
                        drawLine(
                            when {
                                k == 0 -> Color.White
                                lineStyle == TunnelLineStyle.GOLD_AMBER -> Color(0xFFFBBF24)
                                lineStyle != TunnelLineStyle.CURRENT -> Color.White
                                connected && k < 4 -> Color(0xFF22D3EE)
                                connected -> Color(0xFF4ADE80)
                                else -> Color(0xFFFBBF24)
                            },
                            arcPoint(t1), arcPoint(t0),
                            strokeWidth = (4.6f - k * 0.34f).dp.toPx(),
                            cap = StrokeCap.Round,
                            alpha = 0.95f * fade * kotlin.math.exp(-k * 0.42f),
                        )
                    }
                }
                // Simple endpoint pins: soft single ring + solid dot.
                val pulse = if (reduced) 0.5f else phase.value
                listOf(start to HomeTokens.Accent, end to arcColor).forEach { (c, col) ->
                    drawCircle(
                        col.copy(alpha = 0.28f * (1f - pulse)),
                        (6f + pulse * 10f).dp.toPx(), c,
                        style = Stroke(1.2.dp.toPx()),
                    )
                    drawCircle(if (dark) Color.White else Color.White, 5.dp.toPx(), c)
                    drawCircle(col, 3.4.dp.toPx(), c)
                }
            }
            // Liquid-glass rim (adapted from GOB computeLiquidGlassRim):
            // three asynchronous light pockets travelling the panel edge,
            // sapphire live / vermilion connecting. Layered strokes, no blur.
            Canvas(Modifier.fillMaxWidth().height(height)) {
                val inset = 1.2.dp.toPx()
                val rimPath = Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            inset, inset, size.width - inset, size.height - inset,
                            25.dp.toPx(), 25.dp.toPx(),
                        ),
                    )
                }
                val measure = PathMeasure(); measure.setPath(rimPath, false)
                val len = measure.length
                if (len > 0f) {
                    val t = if (reduced) 0.2f else phase.value
                    val pockets = listOf(t to 1f, (1f - t * 0.7f + 0.38f) % 1f to 0.74f,
                        (t * 0.45f + 0.71f) % 1f to 0.56f)
                    pockets.forEach { (pos, gain) ->
                        for (k in -10..10) {
                            val d = ((pos + k * 0.006f) % 1f + 1f) % 1f
                            val pt = measure.getPosition(d * len)
                            val fall = kotlin.math.exp(-(k * k) / 28f)
                            drawCircle(
                                (if (connected) GobIce else GobVermilion)
                                    .copy(alpha = 0.16f * gain * fall),
                                5.5.dp.toPx(), pt,
                            )
                            drawCircle(
                                Color.White.copy(alpha = 0.55f * gain * fall),
                                1.4.dp.toPx(), pt,
                            )
                        }
                    }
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
                        .background(if (dark) Color(0xFF161616) else Color.White)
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
            .background(if (dark) Color(0xFF111111) else Color(0xFFEEF1F5))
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
