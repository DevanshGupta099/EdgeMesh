package com.edgemesh.app.data.local.db

import androidx.room.Room
import com.edgemesh.app.core.platform.AndroidContextHolder

actual fun createEdgeMeshDatabase(): EdgeMeshDatabase {
    val appContext = AndroidContextHolder.requireAppContext()
    val dbFile = appContext.getDatabasePath("edgemesh.db")
    val builder = Room.databaseBuilder<EdgeMeshDatabase>(
        context = appContext,
        name = dbFile.absolutePath,
    )
    return buildEdgeMeshDatabase(builder)
}
