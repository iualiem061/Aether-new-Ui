package com.aethergui.app.core

/** IPv4 routes for the TUN. Off: everything. On: complement of private LAN ranges. */
object LanBypass {
    private val privateRanges = listOf(
        0x0A000000L to 8, 0xAC100000L to 12, 0xC0A80000L to 16, 0xA9FE0000L to 16,
    )
    fun routes(allowLan: Boolean): List<Pair<String, Int>> {
        if (!allowLan) return listOf("0.0.0.0" to 0)
        val out = mutableListOf<Pair<Long, Int>>()
        fun split(addr: Long, prefix: Int) {
            val end = addr + (1L shl (32 - prefix))
            val hit = privateRanges.firstOrNull { (a, p) ->
                val e = a + (1L shl (32 - p)); addr < e && a < end
            }
            if (hit == null) { out += addr to prefix; return }
            val (a, p) = hit; val e = a + (1L shl (32 - p))
            if (addr >= a && end <= e) return
            val half = 1L shl (31 - prefix)
            split(addr, prefix + 1); split(addr + half, prefix + 1)
        }
        split(0L, 0)
        return out.map { (a, p) -> "${a shr 24}.${(a shr 16) and 255}.${(a shr 8) and 255}.${a and 255}" to p }
    }
}
