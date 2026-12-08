package app.financialgps.sync

internal data class HlcStamp(val physical: Long, val counter: Int, val device: String) {
    fun encode() = "${physical.toString().padStart(16, '0')}:${counter.toString().padStart(6, '0')}:$device"

    companion object {
        private val format = Regex("""([0-9]{16}):([0-9]{6}):([A-Za-z0-9_-]{1,64})""")
        fun parse(value: String): HlcStamp {
            val parts = requireNotNull(format.matchEntire(value)) { "Invalid sync clock" }.groupValues
            return HlcStamp(parts[1].toLong(), parts[2].toInt(), parts[3])
        }
    }
}

internal class HybridLogicalClock(private val deviceId: String, persisted: String = "") {
    private var last = if (persisted.isEmpty()) HlcStamp(0, -1, deviceId) else HlcStamp.parse(persisted)

    fun tick(nowMs: Long): String = advance(null, nowMs)
    fun update(remoteHlc: String, nowMs: Long): String = advance(HlcStamp.parse(remoteHlc), nowMs)

    private fun advance(remote: HlcStamp?, nowMs: Long): String {
        var physical = maxOf(last.physical, remote?.physical ?: 0, nowMs)
        var counter = maxOf(last.counter.takeIf { last.physical == physical } ?: -1,
            remote?.counter?.takeIf { remote.physical == physical } ?: -1) + 1
        if (counter > 999_999) {
            physical++
            counter = 0
        }
        require(physical in 0..9_999_999_999_999_999L) { "Sync clock exceeds its supported range" }
        last = HlcStamp(physical, counter, deviceId)
        return last.encode()
    }
}
