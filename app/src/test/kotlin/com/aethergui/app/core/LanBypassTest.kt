package com.aethergui.app.core
import org.junit.Assert.*
import org.junit.Test
class LanBypassTest {
    private fun ip(s: String) = s.split('.').fold(0L) { a, b -> (a shl 8) + b.toLong() }
    private fun covered(routes: List<Pair<String, Int>>, addr: String): Boolean {
        val v = ip(addr); return routes.any { (a, p) -> val s = ip(a); v >= s && v < s + (1L shl (32 - p)) }
    }
    @Test fun offIsEverything() { assertEquals(listOf("0.0.0.0" to 0), LanBypass.routes(false)) }
    @Test fun onExcludesPrivateKeepsPublic() {
        val r = LanBypass.routes(true)
        listOf("10.0.0.1","172.16.0.1","172.31.255.1","192.168.1.1","169.254.1.1").forEach { assertFalse(it, covered(r, it)) }
        listOf("1.1.1.1","8.8.8.8","172.32.0.1","192.169.0.1","203.0.113.1").forEach { assertTrue(it, covered(r, it)) }
        val total = r.sumOf { 1L shl (32 - it.second) }
        assertEquals((1L shl 32) - (1L shl 24) - (1L shl 20) - (1L shl 16) - (1L shl 16), total)
    }
}
