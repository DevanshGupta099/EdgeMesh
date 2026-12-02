package com.edgemesh.app.core.designsystem

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

fun formatFixed(value: Float, decimals: Int = 2): String =
    formatFixed(value.toDouble(), decimals)

fun formatFixed(value: Double, decimals: Int = 1): String {
    if (decimals <= 0) return value.roundToLong().toString()
    val factor = 10.0.pow(decimals)
    val scaled = (value * factor).roundToLong()
    val sign = if (scaled < 0) "-" else ""
    val absScaled = abs(scaled)
    val factorLong = factor.roundToLong()
    val integerPart = absScaled / factorLong
    val fractionalPart = (absScaled % factorLong).toString().padStart(decimals, '0')
    return "$sign$integerPart.$fractionalPart"
}

fun formatFileSizeMb(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return "${formatFixed(mb, 1)} MB"
}

fun formatFileSizeKb(bytes: Long): String {
    val kb = bytes.toDouble() / 1024.0
    return "${formatFixed(kb, 1)} KB"
}

fun formatUtcTimestamp(epochMs: Long): String {
    val totalSeconds = floorDivLong(epochMs, 1000L)
    val daysSinceEpoch = floorDivLong(totalSeconds, 86_400L)
    val secondsOfDay = totalSeconds - daysSinceEpoch * 86_400L
    val (year, month, day) = civilFromDays(daysSinceEpoch)
    val hours = (secondsOfDay / 3600L).toString().padStart(2, '0')
    val minutes = ((secondsOfDay % 3600L) / 60L).toString().padStart(2, '0')
    val seconds = (secondsOfDay % 60L).toString().padStart(2, '0')
    val yyyy = year.toString().padStart(4, '0')
    val mm = month.toString().padStart(2, '0')
    val dd = day.toString().padStart(2, '0')
    return "$yyyy-$mm-$dd $hours:$minutes:$seconds UTC"
}

private fun floorDivLong(a: Long, b: Long): Long {
    var q = a / b
    if ((a xor b) < 0L && q * b != a) {
        q -= 1L
    }
    return q
}

// Howard Hinnant's civil-from-days algorithm (Gregorian UTC calendar, pure multiplatform Kotlin).
private fun civilFromDays(daysSinceUnixEpoch: Long): Triple<Int, Int, Int> {
    val z = daysSinceUnixEpoch + 719_468L
    val era = (if (z >= 0L) z else z - 146_096L) / 146_097L
    val doe = z - era * 146_097L
    val yoe = (doe - doe / 1460L + doe / 36_524L - doe / 146_096L) / 365L
    val y = yoe + era * 400L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = (doy - (153L * mp + 2L) / 5L + 1L).toInt()
    val m = (mp + if (mp < 10L) 3L else -9L).toInt()
    val year = (y + if (m <= 2) 1L else 0L).toInt()
    return Triple(year, m, d)
}

fun formatUtcHhMm(epochMs: Long): String {
    val totalSeconds = epochMs / 1000L
    val secondsOfDay = ((totalSeconds % 86_400L) + 86_400L) % 86_400L
    val hours = (secondsOfDay / 3600L).toString().padStart(2, '0')
    val minutes = ((secondsOfDay % 3600L) / 60L).toString().padStart(2, '0')
    return "$hours:$minutes UTC"
}
