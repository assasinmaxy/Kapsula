package app.kapsula.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlPolicyTest {

    @Test
    fun buildSelfHostedServerUrlUsesHttpsAndDefaultPortWhenPortEmpty() {
        assertEquals(
            "https://192.168.1.10:9443",
            ServerUrlPolicy.buildSelfHostedServerUrl("192.168.1.10", "")
        )
        assertEquals(
            "https://notes.example.com:9443",
            ServerUrlPolicy.buildSelfHostedServerUrl("  notes.example.com  ", "   ")
        )
    }

    @Test
    fun buildSelfHostedServerUrlUsesCustomPort() {
        assertEquals(
            "https://192.168.1.10:8443",
            ServerUrlPolicy.buildSelfHostedServerUrl("192.168.1.10", "8443")
        )
        assertEquals(
            "https://notes.example.com:9000",
            ServerUrlPolicy.buildSelfHostedServerUrl("notes.example.com", "9000")
        )
    }

    @Test
    fun buildSelfHostedServerUrlStripsHttpAndHttpsSchemes() {
        assertEquals(
            "https://192.168.1.10:8080",
            ServerUrlPolicy.buildSelfHostedServerUrl("http://192.168.1.10:8080/", "")
        )
        assertEquals(
            "https://192.168.1.10:8443",
            ServerUrlPolicy.buildSelfHostedServerUrl("https://192.168.1.10:8443", "")
        )
        // Explicit port field overrides port embedded in pasted URL
        assertEquals(
            "https://192.168.1.10:9443",
            ServerUrlPolicy.buildSelfHostedServerUrl("http://192.168.1.10:8080", "9443")
        )
        assertEquals(
            "https://example.com:9443",
            ServerUrlPolicy.buildSelfHostedServerUrl("http://example.com/path", "")
        )
    }

    @Test
    fun buildSelfHostedServerUrlHandlesBlankHostAndInvalidPort() {
        assertEquals("", ServerUrlPolicy.buildSelfHostedServerUrl("", "8443"))
        assertEquals("", ServerUrlPolicy.buildSelfHostedServerUrl("   ", ""))
        assertEquals("", ServerUrlPolicy.buildSelfHostedServerUrl("192.168.1.10", "0"))
        assertEquals("", ServerUrlPolicy.buildSelfHostedServerUrl("192.168.1.10", "65536"))
        assertEquals("", ServerUrlPolicy.buildSelfHostedServerUrl("192.168.1.10", "abc"))
    }

    @Test
    fun parseSelfHostedServerUrlExtractsHostAndPortAndOmitsDefaultPort() {
        assertEquals(
            SelfHostedServerAddress("192.168.1.10", "8080"),
            ServerUrlPolicy.parseSelfHostedServerUrl("http://192.168.1.10:8080/")
        )
        assertEquals(
            SelfHostedServerAddress("192.168.1.10", "8443"),
            ServerUrlPolicy.parseSelfHostedServerUrl("https://192.168.1.10:8443")
        )
        assertEquals(
            SelfHostedServerAddress("notes.example.com", ""),
            ServerUrlPolicy.parseSelfHostedServerUrl("https://notes.example.com:9443")
        )
        assertEquals(
            SelfHostedServerAddress("notes.example.com", "443"),
            ServerUrlPolicy.parseSelfHostedServerUrl("https://notes.example.com:443")
        )
        assertEquals(
            SelfHostedServerAddress("notes.example.com", ""),
            ServerUrlPolicy.parseSelfHostedServerUrl("https://notes.example.com")
        )
        assertEquals(
            SelfHostedServerAddress("::1", "8443"),
            ServerUrlPolicy.parseSelfHostedServerUrl("https://[::1]:8443")
        )
        assertEquals(
            SelfHostedServerAddress("", ""),
            ServerUrlPolicy.parseSelfHostedServerUrl("")
        )
    }

    @Test
    fun isValidSelfHostedPortAcceptsEmptyAndValidRange() {
        assertTrue(ServerUrlPolicy.isValidSelfHostedPort(""))
        assertTrue(ServerUrlPolicy.isValidSelfHostedPort("  "))
        assertTrue(ServerUrlPolicy.isValidSelfHostedPort("1"))
        assertTrue(ServerUrlPolicy.isValidSelfHostedPort("443"))
        assertTrue(ServerUrlPolicy.isValidSelfHostedPort("9443"))
        assertTrue(ServerUrlPolicy.isValidSelfHostedPort("65535"))
        assertFalse(ServerUrlPolicy.isValidSelfHostedPort("0"))
        assertFalse(ServerUrlPolicy.isValidSelfHostedPort("-1"))
        assertFalse(ServerUrlPolicy.isValidSelfHostedPort("65536"))
        assertFalse(ServerUrlPolicy.isValidSelfHostedPort("notaport"))
    }

    @Test
    fun normalizeSelfHostedUrlMigratesLegacyHttpToHttps() {
        assertEquals(
            "https://192.168.1.10:8080",
            ServerUrlPolicy.normalizeSelfHostedUrl("http://192.168.1.10:8080")
        )
        assertEquals(
            "https://192.168.1.10:9443",
            ServerUrlPolicy.normalizeSelfHostedUrl("192.168.1.10")
        )
        assertEquals("", ServerUrlPolicy.normalizeSelfHostedUrl(""))
    }

    @Test
    fun policyRejectsAllHttpUrlsIncludingLocalhostAndLanAndAllowsHttps() {
        assertNull(ServerUrlPolicy.policyError(""))
        assertNull(ServerUrlPolicy.policyError("   "))
        assertNull(ServerUrlPolicy.policyError("https://example.com"))
        assertNull(ServerUrlPolicy.policyError("https://192.168.1.10:9443"))
        assertNull(ServerUrlPolicy.policyError("https://localhost:9443"))
        assertNull(ServerUrlPolicy.policyError("https://[::1]:9443"))
        assertTrue(ServerUrlPolicy.isLocalServerUrl("https://example.com"))

        assertNotNull(ServerUrlPolicy.policyError("http://localhost:8080"))
        assertNotNull(ServerUrlPolicy.policyError("http://127.0.0.1:8080"))
        assertNotNull(ServerUrlPolicy.policyError("http://[::1]:8080"))
        assertNotNull(ServerUrlPolicy.policyError("http://server.local:8080"))
        assertNotNull(ServerUrlPolicy.policyError("http://192.168.1.10:8080"))
        assertNotNull(ServerUrlPolicy.policyError("http://10.0.0.5:8080"))
        assertNotNull(ServerUrlPolicy.policyError("http://172.16.0.1:8080"))
        assertNotNull(ServerUrlPolicy.policyError("http://example.com:8080"))
        assertNotNull(ServerUrlPolicy.policyError("https://"))
        assertNotNull(ServerUrlPolicy.policyError("ftp://example.com"))

        assertFalse(ServerUrlPolicy.isLocalServerUrl("http://localhost:8080"))
        assertFalse(ServerUrlPolicy.isLocalServerUrl("http://127.0.0.1:8080"))
        assertFalse(ServerUrlPolicy.isLocalServerUrl("http://192.168.1.10:8080"))
        assertFalse(ServerUrlPolicy.isLocalServerUrl("https://"))
    }
}
