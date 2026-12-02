package com.edgemesh.app.core.platform

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

class AndroidLocalFileStorage(
    private val baseDir: File,
) : LocalFileStorage {

    constructor(context: Context) : this(File(context.filesDir, "edgemesh"))

    private val cropsDir: File
        get() = File(baseDir, "crops")

    override suspend fun saveCropBytes(fileName: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val safeName = File(fileName).name.ifBlank { "crop_${System.currentTimeMillis()}.jpg" }
            if (!cropsDir.exists()) {
                cropsDir.mkdirs()
            }
            val targetFile = File(cropsDir, safeName)
            val tempFile = File(cropsDir, ".$safeName.tmp")
            FileOutputStream(tempFile).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            try {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Exception) {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
            targetFile.absolutePath
        }

    override suspend fun readBytes(path: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val file = resolvePath(path)
            if (!file.exists() || !file.isFile) return@withContext null
            file.readBytes()
        }

    override suspend fun deleteFile(path: String): Boolean =
        withContext(Dispatchers.IO) {
            val file = resolvePath(path)
            if (!file.exists()) return@withContext false
            file.delete()
        }

    override suspend fun computeSha256Hex(path: String): String =
        withContext(Dispatchers.IO) {
            val file = resolvePath(path)
            require(file.exists() && file.isFile) {
                "File does not exist for SHA-256 computation: ${file.absolutePath}"
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString(separator = "") { byte ->
                val unsigned = byte.toInt() and 0xFF
                unsigned.toString(16).padStart(2, '0')
            }
        }

    override suspend fun enforceLruCapBytes(directory: String, maxBytes: Long): Int =
        withContext(Dispatchers.IO) {
            val dir = resolvePath(directory)
            if (!dir.exists() || !dir.isDirectory) return@withContext 0

            val files = dir.walkTopDown()
                .filter { it.isFile && !it.name.endsWith(".tmp") }
                .toList()

            var totalBytes = files.sumOf { it.length() }
            if (totalBytes <= maxBytes) return@withContext 0

            val sortedOldestFirst = files.sortedWith(
                compareBy<File> { it.lastModified() }.thenBy { it.name },
            )

            var evicted = 0
            for (candidate in sortedOldestFirst) {
                if (totalBytes <= maxBytes) break
                val fileSize = candidate.length()
                if (candidate.delete()) {
                    totalBytes -= fileSize
                    evicted += 1
                }
            }
            evicted
        }

    private fun resolvePath(path: String): File {
        val raw = File(path)
        return if (raw.isAbsolute) raw else File(baseDir, path)
    }
}

actual fun createPlatformFileStorage(): LocalFileStorage =
    AndroidLocalFileStorage(AndroidContextHolder.requireAppContext())
