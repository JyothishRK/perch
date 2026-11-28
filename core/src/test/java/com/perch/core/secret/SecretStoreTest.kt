package com.perch.core.secret

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator

class SecretStoreTest {
    @Test fun onlyPermanentFailuresClear() {
        assertTrue(isPermanentDecryptFailure(AEADBadTagException()))
        assertTrue(isPermanentDecryptFailure(IllegalArgumentException("bad base64")))
        assertFalse(isPermanentDecryptFailure(UnrecoverableKeyException()))
        assertFalse(isPermanentDecryptFailure(java.security.InvalidKeyException()))
        assertFalse(isPermanentDecryptFailure(ProviderException("keystore busy")))
        assertFalse(isPermanentDecryptFailure(KeyStoreException()))
        assertFalse(isPermanentDecryptFailure(IOException()))
        assertFalse(isPermanentDecryptFailure(IllegalStateException()))
    }

    // A software AES key stands in for the Keystore key; the framing and AAD logic is the same.
    private val jca = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    /** A blob as the pre-AAD code wrote it: Base64(iv + ciphertext), no prefix, no AAD. */
    private fun legacyBlob(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, jca) }
        return java.util.Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()))
    }

    @Test fun v2RoundTripsInItsOwnSlot() {
        val blob = encryptBlob(jca, SecretKey.CLAUDE_SESSION_KEY, "fake-value")
        assertTrue(blob.startsWith(V2_PREFIX))
        val d = decryptBlob(jca, SecretKey.CLAUDE_SESSION_KEY, blob)
        assertEquals("fake-value", d.value)
        assertFalse(d.legacy)
    }

    @Test fun v2BlobMovedToAnotherSlotFails() {
        val blob = encryptBlob(jca, SecretKey.CLAUDE_SESSION_KEY, "fake-value")
        assertThrows(AEADBadTagException::class.java) { decryptBlob(jca, SecretKey.GOOGLE_REFRESH_TOKEN, blob) }
    }

    @Test fun legacyBlobStillDecryptsAndIsFlaggedForMigration() {
        val d = decryptBlob(jca, SecretKey.GOOGLE_REFRESH_TOKEN, legacyBlob("fake-legacy"))
        assertEquals("fake-legacy", d.value)
        assertTrue(d.legacy)
    }

    @Test fun truncatedBlobIsPermanent() {
        val e = runCatching { decryptBlob(jca, SecretKey.CLAUDE_SESSION_KEY, V2_PREFIX + "AAAA") }.exceptionOrNull()!!
        assertTrue(isPermanentDecryptFailure(e))
    }
}
