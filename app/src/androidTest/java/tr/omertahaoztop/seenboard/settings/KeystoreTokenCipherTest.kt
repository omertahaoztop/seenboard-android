package tr.omertahaoztop.seenboard.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.KeyStore
import javax.crypto.KeyGenerator

class KeystoreTokenCipherTest {
    private val alias = "seenboard-token-test"

    @After
    fun cleanup() {
        deleteAlias()
    }

    private fun deleteAlias() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
    }

    @Test
    fun roundTrip() {
        val cipher = KeystoreTokenCipher(alias)
        val blob = cipher.encrypt("t0k-ü")
        assertEquals("t0k-ü", cipher.decrypt(blob))
        deleteAlias()
        assertNull(cipher.decrypt(blob))
    }

    @Test
    fun unusableKeyIsReplaced() {
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
        val cipher = KeystoreTokenCipher(alias)
        assertEquals("t0k", cipher.decrypt(cipher.encrypt("t0k")))
    }
}
