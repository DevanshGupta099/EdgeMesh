package com.edgemesh.app.core.platform

interface ClockProvider {
    fun nowEpochMillis(): Long
}

expect fun createPlatformClock(): ClockProvider
