package com.edgemesh.app

import android.app.Application
import com.edgemesh.app.core.platform.initEdgeMeshAndroid

class EdgeMeshApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initEdgeMeshAndroid(this)
    }
}
