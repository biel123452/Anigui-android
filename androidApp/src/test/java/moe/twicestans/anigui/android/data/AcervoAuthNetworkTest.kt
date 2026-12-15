package moe.twicestans.anigui.android.data

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AcervoAuthNetworkTest {
    @Test fun retriesConnectionFailureBeforeExchangingTheCode() {
        var attempts = 0
        val response = connectAcervoAuth {
            if (++attempts == 1) throw ConnectException("Failed to connect")
            "session"
        }
        assertEquals("session", response)
        assertEquals(2, attempts)
    }

    @Test fun persistentConnectionFailureIsBoundedAndHidesSocketAddress() {
        var attempts = 0
        val failure = ConnectException("Failed to connect to host/192.0.2.1:443")
        val shown = assertThrows(IOException::class.java) { connectAcervoAuth { attempts++; throw failure } }
        assertEquals(2, attempts)
        assertSame(failure, shown.cause)
        val message = shown.message.orEmpty()
        assertTrue(message.contains("Wi-Fi"))
        assertFalse(message.contains("192.0.2.1"))
    }

    @Test fun anAmbiguousReadTimeoutOrServerRejectionCannotReplayAOneUseCode() {
        listOf(SocketTimeoutException("read timed out"), IOException("HTTP 401")).forEach { failure ->
            var attempts = 0
            val shown = assertThrows(IOException::class.java) { connectAcervoAuth { attempts++; throw failure } }
            assertEquals(1, attempts)
            when (failure) {
                is SocketTimeoutException -> assertTrue(shown.message.orEmpty().contains("demorou"))
                else -> assertSame(failure, shown)
            }
        }
    }

    @Test fun dnsAndCertificateFailuresProvideDifferentInstructions() {
        val failures = listOf(
            UnknownHostException("unknown host") to "localizar",
            SSLHandshakeException("untrusted certificate") to "conexão segura"
        )
        for ((failure, expected) in failures) {
            val shown = assertThrows(IOException::class.java) { connectAcervoAuth { throw failure } }
            assertTrue(shown.message.orEmpty().contains(expected))
            assertSame(failure, shown.cause)
        }
    }
}
