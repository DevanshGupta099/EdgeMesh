package com.edgemesh.app.domain.router

import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.createPlatformClock
import kotlin.random.Random

class UuidV7Generator(
    private val clock: ClockProvider = createPlatformClock(),
    private val random: Random = Random.Default,
) {
    fun generate(): String {
        val epochMillis = clock.nowEpochMillis()
        require(epochMillis >= 0L) { "Epoch milliseconds must be non-negative, was $epochMillis" }

        val timestamp48 = epochMillis and 0xFFFF_FFFF_FFFFL
        val randA = random.nextInt(0x1000).toLong()
        val randB = random.nextLong() and 0x3FFF_FFFF_FFFF_FFFFL

        // RFC 9562 UUIDv7: 48-bit unix_ts_ms | 4-bit version (7) | 12-bit rand_a
        val msb = (timestamp48 shl 16) or (0x7L shl 12) or randA
        // RFC 9562 variant: 2-bit variant (10b) | 62-bit rand_b
        val lsb = (0x2L shl 62) or randB

        return formatUuid(msb, lsb)
    }

    private fun formatUuid(msb: Long, lsb: Long): String = buildString(36) {
        appendHex(this, (msb ushr 32) and 0xFFFF_FFFFL, 8)
        append('-')
        appendHex(this, (msb ushr 16) and 0xFFFFL, 4)
        append('-')
        appendHex(this, msb and 0xFFFFL, 4)
        append('-')
        appendHex(this, (lsb ushr 48) and 0xFFFFL, 4)
        append('-')
        appendHex(this, lsb and 0xFFFF_FFFF_FFFFL, 12)
    }

    private companion object {
        private const val HEX_DIGITS = "0123456789abcdef"

        fun appendHex(sb: StringBuilder, value: Long, digits: Int) {
            for (shift in (digits - 1) * 4 downTo 0 step 4) {
                sb.append(HEX_DIGITS[((value ushr shift) and 0xFL).toInt()])
            }
        }
    }
}
