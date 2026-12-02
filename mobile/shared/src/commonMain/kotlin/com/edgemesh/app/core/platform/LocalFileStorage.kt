package com.edgemesh.app.core.platform

interface LocalFileStorage {
    suspend fun saveCropBytes(fileName: String, bytes: ByteArray): String

    suspend fun saveTempModelBytes(fileName: String, bytes: ByteArray): String

    suspend fun promoteTempModelAtomically(tempPath: String, finalFileName: String): String

    suspend fun readAssetBytes(assetUri: String): ByteArray? = null

    suspend fun readBytes(path: String): ByteArray?

    suspend fun deleteFile(path: String): Boolean

    suspend fun computeSha256Hex(path: String): String

    suspend fun enforceLruCapBytes(
        directory: String,
        maxBytes: Long = DEFAULT_LRU_CACHE_CAP_BYTES,
        protectedPaths: Set<String> = emptySet(),
    ): Int

    companion object {
        const val DEFAULT_LRU_CACHE_CAP_BYTES: Long = 200L * 1024L * 1024L
    }
}

expect fun createPlatformFileStorage(): LocalFileStorage
