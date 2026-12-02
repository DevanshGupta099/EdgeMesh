package com.edgemesh.app.core.platform

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AndroidLocalFileStorageTest {

    private lateinit var tempDir: File
    private lateinit var storage: AndroidLocalFileStorage

    @BeforeTest
    fun setUp() {
        tempDir = Files.createTempDirectory("edgemesh-storage-test").toFile()
        storage = AndroidLocalFileStorage(baseDir = tempDir)
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun computeSha256HexMatchesStandardNistTestVectorForAbc() = runBlocking {
        val path = storage.saveCropBytes("nist_abc.bin", "abc".encodeToByteArray())
        val digest = storage.computeSha256Hex(path)
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            digest,
        )
    }

    @Test
    fun saveReadAndDeleteCropBytesWorkAtomically() = runBlocking {
        val payload = byteArrayOf(0x01, 0x2A, 0x7F, 0x44, 0x55)
        val savedPath = storage.saveCropBytes("roi_001.jpg", payload)

        assertTrue(File(savedPath).exists())
        assertContentEquals(payload, storage.readBytes(savedPath))
        assertTrue(storage.deleteFile(savedPath))
        assertNull(storage.readBytes(savedPath))
    }

    @Test
    fun enforceLruCapBytesEvictsOldestFilesFirstAndKeepsNewest() = runBlocking {
        val oldestPath = storage.saveCropBytes("crop_oldest.jpg", ByteArray(60) { 1 })
        val middlePath = storage.saveCropBytes("crop_middle.jpg", ByteArray(60) { 2 })
        val newestPath = storage.saveCropBytes("crop_newest.jpg", ByteArray(60) { 3 })

        assertTrue(File(oldestPath).setLastModified(1_000_000L))
        assertTrue(File(middlePath).setLastModified(2_000_000L))
        assertTrue(File(newestPath).setLastModified(3_000_000L))

        val evictedCount = storage.enforceLruCapBytes(
            directory = "crops",
            maxBytes = 100L,
        )

        assertEquals(2, evictedCount)
        assertFalse(File(oldestPath).exists())
        assertFalse(File(middlePath).exists())
        assertTrue(File(newestPath).exists())
    }

    @Test
    fun enforceLruCapBytesSkipsProtectedPaths() = runBlocking {
        val oldestProtected = storage.saveCropBytes("crop_protected.webp", ByteArray(60) { 1 })
        val middleUnprotected = storage.saveCropBytes("crop_middle.webp", ByteArray(60) { 2 })
        val newestUnprotected = storage.saveCropBytes("crop_newest.webp", ByteArray(60) { 3 })

        assertTrue(File(oldestProtected).setLastModified(1_000_000L))
        assertTrue(File(middleUnprotected).setLastModified(2_000_000L))
        assertTrue(File(newestUnprotected).setLastModified(3_000_000L))

        val evictedCount = storage.enforceLruCapBytes(
            directory = "crops",
            maxBytes = 100L,
            protectedPaths = setOf(oldestProtected),
        )

        assertEquals(2, evictedCount)
        assertTrue(File(oldestProtected).exists())
        assertFalse(File(middleUnprotected).exists())
        assertFalse(File(newestUnprotected).exists())
    }
}
