package com.aethergui.app.core

/**
 * Sanitized bug reports (priority 5).
 *
 * The old export paths were unsafe by default: `redactLogs` defaults
 * OFF, so Logs copy/share shipped raw lines, the crash banner's copy
 * button shipped the raw report (including 40 raw core-log lines),
 * and even with redaction on, the line redactor only folded IPs and
 * hostnames to their first label - UUIDs, passwords, tokens, config
 * links and URLs passed through untouched.
 *
 * This builder inverts that:
 *
 *  - Redaction is ON by default and independent of the log-screen
 *    switch. Turning it off is an explicit per-report choice and the
 *    report header says so in plain words.
 *  - [LogRedactor] covers config links, URLs, UUIDs, passwords /
 *    tokens / keys (key=value, JSON, headers, `key is value`), IPs,
 *    hostnames, emails and long high-entropy blobs, in that order.
 *  - The app/device/settings summary is an allowlist by construction:
 *    the input types have no field that could carry a server address,
 *    a credential, a package list, a profile name or a device serial,
 *    so even an unredacted report cannot leak them from the summary.
 *    Only the free-text sections (logs, crash) depend on the redactor.
 *
 * Pure logic, no Android types; [BugReportCollector] gathers inputs.
 */
object LogRedactor {

    const val CONFIG = "[redacted-config]"
    const val URL = "[redacted-url]"
    const val SECRET = "[redacted-secret]"
    const val UUID = "[redacted-uuid]"
    const val IP = "[redacted-ip]"
    const val HOST = "[redacted-host]"
    const val EMAIL = "[redacted-email]"
    const val TOKEN = "[redacted-token]"

    // Config share links first: the whole token is a credential
    // (uuid/password inside, often percent-encoded or base64).
    private val CONFIG_LINK = Regex(
        """(?i)\b(?:vless|vmess|trojan|ss|ssr|hysteria2|hy2|tuic|wireguard|wg|socks5|socks|http-proxy)://\S+""",
    )

    // Any other URL: host, path and query can all carry tokens
    // (subscription links especially), so the whole thing goes.
    private val ANY_URL = Regex("""(?i)\b[a-z][a-z0-9+.-]{1,30}://\S+""")

    // Authorization / Cookie headers, value to end of line.
    private val AUTH_HEADER = Regex(
        """(?i)\b(authorization|proxy-authorization|cookie|set-cookie)\s*:\s*[^\r\n]+""",
    )

    // key=value / key: value / "key":"value" / key is value, for every
    // secret-shaped key the cores and share links use. The value may
    // be quoted; an unquoted value ends at whitespace or a delimiter.
    private val SECRET_KV = Regex(
        """(?i)["']?\b(password|passwd|pwd|pass|token|access[_-]?token|refresh[_-]?token|api[_-]?key|apikey|secret|client[_-]?secret|private[_-]?key|public[_-]?key|pbk|sid|short[_-]?id|spx|uuid|user[_-]?id|userid|auth|credential|obfs[_-]?password|preshared[_-]?key|psk)\b["']?\s*(?:[:=]|is)\s*(?:"[^"]*"|'[^']*'|[^\s,;}\]]+)""",
    )

    // host=/sni=/server= style endpoints, including single-label
    // hosts the dotted-hostname pattern cannot see. [:=] only, so
    // prose like "the server is down" is never touched.
    private val HOST_KV = Regex(
        """(?i)["']?\b(host|sni|address|server|endpoint|peer|domain)\b["']?\s*[:=]\s*(?:"[^"]*"|'[^']*'|[^\s,;}\]]+)""",
    )

    // Bearer / Basic credentials without a header name.
    private val BEARER = Regex("""(?i)\b(bearer|basic)\s+[A-Za-z0-9._~+/=-]{8,}""")

    private val UUID_RE = Regex(
        """(?i)\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b""",
    )

    private val EMAIL_RE = Regex(
        """\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""",
    )

    // IPv6, full and compressed, optional zone id. Brackets are left
    // in place by the caller-visible match (only the address goes).
    private val IPV6_RE = Regex(
        """(?i)(?:\b(?:[0-9a-f]{1,4}:)+:(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*)?|::[0-9a-f]{1,4}\b|\b[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){2,7}\b)(?:%[A-Za-z0-9_.-]+)?""",
    )

    private val IPV4_RE = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")

    // Dotted hostnames. The tail must be alphabetic so versions
    // (v1.2.5) and decimals survive; code packages and file names are
    // filtered in the replacement, not the pattern.
    private val HOST_RE = Regex(
        """\b(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}\b""",
    )

    // Long opaque blobs: REALITY keys, base64 payloads, hex ids.
    // 32+ chars with no separators; ordinary log words never reach it.
    private val LONG_TOKEN = Regex("""\b[A-Za-z0-9+/=_-]{32,}\b""")

    /** Prefixes that are code, not endpoints: stack traces stay readable. */
    private val CODE_PREFIXES = listOf(
        "com.aethergui.", "java.", "javax.", "kotlin.", "kotlinx.",
        "android.", "androidx.", "org.json.", "sun.", "jdk.",
    )

    /** File-name tails that are not hostnames. */
    private val FILE_TAILS = setOf(
        "kt", "java", "log", "txt", "json", "xml", "yaml", "yml",
        "toml", "properties", "apk", "so", "png", "jpg", "md",
    )

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var out = text
        out = CONFIG_LINK.replace(out, CONFIG)
        out = ANY_URL.replace(out, URL)
        out = AUTH_HEADER.replace(out) { m -> m.groupValues[1] + ": " + SECRET }
        out = SECRET_KV.replace(out) { m -> m.groupValues[1] + "=" + SECRET }
        out = HOST_KV.replace(out) { m -> m.groupValues[1] + "=" + HOST }
        out = BEARER.replace(out) { m -> m.groupValues[1] + " " + SECRET }
        out = UUID_RE.replace(out, UUID)
        out = EMAIL_RE.replace(out, EMAIL)
        out = IPV6_RE.replace(out) { m ->
            val v = m.value
            when {
                v == "::1" -> v
                // A clock time (12:30:45) matches the shape but is
                // not an address: few groups, no "::", no hex letters.
                !v.contains("::") && v.count { it == ':' } < 4 &&
                    v.none { it in 'a'..'f' || it in 'A'..'F' } -> v
                else -> IP
            }
        }
        out = IPV4_RE.replace(out) { m ->
            // Loopback identifies nobody and keeps local-endpoint
            // lines ("exposing socks5 on 127.0.0.1:1819") readable.
            if (m.value == "127.0.0.1") m.value else IP
        }
        out = HOST_RE.replace(out) { m ->
            val host = m.value
            val tail = host.substringAfterLast('.').lowercase()
            when {
                CODE_PREFIXES.any { host.startsWith(it) } -> host
                tail in FILE_TAILS -> host
                else -> HOST
            }
        }
        out = LONG_TOKEN.replace(out) { m ->
            // A long token that is plain prose punctuation-free but
            // all lowercase letters is a word, not a credential.
            if (m.value.all { it in 'a'..'z' }) m.value else TOKEN
        }
        return out
    }

    fun redactLines(lines: List<String>): List<String> = lines.map(::redact)
}

/** Allowlisted app/device facts. No serial, IMEI or Android ID field exists. */
data class BugReportDevice(
    val manufacturer: String = "",
    val model: String = "",
    val androidRelease: String = "",
    val sdkInt: Int = 0,
)

/**
 * Allowlisted settings/profile summary. Counts and enums only: no
 * addresses, no package names, no profile name, no free-text args,
 * no DNS values (only how many resolvers are configured).
 */
data class BugReportSummary(
    val appVersionName: String = "",
    val appVersionCode: Int = 0,
    val connectionState: String = "",
    val trafficMode: String = "",
    val method: String = "",
    val exitCountry: String = "",
    val exitColo: String = "",
    val warp: String = "",
    val latencyMs: Long? = null,
    val splitMode: String = "",
    val splitPackageCount: Int = 0,
    val smartIranianBypass: Boolean = false,
    val routeDirectCount: Int = 0,
    val dnsServerCount: Int = 0,
    val socksPort: Int = 0,
    val socksBindAll: Boolean = false,
    val autoReconnect: Boolean = false,
    val ipLookup: Boolean = false,
    val redactLogsSetting: Boolean = false,
    val zeroTrace: Boolean = false,
    val language: String = "",
    val themeMode: String = "",
    val dailyDataLimitMode: String = "",
)

object BugReportBuilder {

    const val DEFAULT_MAX_LOG_LINES = 200
    const val MAX_REPORT_CHARS = 60_000

    /**
     * Build the report text. [redact] defaults ON and is independent
     * of the log-screen switch; [generatedAt] is caller-formatted so
     * the builder stays deterministic and testable.
     */
    fun build(
        summary: BugReportSummary,
        device: BugReportDevice,
        logLines: List<String> = emptyList(),
        crashReport: String? = null,
        redact: Boolean = true,
        generatedAt: String = "",
        maxLogLines: Int = DEFAULT_MAX_LOG_LINES,
    ): String {
        fun clean(text: String): String =
            if (redact) LogRedactor.redact(text) else text

        val text = buildString {
            appendLine("Aether bug report")
            if (generatedAt.isNotBlank()) appendLine("generated: $generatedAt")
            appendLine(
                if (redact) {
                    "redaction: ON (IPs, hosts, UUIDs, passwords, tokens, URLs and config links removed)"
                } else {
                    "redaction: OFF - this report may contain IPs, hosts and credentials; review before sending"
                },
            )
            appendLine()
            appendLine("[app]")
            appendLine("version: ${summary.appVersionName} (${summary.appVersionCode})")
            appendLine("connection: ${summary.connectionState}")
            appendLine("mode: ${summary.trafficMode}")
            appendLine("method: ${summary.method}")
            appendLine("exit country: ${summary.exitCountry.ifBlank { "unknown" }}")
            appendLine("exit colo: ${summary.exitColo.ifBlank { "unknown" }}")
            appendLine("warp: ${summary.warp.ifBlank { "unknown" }}")
            appendLine("latency ms: ${summary.latencyMs?.toString() ?: "unknown"}")
            appendLine()
            appendLine("[device]")
            appendLine("manufacturer: ${clean(device.manufacturer)}")
            appendLine("model: ${clean(device.model)}")
            appendLine("android: ${device.androidRelease} (sdk ${device.sdkInt})")
            appendLine()
            appendLine("[settings summary]")
            appendLine("split: ${summary.splitMode} (${summary.splitPackageCount} apps)")
            appendLine("smart iranian bypass: ${summary.smartIranianBypass}")
            appendLine("route-direct entries: ${summary.routeDirectCount}")
            appendLine("dns servers configured: ${summary.dnsServerCount}")
            appendLine("socks port: ${summary.socksPort} bind-all: ${summary.socksBindAll}")
            appendLine("auto reconnect: ${summary.autoReconnect}")
            appendLine("ip lookup: ${summary.ipLookup}")
            appendLine("redact logs setting: ${summary.redactLogsSetting}")
            appendLine("zero trace: ${summary.zeroTrace}")
            appendLine("language: ${summary.language}")
            appendLine("theme: ${summary.themeMode}")
            appendLine("daily data limit: ${summary.dailyDataLimitMode}")

            crashReport?.takeIf { it.isNotBlank() }?.let { crash ->
                appendLine()
                appendLine("[crash report]")
                appendLine(clean(crash.trimEnd()))
            }

            val tail = logLines.takeLast(maxLogLines.coerceAtLeast(0))
            appendLine()
            appendLine("[core log, last ${tail.size} lines]")
            if (tail.isEmpty()) {
                appendLine("(empty)")
            } else {
                tail.forEach { appendLine(clean(it)) }
            }
        }
        return if (text.length <= MAX_REPORT_CHARS) {
            text
        } else {
            text.take(MAX_REPORT_CHARS) + "\n[truncated]\n"
        }
    }
}
