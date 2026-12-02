package com.edgemesh.app.data.local.db

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

@Database(
    entities = [
        InspectionEntity::class,
        SyncOutboxEntity::class,
        ModelManifestEntity::class,
    ],
    version = 3,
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

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        sqliteExec(
            connection = connection,
            sql = "ALTER TABLE model_manifests ADD COLUMN previousLocalFilePath TEXT",
        )
    }
}

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        sqliteExec(
            connection = connection,
            sql = "ALTER TABLE model_manifests ADD COLUMN previousManifestJson TEXT",
        )
    }
}

fun buildEdgeMeshDatabase(
    builder: RoomDatabase.Builder<EdgeMeshDatabase>,
): EdgeMeshDatabase = builder
    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
    .setDriver(BundledSQLiteDriver())
    .setQueryCoroutineContext(Dispatchers.IO)
    .build()
