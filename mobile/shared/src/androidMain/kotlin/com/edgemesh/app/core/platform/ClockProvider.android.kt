package com.edgemesh.app.core.platform

private object AndroidClockProvider : ClockProvider {
    override fun nowEpochMillis(): Long = System.currentTimeMillis()
}

actual fun createPlatformClock(): ClockProvider = AndroidClockProvider
