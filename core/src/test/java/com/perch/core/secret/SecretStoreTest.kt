package com.perch.core.secret

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException

class SecretStoreTest {
    @Test fun onlyPermanentFailuresClear() {
        assertTrue(isPermanentDecryptFailure(AEADBadTagException()))
        assertTrue(isPermanentDecryptFailure(IllegalArgumentException("bad base64")))
        assertTrue(isPermanentDecryptFailure(UnrecoverableKeyException()))
        assertFalse(isPermanentDecryptFailure(ProviderException("keystore busy")))
        assertFalse(isPermanentDecryptFailure(KeyStoreException()))
        assertFalse(isPermanentDecryptFailure(IOException()))
        assertFalse(isPermanentDecryptFailure(IllegalStateException()))
    }
}
