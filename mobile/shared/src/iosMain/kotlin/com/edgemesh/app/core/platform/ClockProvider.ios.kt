package com.edgemesh.app.core.platform

import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

private object IosClockProvider : ClockProvider {
    override fun nowEpochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
}

actual fun createPlatformClock(): ClockProvider = IosClockProvider
