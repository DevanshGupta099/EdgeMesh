package com.edgemesh.app.core.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.posix.memcpy
import platform.posix.rename

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosLocalFileStorage : LocalFileStorage {

    private val fileManager = NSFileManager.defaultManager

    private val baseDirPath: String by lazy {
        val docs = fileManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        val root = requireNotNull(docs?.path) + "/edgemesh"
        fileManager.createDirectoryAtPath(
            path = root,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        root
    }

    override suspend fun saveCropBytes(fileName: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val cropsDir = "$baseDirPath/crops"
            fileManager.createDirectoryAtPath(
                path = cropsDir,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
            val safeName = fileName.substringAfterLast('/').ifBlank { "crop.jpg" }
            val targetPath = "$cropsDir/$safeName"
            writeBytesToPath(targetPath, bytes)
            targetPath
        }

    override suspend fun saveTempModelBytes(fileName: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val tempDir = "$baseDirPath/models/tmp"
            fileManager.createDirectoryAtPath(
                path = tempDir,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
            val safeName = fileName.substringAfterLast('/').ifBlank { "model.tmp" }
            val tempPath = "$tempDir/$safeName"
            writeBytesToPath(tempPath, bytes)
            tempPath
        }

    override suspend fun promoteTempModelAtomically(
        tempPath: String,
        finalFileName: String,
    ): String = withContext(Dispatchers.IO) {
        val resolvedTemp = resolvePath(tempPath)
        require(fileManager.fileExistsAtPath(resolvedTemp)) {
            "Temp model file missing for atomic promotion: $resolvedTemp"
        }
        val modelsDir = "$baseDirPath/models"
        fileManager.createDirectoryAtPath(
            path = modelsDir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        val safeName = finalFileName.substringAfterLast('/').ifBlank { "model.tflite" }
        val targetPath = "$modelsDir/$safeName"
        // POSIX rename() atomically replaces an existing file on the same filesystem without a gap.
        if (rename(resolvedTemp, targetPath) != 0) {
            if (fileManager.fileExistsAtPath(targetPath)) {
                fileManager.removeItemAtPath(targetPath, error = null)
            }
            val moved = fileManager.moveItemAtPath(
                srcPath = resolvedTemp,
                toPath = targetPath,
                error = null,
            )
            check(moved) { "Failed to move staged OTA model from $resolvedTemp to $targetPath" }
        }
        targetPath
    }

    private fun writeBytesToPath(targetPath: String, bytes: ByteArray) {
        val nsData = if (bytes.isEmpty()) {
            NSData()
        } else {
            bytes.usePinned { pinned ->
                NSData.create(
                    bytes = pinned.addressOf(0),
                    length = bytes.size.toULong(),
                )
            }
        }
        nsData.writeToFile(targetPath, atomically = true)
    }

    override suspend fun readBytes(path: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val resolved = resolvePath(path)
            if (!fileManager.fileExistsAtPath(resolved)) return@withContext null
            val data = NSData.dataWithContentsOfFile(resolved) ?: return@withContext null
            val size = data.length.toInt()
            if (size == 0) return@withContext ByteArray(0)
            ByteArray(size).apply {
                usePinned { pinned ->
                    memcpy(pinned.addressOf(0), data.bytes, data.length)
                }
            }
        }

    override suspend fun deleteFile(path: String): Boolean =
        withContext(Dispatchers.IO) {
            val resolved = resolvePath(path)
            if (!fileManager.fileExistsAtPath(resolved)) return@withContext false
            fileManager.removeItemAtPath(resolved, error = null)
        }

    override suspend fun computeSha256Hex(path: String): String =
        withContext(Dispatchers.IO) {
            val bytes = readBytes(path)
                ?: throw IllegalArgumentException("File does not exist for SHA-256: $path")
            val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
            digest.usePinned { digestPinned ->
                if (bytes.isEmpty()) {
                    CC_SHA256(null, 0u, digestPinned.addressOf(0))
                } else {
                    bytes.usePinned { inputPinned ->
                        CC_SHA256(
                            inputPinned.addressOf(0),
                            bytes.size.toUInt(),
                            digestPinned.addressOf(0),
                        )
                    }
                }
            }
            digest.joinToString(separator = "") { byte ->
                byte.toInt().toString(16).padStart(2, '0')
            }
        }

    override suspend fun enforceLruCapBytes(
        directory: String,
        maxBytes: Long,
        protectedPaths: Set<String>,
    ): Int =
        withContext(Dispatchers.IO) {
            val dir = resolvePath(directory)
            val entries = fileManager.contentsOfDirectoryAtPath(dir, error = null)
                ?.filterIsInstance<String>()
                ?: return@withContext 0

            val normalizedProtected = protectedPaths
                .asSequence()
                .filter { it.isNotBlank() }
                .map { resolvePath(it) }
                .toSet()

            data class FileMeta(val path: String, val size: Long, val modifiedSec: Double)

            val metas = entries
                .filterNot { it.endsWith(".tmp") }
                .mapNotNull { name ->
                    val fullPath = "$dir/$name"
                    val attrs = fileManager.attributesOfItemAtPath(fullPath, error = null) ?: return@mapNotNull null
                    val size = (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
                    val modified = (attrs[NSFileModificationDate] as? NSDate)?.timeIntervalSince1970 ?: 0.0
                    FileMeta(fullPath, size, modified)
                }

            var totalBytes = metas.sumOf { it.size }
            if (totalBytes <= maxBytes) return@withContext 0

            var evicted = 0
            for (candidate in metas.sortedBy { it.modifiedSec }) {
                if (totalBytes <= maxBytes) break
                if (candidate.path in normalizedProtected) continue
                if (fileManager.removeItemAtPath(candidate.path, error = null)) {
                    totalBytes -= candidate.size
                    evicted += 1
                }
            }
            evicted
        }

    private fun resolvePath(path: String): String =
        if (path.startsWith("/")) path else "$baseDirPath/$path"
}

actual fun createPlatformFileStorage(): LocalFileStorage = IosLocalFileStorage()
