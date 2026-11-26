package com.perch.core.secret

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.security.KeyStore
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
}

private val Context.secretDataStore by preferencesDataStore("secrets")

/** AES-256-GCM with a non-exportable Android Keystore key; ciphertext lives in its own DataStore. */
@Singleton
internal class KeystoreSecretStore @Inject constructor(@ApplicationContext context: Context) : SecretStore {
    private val store = context.secretDataStore

    override suspend fun get(key: SecretKey): String? {
        val blob = store.data.first()[pref(key)] ?: return null
        return runCatching {
            val bytes = Base64.decode(blob, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LEN))
            String(cipher.doFinal(bytes, IV_LEN, bytes.size - IV_LEN), Charsets.UTF_8)
        }.getOrElse {
            clear(key) // key invalidated or data corrupt: unusable, caller must re-authenticate
            null
        }
    }

    override suspend fun put(key: SecretKey, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val blob = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        store.edit { it[pref(key)] = Base64.encodeToString(blob, Base64.NO_WRAP) }
    }

    override suspend fun clear(key: SecretKey) {
        store.edit { it.remove(pref(key)) }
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
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SecretStoreModule {
    @Binds abstract fun secretStore(impl: KeystoreSecretStore): SecretStore
}
