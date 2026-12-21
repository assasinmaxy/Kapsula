package app.kapsula.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerTokenGeneratorTest {

    @Test
    fun generateSecureServerTokenHasExpectedLengthAndCharset() {
        val token = generateSecureServerToken()
        assertEquals(43, token.length)
        assertTrue(
            "Token should contain only URL-safe Base64 characters: $token",
            Regex("^[A-Za-z0-9_-]{43}$").matches(token)
        )
    }

    @Test
    fun generateSecureServerTokenProducesDistinctValues() {
        val samples = (1..20).map { generateSecureServerToken() }
        assertEquals(20, samples.toSet().size)
    }
}
