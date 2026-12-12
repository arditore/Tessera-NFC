package app.tessera.core.database

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM for one column value: a fresh 96-bit nonce per value, stored in front of the
 * ciphertext and its 128-bit tag. The column's name is bound in as associated data, so a sealed
 * identifier cannot be passed off as a sealed snapshot or the reverse.
 */
object FieldCipher {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun seal(key: SecretKey, plaintext: ByteArray, field: String): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(field.encodeToByteArray())
        return nonce + cipher.doFinal(plaintext)
    }

    /** Null when the value cannot be opened: another key, or tampered with. Never throws. */
    fun open(key: SecretKey, sealed: ByteArray, field: String): ByteArray? {
        if (sealed.size <= NONCE_BYTES) return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES))
            cipher.updateAAD(field.encodeToByteArray())
            cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: java.security.ProviderException) {
            // The Keystore's way of saying the key is gone or unusable.
            null
        }
    }

    const val FIELD_UID = "history.uid"
    const val FIELD_SNAPSHOT = "history.snapshot"
}
