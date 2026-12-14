package com.quickbooking.app.data.model

import androidx.compose.runtime.Immutable
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.Locale
import kotlin.random.Random

/** Live state of a booking slot, mirrored cross-process for the floating tab bar. */
enum class SlotStatus { IDLE, RUNNING, CAPTCHA, PAYING, BOOKED }

object SlotProcess {
    fun slotForProcessName(processName: String?): Int? {
        val suffix = processName.orEmpty().substringAfterLast(':', "")
        if (!suffix.startsWith("slot")) return null
        return suffix.removePrefix("slot").toIntOrNull()?.takeIf { it in 1..4 }
    }

    fun suffixForSlot(slot: Int): String = "slot_$slot"

    fun suffixForProcessName(processName: String?): String? =
        slotForProcessName(processName)?.let { suffixForSlot(it) }
}

@Immutable
data class ProxyConfig(
    val scheme: String = "HTTPS",
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = ""
) {
    fun normalizedScheme(): String = scheme.trim().uppercase(Locale.ROOT)

    fun isConfigured(): Boolean = host.isNotBlank() && port in 1..65535

    /** Returns a user-facing error, or null when the config is usable. Blank host = direct. */
    fun validate(): String? {
        if (host.isBlank()) {
            return if (port != 0) "Proxy host is required when a port is set" else null
        }
        val h = host.trim()
        // A bare IPv6 literal (stored without brackets, e.g. "2001:db8::1")
        // legitimately contains colons; a single-colon "host:port" or any
        // other colon-bearing host is still rejected.
        if (h.contains("://") || h.contains('/') || h.contains(' ') ||
            (h.contains(":") && !isIpv6Literal(h))
        ) {
            return "Enter proxy host only (no scheme, path or port)"
        }
        if (port !in 1..65535) return "Proxy port must be 1–65535"
        if (normalizedScheme() !in setOf("HTTP", "HTTPS", "SOCKS5")) {
            return "Proxy scheme must be HTTP, HTTPS or SOCKS5"
        }
        return null
    }

    fun toJavaProxy(): Proxy? {
        if (!isConfigured()) return null
        val type = if (normalizedScheme() == "SOCKS5") Proxy.Type.SOCKS else Proxy.Type.HTTP
        // Hosts are stored bracketless; strip brackets defensively so a
        // manually-entered "[2001:db8::1]" host still resolves.
        val bareHost = host.trim().removePrefix("[").removeSuffix("]")
        return Proxy(type, InetSocketAddress(bareHost, port))
    }

    fun describe(): String {
        if (!isConfigured()) return "Direct"
        val h = host.trim().removePrefix("[").removeSuffix("]")
        val shownHost = if (h.contains(":")) "[$h]" else h
        return "${normalizedScheme()} $shownHost:$port"
    }

    companion object {
        /**
         * Parses "host:port" text field input; returns null when unparsable.
         * Bracketed IPv6 ("[2001:db8::1]:8080") is accepted and the host is
         * stored WITHOUT brackets; unbracketed IPv6 also works because the
         * port is taken after the last colon. Ports outside 1..65535 are
         * rejected.
         */
        fun parseHostPort(raw: String?): Pair<String, Int>? {
            val text = raw.orEmpty().trim()
            if (text.startsWith("[")) {
                val closeIdx = text.indexOf(']')
                if (closeIdx <= 1) return null
                val host = text.substring(1, closeIdx).trim()
                val rest = text.substring(closeIdx + 1).trim()
                if (!rest.startsWith(":")) return null
                val port = rest.substring(1).trim().toIntOrNull() ?: return null
                if (host.isBlank() || port !in 1..65535) return null
                return host to port
            }
            val idx = text.lastIndexOf(':')
            if (idx <= 0 || idx == text.lastIndex) return null
            val host = text.substring(0, idx).trim()
            val port = text.substring(idx + 1).trim().toIntOrNull() ?: return null
            if (host.isBlank() || port !in 1..65535) return null
            return host to port
        }

        /**
         * True when [host] (brackets optional) is a bare IPv6 literal: at
         * least two colons and only hex digits, colons and dots (embedded
         * IPv4). A single colon ("host:8080") is never IPv6 and stays
         * rejected by [validate].
         */
        private fun isIpv6Literal(host: String): Boolean {
            val h = host.trim().removePrefix("[").removeSuffix("]")
            if (h.count { it == ':' } < 2) return false
            return h.all { it == ':' || it == '.' || it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
        }
    }
}

@Immutable
data class DeviceProfile(
    val seed: Long = 0L,
    val model: String = "",
    val androidVersion: String = "14",
    val chromeVersion: String = "126",
    val userAgent: String = "",
    val screenWidth: Int = 412,
    val screenHeight: Int = 915,
    val availWidth: Int = 412,
    val availHeight: Int = 887,
    val devicePixelRatio: Double = 2.625,
    val hardwareConcurrency: Int = 8,
    val deviceMemoryGb: Int = 8,
    val maxTouchPoints: Int = 5,
    val gpuVendor: String = "Qualcomm",
    val gpuRenderer: String = "Adreno (TM) 750",
    val canvasSeed: Int = 0
)

object DeviceProfileGenerator {

    private data class Spec(
        val model: String,
        val androidVersion: String,
        val width: Int,
        val height: Int,
        val dpr: Double,
        val concurrency: Int,
        val memoryGb: Int,
        val gpuVendor: String,
        val gpuRenderer: String
    )

    private val SPECS = listOf(
        Spec("Pixel 8", "14", 412, 915, 2.625, 8, 8, "ARM", "Mali-G715 MC10"),
        Spec("Pixel 7a", "14", 412, 915, 2.625, 8, 8, "ARM", "Mali-G710 MC10"),
        Spec("SM-S921B", "14", 360, 780, 3.0, 8, 8, "Qualcomm", "Adreno (TM) 750"),
        Spec("SM-A546E", "14", 360, 800, 2.75, 8, 6, "ARM", "Mali-G68"),
        Spec("OnePlus 12", "14", 412, 915, 2.625, 8, 8, "Qualcomm", "Adreno (TM) 750"),
        Spec("Xiaomi 14", "14", 393, 873, 2.75, 8, 8, "Qualcomm", "Adreno (TM) 750"),
        Spec("Pixel 8 Pro", "14", 412, 892, 2.625, 8, 8, "ARM", "Mali-G715 MC10"),
        Spec("SM-S928B", "14", 412, 915, 3.0, 8, 8, "Qualcomm", "Adreno (TM) 750")
    )

    private val CHROME_VERSIONS = listOf("124", "125", "126", "127")

    fun randomSeed(): Long = Random(System.nanoTime() xor System.currentTimeMillis()).nextLong()

    fun generate(seed: Long): DeviceProfile {
        val rnd = Random(seed)
        val spec = SPECS[rnd.nextInt(SPECS.size)]
        val chrome = CHROME_VERSIONS[rnd.nextInt(CHROME_VERSIONS.size)]
        val canvasSeed = rnd.nextInt()
        val ua = "Mozilla/5.0 (Linux; Android ${spec.androidVersion}; ${spec.model}) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome.0.0.0 Mobile Safari/537.36"
        return DeviceProfile(
            seed = seed,
            model = spec.model,
            androidVersion = spec.androidVersion,
            chromeVersion = chrome,
            userAgent = ua,
            screenWidth = spec.width,
            screenHeight = spec.height,
            availWidth = spec.width,
            availHeight = (spec.height - 28).coerceAtLeast(spec.height / 2),
            devicePixelRatio = spec.dpr,
            hardwareConcurrency = spec.concurrency,
            deviceMemoryGb = spec.memoryGb,
            maxTouchPoints = 5,
            gpuVendor = spec.gpuVendor,
            gpuRenderer = spec.gpuRenderer,
            canvasSeed = canvasSeed
        )
    }
}

@Immutable
data class SlotConfig(
    val slot: Int = 1,
    val formId: String = "",
    val formName: String = "",
    val tag: String = "",
    val proxy: ProxyConfig = ProxyConfig(),
    val deviceSeed: Long = 0L,
    val pendingDeviceReset: Boolean = false,
    /** JS fingerprint prototype overrides — OFF by default (Akamai _abck
     *  detects canvas/WebGL/navigator tampering); opt-in per slot only. */
    val experimentalFingerprint: Boolean = false
) {
    fun displayTag(fallback: String = ""): String =
        tag.trim().ifBlank { formName.trim() }.ifBlank { fallback }
}
