package com.edgemesh.app.core.platform

interface LocalFileStorage {
    suspend fun saveCropBytes(fileName: String, bytes: ByteArray): String

    suspend fun readBytes(path: String): ByteArray?

    suspend fun deleteFile(path: String): Boolean

    suspend fun computeSha256Hex(path: String): String

    suspend fun enforceLruCapBytes(directory: String, maxBytes: Long): Int
}
