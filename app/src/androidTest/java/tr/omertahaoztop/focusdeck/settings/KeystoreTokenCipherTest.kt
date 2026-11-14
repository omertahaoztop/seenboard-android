package tr.omertahaoztop.focusdeck.settings

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.KeyStore

class KeystoreTokenCipherTest {
    private val alias = "focusdeck-token-test"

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
}
