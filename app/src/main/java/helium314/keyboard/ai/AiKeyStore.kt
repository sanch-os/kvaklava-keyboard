// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the API key with a key that never leaves the Android Keystore,
 * so the preferences file alone (a backup, a rooted file copy) does not reveal it.
 */
@RequiresApi(Build.VERSION_CODES.M)
object AiKeyStore {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "ai_klava_api_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128

    /** @return null when the phone's key storage did not do it; the key is then not kept at all */
    fun encrypt(plain: String): String? = orNull {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    /** @return null when the stored value cannot be read, e.g. after the app data moved to another device */
    fun decrypt(stored: String): String? = orNull {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_SIZE))
        }
        cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).toString(Charsets.UTF_8)
    }

    /**
     * The key storage of a phone fails in more ways than its documentation lists: besides the security exceptions
     * there are ProviderException and IllegalStateException from the system service behind it. The settings are
     * read at every tap on the frog, so each of them would close the keyboard.
     */
    internal fun <T> orNull(block: () -> T): T? = try { block() } catch (e: Exception) { null }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }
}
