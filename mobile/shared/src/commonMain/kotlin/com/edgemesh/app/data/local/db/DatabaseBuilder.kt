package com.edgemesh.app.data.local.db

import androidx.sqlite.SQLiteConnection

expect fun createEdgeMeshDatabase(): EdgeMeshDatabase

expect fun sqliteExec(connection: SQLiteConnection, sql: String)
