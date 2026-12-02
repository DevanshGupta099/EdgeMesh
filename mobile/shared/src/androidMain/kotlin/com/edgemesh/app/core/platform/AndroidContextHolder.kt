package com.edgemesh.app.core.platform

import android.content.Context

object AndroidContextHolder {
    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    fun requireAppContext(): Context =
        requireNotNull(appContext) {
            "AndroidContextHolder.init(context) must be called before accessing Android platform services."
        }
}

fun initEdgeMeshAndroid(context: Context) {
    AndroidContextHolder.init(context)
}
