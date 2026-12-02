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
    private val assetBytesReader: ((String) -> ByteArray?)? = null,
) : LocalFileStorage {

    constructor(context: Context) : this(
        baseDir = File(context.filesDir, "edgemesh"),
        assetBytesReader = { assetName ->
            runCatching {
                context.assets.open(assetName).use { it.readBytes() }
            }.getOrNull()
        },
    )

    private val cropsDir: File
        get() = File(baseDir, "crops")

    private val modelsDir: File
        get() = File(baseDir, "models")

    private val tempModelsDir: File
        get() = File(modelsDir, "tmp")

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
            moveAtomically(tempFile, targetFile)
            targetFile.absolutePath
        }

    override suspend fun saveTempModelBytes(fileName: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val safeName = File(fileName).name.ifBlank { "model_${System.currentTimeMillis()}.tmp" }
            if (!tempModelsDir.exists()) {
                tempModelsDir.mkdirs()
            }
            val tempFile = File(tempModelsDir, safeName)
            FileOutputStream(tempFile).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            tempFile.absolutePath
        }

    override suspend fun promoteTempModelAtomically(
        tempPath: String,
        finalFileName: String,
    ): String = withContext(Dispatchers.IO) {
        val tempFile = resolvePath(tempPath)
        require(tempFile.exists() && tempFile.isFile) {
            "Temp model file missing for atomic promotion: ${tempFile.absolutePath}"
        }
        val safeName = File(finalFileName).name.ifBlank { "model_${System.currentTimeMillis()}.tflite" }
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }
        val targetFile = File(modelsDir, safeName)
        moveAtomically(tempFile, targetFile)
        targetFile.absolutePath
    }

    override suspend fun readAssetBytes(assetUri: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val normalized = assetUri.removePrefix("asset://").trimStart('/')
            assetBytesReader?.invoke(normalized)
        }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Exception) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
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

    override suspend fun enforceLruCapBytes(
        directory: String,
        maxBytes: Long,
        protectedPaths: Set<String>,
    ): Int =
        withContext(Dispatchers.IO) {
            val dir = resolvePath(directory)
            if (!dir.exists() || !dir.isDirectory) return@withContext 0

            val normalizedProtected = protectedPaths
                .asSequence()
                .filter { it.isNotBlank() }
                .map { resolvePath(it).absolutePath }
                .toSet()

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
                if (candidate.absolutePath in normalizedProtected) continue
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
