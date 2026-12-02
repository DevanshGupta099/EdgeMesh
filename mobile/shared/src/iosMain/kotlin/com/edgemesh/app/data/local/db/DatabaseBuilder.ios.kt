package com.edgemesh.app.data.local.db

import androidx.room.Room
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
actual fun createEdgeMeshDatabase(): EdgeMeshDatabase {
    val documentDirectory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    val dbFilePath = requireNotNull(documentDirectory?.path) + "/edgemesh.db"
    val builder = Room.databaseBuilder<EdgeMeshDatabase>(
        name = dbFilePath,
    )
    return buildEdgeMeshDatabase(builder)
}
