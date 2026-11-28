package com.perch.photos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.crypto.KeyGenerator
import kotlin.random.Random

/** Same streams the app uses, with a JVM AES key standing in for the Keystore one. */
class PhotoCryptoTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun encrypt(plain: ByteArray, writeSize: Int = 64 * 1024): ByteArray {
        val out = ByteArrayOutputStream()
        EncryptingOutputStream(out, key).use { enc -> plain.asList().chunked(writeSize).forEach { enc.write(it.toByteArray()) } }
        return out.toByteArray()
    }

    private fun decrypt(blob: ByteArray, k: javax.crypto.SecretKey = key): ByteArray =
        DecryptingInputStream(ByteArrayInputStream(blob), k).use { it.readBytes() }

    @Test fun roundTripsAcrossChunkBoundaries() {
        for (size in listOf(0, 1, PHOTO_CHUNK - 1, PHOTO_CHUNK, PHOTO_CHUNK + 1, 2 * PHOTO_CHUNK + 5)) {
            val plain = Random(size).nextBytes(size)
            assertArrayEquals("size $size", plain, decrypt(encrypt(plain)))
            assertArrayEquals("size $size, byte writes", plain, decrypt(encrypt(plain, writeSize = 7919)))
        }
    }

    @Test fun framesAreChunkSized() {
        val blob = encrypt(ByteArray(2 * PHOTO_CHUNK + 5))
        // header + 3 frames of (flag, length, iv, tag) overhead
        assertEquals(4 + 2 * PHOTO_CHUNK + 5 + 3 * (1 + 4 + 12 + 16), blob.size)
        assertEquals(1, blob[4 + 1 + 4 + 12 + PHOTO_CHUNK + 16 + 1 + 4 + 12 + PHOTO_CHUNK + 16].toInt()) // last flag on frame 3 only
        assertEquals(0, blob[4].toInt())
    }

    @Test fun tamperingTruncationAndReorderingFail() {
        val plain = Random(1).nextBytes(2 * PHOTO_CHUNK + 5)
        val blob = encrypt(plain)
        val frame = 1 + 4 + 12 + PHOTO_CHUNK + 16
        assertFails(blob.copyOf().also { it[100] = (it[100] + 1).toByte() }) // a flipped ciphertext byte
        assertFails(blob.copyOf(4 + 2 * frame)) // last frame dropped
        assertFails(blob.copyOf(blob.size - 1)) // cut mid-frame
        assertFails(blob + 0) // trailing garbage
        val swapped = blob.copyOf().also { System.arraycopy(blob, 4 + frame, it, 4, frame); System.arraycopy(blob, 4, it, 4 + frame, frame) }
        assertFails(swapped)
        assertFails(blob.copyOf().also { it[4] = 1 }) // first frame relabelled as the last
        assertFails(plain.copyOf(64)) // no header
    }

    @Test fun aWrongKeyCountsAsALostKey() {
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        try {
            decrypt(encrypt(ByteArray(10)), other)
            fail()
        } catch (e: IOException) {
            assertTrue(isKeyLost(e))
        }
        assertFalse(isKeyLost(IOException("No space left on device")))
        assertFalse(isKeyLost(IOException(java.security.InvalidKeyException("keystore busy"))))
    }

    @Test fun encryptsAFileAndTellsItFromPlaintext() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val plain = File(dir, "a.jpg").apply { writeBytes(Random(2).nextBytes(1000)) }
            assertFalse(isEncryptedPhoto(plain))
            val enc = File(dir, "a.part")
            plain.inputStream().use { encryptFile(it, enc, key) }
            assertTrue(isEncryptedPhoto(enc))
            assertArrayEquals(plain.readBytes(), enc.inputStream().use { DecryptingInputStream(it, key).readBytes() })
            assertFalse(isEncryptedPhoto(File(dir, "missing.jpg")))
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun assertFails(blob: ByteArray) {
        try { decrypt(blob); fail("expected a failure") } catch (_: IOException) {}
    }
}
