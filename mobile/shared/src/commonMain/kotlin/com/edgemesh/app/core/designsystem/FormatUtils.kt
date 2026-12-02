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
    val totalSeconds = epochMs / 1000L
    val secondsOfDay = ((totalSeconds % 86_400L) + 86_400L) % 86_400L
    val hours = (secondsOfDay / 3600L).toString().padStart(2, '0')
    val minutes = ((secondsOfDay % 3600L) / 60L).toString().padStart(2, '0')
    val seconds = (secondsOfDay % 60L).toString().padStart(2, '0')
    return "$hours:$minutes:$seconds UTC"
}

fun formatUtcHhMm(epochMs: Long): String {
    val totalSeconds = epochMs / 1000L
    val secondsOfDay = ((totalSeconds % 86_400L) + 86_400L) % 86_400L
    val hours = (secondsOfDay / 3600L).toString().padStart(2, '0')
    val minutes = ((secondsOfDay % 3600L) / 60L).toString().padStart(2, '0')
    return "$hours:$minutes UTC"
}
