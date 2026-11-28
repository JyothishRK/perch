package com.perch.photos

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/*
 * Downloaded Google Photos copies are encrypted at rest (owner decision D3) with AES-256-GCM, in chunks so a
 * photo is never held whole in memory. File layout:
 *
 *   "PGE1" | frame* where frame = flag(1: 1 on the last frame) | length(4, big-endian) | iv(12) | ciphertext+tag
 *
 * Each frame is its own GCM message whose AAD is (frame index, flag), so frames can't be reordered, dropped or
 * cut off without the read failing. The streams take any SecretKey: the app passes the Keystore key, tests a JVM one.
 */
private val MAGIC = "PGE1".toByteArray()
internal const val PHOTO_CHUNK = 256 * 1024
private const val IV_LEN = 12
private const val TAG_BYTES = 16
private const val TRANSFORMATION = "AES/GCM/NoPadding"

private fun aad(index: Int, last: Boolean) = ByteBuffer.allocate(5).putInt(index).put(if (last) 1 else 0).array()

/** Encrypts everything written to it into [out]; [finish] (or [close]) writes the last frame. */
internal class EncryptingOutputStream(private val out: OutputStream, private val key: SecretKey) : OutputStream() {
    private val buf = ByteArray(PHOTO_CHUNK)
    private var n = 0
    private var index = 0
    private var finished = false

    init { out.write(MAGIC) }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
        var o = off
        var left = len
        while (left > 0) {
            if (n == PHOTO_CHUNK) frame(last = false) // a full chunk goes out only once more data shows it isn't the last
            val k = minOf(left, PHOTO_CHUNK - n)
            System.arraycopy(b, o, buf, n, k)
            n += k; o += k; left -= k
        }
    }

    private fun frame(last: Boolean) {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key) // the provider picks a fresh random IV every frame
        c.updateAAD(aad(index, last))
        val ct = c.doFinal(buf, 0, n)
        val iv = c.iv
        check(iv.size == IV_LEN) { "unexpected IV length" }
        out.write(ByteBuffer.allocate(5).put(if (last) 1 else 0).putInt(ct.size).array())
        out.write(iv)
        out.write(ct)
        index++
        n = 0
    }

    override fun flush() = out.flush()

    /** Writes the last frame without closing [out], so the caller can fsync it. */
    fun finish() {
        if (finished) return
        finished = true
        frame(last = true)
    }

    override fun close() = out.use { finish() }
}

/** Reads a file written by [EncryptingOutputStream]. Crypto failures surface as IOExceptions with the cause kept. */
internal class DecryptingInputStream(input: InputStream, private val key: SecretKey) : InputStream() {
    private val data = DataInputStream(input)
    private var chunk = ByteArray(0)
    private var pos = 0
    private var index = 0
    private var done = false

    init {
        val m = ByteArray(MAGIC.size)
        data.readFully(m)
        if (!m.contentEquals(MAGIC)) throw IOException("not an encrypted photo")
    }

    /** Decrypts the next frame; false at the end. A missing last frame (truncated file) throws. */
    private fun next(): Boolean {
        if (done) return false
        val last = when (data.readUnsignedByte()) { 0 -> false; 1 -> true; else -> throw IOException("bad frame") }
        val len = data.readInt()
        if (len < TAG_BYTES || len > PHOTO_CHUNK + TAG_BYTES) throw IOException("bad frame length")
        val iv = ByteArray(IV_LEN).also(data::readFully)
        val ct = ByteArray(len).also(data::readFully)
        chunk = try {
            Cipher.getInstance(TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, iv))
                updateAAD(aad(index, last))
                doFinal(ct)
            }
        } catch (e: java.security.GeneralSecurityException) {
            throw IOException("photo decrypt failed", e)
        }
        pos = 0
        index++
        if (last) {
            done = true
            if (data.read() != -1) throw IOException("data after the last frame")
        }
        return true
    }

    override fun read(): Int {
        while (pos == chunk.size) if (!next()) return -1
        return chunk[pos++].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (pos == chunk.size) if (!next()) return -1
        val k = minOf(len, chunk.size - pos)
        System.arraycopy(chunk, pos, b, off, k)
        pos += k
        return k
    }

    override fun close() = data.close()
}

/** True when [file] starts with the encrypted-photo header (plaintext copies from older versions don't). */
internal fun isEncryptedPhoto(file: File): Boolean = runCatching {
    file.inputStream().use { s -> val m = ByteArray(MAGIC.size); s.read(m) == m.size && m.contentEquals(MAGIC) }
}.getOrDefault(false)

/** Encrypts [src] into [dst], fsynced so a power cut can't leave a short file to be renamed into place. */
internal fun encryptFile(src: InputStream, dst: File, key: SecretKey) {
    FileOutputStream(dst).use { fos ->
        EncryptingOutputStream(fos, key).apply { src.copyTo(this, PHOTO_CHUNK); finish() }
        fos.fd.sync()
    }
}

/**
 * The key can never read these copies again: a different key (AEAD tag mismatch) or Android invalidated it.
 * A plain InvalidKeyException / UnrecoverableKeyException is not enough: Keystore also throws those for
 * transient failures, and treating one as "lost" would delete every downloaded photo.
 */
internal fun isKeyLost(t: Throwable): Boolean = generateSequence(t) { it.cause }.take(8).any {
    it is AEADBadTagException || it is KeyPermanentlyInvalidatedException
}

/** The non-exportable Android Keystore key for the Google Photos copies. Keystore calls block: never on main. */
internal object PhotoKeystore {
    private const val ALIAS = "perch_gphotos"
    private const val KEYSTORE = "AndroidKeyStore"
    private var cached: SecretKey? = null

    @Synchronized
    fun key(): SecretKey = cached ?: run {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }.also { cached = it }

    @Synchronized
    fun delete() {
        cached = null
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
    }
}
