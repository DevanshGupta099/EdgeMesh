package com.edgemesh.app.data.local.db

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

@Database(
    entities = [
        InspectionEntity::class,
        SyncOutboxEntity::class,
        ModelManifestEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@ConstructedBy(EdgeMeshDatabaseConstructor::class)
abstract class EdgeMeshDatabase : RoomDatabase() {
    abstract fun inspectionDao(): InspectionDao
}

@Suppress("KotlinNoActualForExpect")
expect object EdgeMeshDatabaseConstructor : RoomDatabaseConstructor<EdgeMeshDatabase> {
    override fun initialize(): EdgeMeshDatabase
}

fun buildEdgeMeshDatabase(
    builder: RoomDatabase.Builder<EdgeMeshDatabase>,
): EdgeMeshDatabase = builder
    .setDriver(BundledSQLiteDriver())
    .setQueryCoroutineContext(Dispatchers.IO)
    .build()
