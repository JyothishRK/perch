package com.perch.core.secret

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.perch.core.log.PerchLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey as JcaKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

enum class SecretKey { CLAUDE_SESSION_KEY, GOOGLE_REFRESH_TOKEN }

/** Encrypted storage for credentials. Never log values read from here. */
interface SecretStore {
    suspend fun get(key: SecretKey): String?
    suspend fun put(key: SecretKey, value: String)
    suspend fun clear(key: SecretKey)
    /** True while a value is stored, readable or not; tells "no key" apart from a transient read failure. */
    suspend fun contains(key: SecretKey): Boolean
}

private val Context.secretDataStore by preferencesDataStore(
    "secrets",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * True when a decrypt failure means the stored blob can never be read again (wrong/rotated key,
 * tampered or truncated blob), so it is safe to delete. Anything else (a busy Keystore daemon,
 * an I/O error) is treated as transient and the blob is kept.
 */
internal fun isPermanentDecryptFailure(t: Throwable): Boolean =
    t is AEADBadTagException || // wrong key or tampered data
        t is IllegalArgumentException || // bad Base64 or a blob shorter than the IV
        t is KeyPermanentlyInvalidatedException ||
        t is InvalidKeyException || // many Keystore builds report a dead key this way
        t is UnrecoverableKeyException

/** AES-256-GCM with a non-exportable Android Keystore key; ciphertext lives in its own DataStore. */
@Singleton
internal class KeystoreSecretStore @Inject constructor(@ApplicationContext context: Context) : SecretStore {
    private val store = context.secretDataStore

    // Keystore calls are binder IPC and can block: all work runs on IO, never on the caller's thread.
    override suspend fun get(key: SecretKey): String? = withContext(Dispatchers.IO) {
        val blob = runCatching { store.data.first()[pref(key)] }
            .onFailure { PerchLog.e(TAG, "secret store read failed", it) }
            .getOrNull() ?: return@withContext null
        runCatching {
            val bytes = Base64.decode(blob, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LEN))
            String(cipher.doFinal(bytes, IV_LEN, bytes.size - IV_LEN), Charsets.UTF_8)
        }.getOrElse {
            if (isPermanentDecryptFailure(it)) {
                PerchLog.e(TAG, "secret ${key.name} unreadable, clearing", it)
                clear(key) // can never be decrypted: caller must re-authenticate
            } else {
                PerchLog.e(TAG, "secret ${key.name} decrypt failed, keeping it", it) // transient: try again later
            }
            null
        }
    }

    override suspend fun put(key: SecretKey, value: String) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val blob = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        store.edit { it[pref(key)] = Base64.encodeToString(blob, Base64.NO_WRAP) }
        Unit
    }

    override suspend fun contains(key: SecretKey): Boolean = withContext(Dispatchers.IO) {
        runCatching { store.data.first()[pref(key)] != null }.getOrDefault(true) // unreadable store: assume still there
    }

    override suspend fun clear(key: SecretKey) = withContext(Dispatchers.IO) {
        store.edit { it.remove(pref(key)) }
        Unit
    }

    private fun pref(key: SecretKey) = stringPreferencesKey(key.name)

    @Synchronized
    private fun key(): JcaKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? JcaKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "perch_secrets"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LEN = 12
        const val TAG = "SecretStore"
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SecretStoreModule {
    @Binds abstract fun secretStore(impl: KeystoreSecretStore): SecretStore
}
