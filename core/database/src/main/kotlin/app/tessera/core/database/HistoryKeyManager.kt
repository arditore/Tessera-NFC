package app.tessera.core.database

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The history's data key, wrapped by a key that never leaves the Android Keystore.
 *
 * A random 256-bit data key seals the history's columns; it is stored only wrapped (AES-GCM, by a
 * non-exportable Keystore key) in the app's no-backup directory, and unwrapped into memory when
 * the history is used. Wrapping, rather than sealing every column in the Keystore, keeps the
 * history list fast: one Keystore operation per process instead of one per row.
 *
 * [destroy] deletes both the Keystore key and the wrapped key: from then on nothing sealed with
 * them can be opened by anyone, including leftovers on flash that deletion did not reach.
 */
@Singleton
class HistoryKeyManager @Inject constructor(@ApplicationContext context: Context) {

    private val wrappedFile = File(context.noBackupFilesDir, WRAPPED_KEY_FILE)

    @Volatile
    private var cached: SecretKey? = null

    /** The data key, created on first use. */
    @Synchronized
    fun getOrCreate(): SecretKey = cached ?: (load() ?: create()).also { cached = it }

    /** The data key if one exists; null before the first sealed value or after [destroy]. */
    @Synchronized
    fun existing(): SecretKey? = cached ?: load()?.also { cached = it }

    @Synchronized
    fun isPresent(): Boolean = wrappedFile.exists() && runCatching { keyStore().containsAlias(KEYSTORE_ALIAS) }.getOrDefault(false)

    @Synchronized
    fun destroy() {
        cached = null
        runCatching { keyStore().deleteEntry(KEYSTORE_ALIAS) }
        wrappedFile.delete()
    }

    private fun load(): SecretKey? {
        if (!wrappedFile.exists()) return null
        val wrapping = runCatching { keyStore().getKey(KEYSTORE_ALIAS, null) as? SecretKey }.getOrNull() ?: return null
        val raw = try {
            FieldCipher.open(wrapping, wrappedFile.readBytes(), FIELD_WRAP)
        } catch (_: java.io.IOException) {
            null
        } ?: return null
        return SecretKeySpec(raw, "AES")
    }

    private fun create(): SecretKey {
        // A half-present pair (one deleted, the other not) is unusable; start over cleanly.
        destroy()
        val wrapping = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(KEYSTORE_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    // The Keystore picks the nonce: a caller cannot reuse one.
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }
        val raw = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES).run {
            init(256)
            generateKey().encoded
        }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, wrapping)
        cipher.updateAAD(FIELD_WRAP.encodeToByteArray())
        val sealed = cipher.iv + cipher.doFinal(raw)
        wrappedFile.writeBytes(sealed)
        return SecretKeySpec(raw, "AES").also { raw.fill(0) }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEYSTORE_ALIAS = "history-wrapping-key-v1"
        const val WRAPPED_KEY_FILE = "history.key"
        const val FIELD_WRAP = "history.wrapped-key"
    }
}
