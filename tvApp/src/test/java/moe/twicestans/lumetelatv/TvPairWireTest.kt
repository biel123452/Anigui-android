package moe.twicestans.lumetelatv

import java.security.GeneralSecurityException
import java.util.Base64
import moe.twicestans.lumetela.preview.TvPairWire
import org.junit.Assert.*
import org.junit.Test

class TvPairWireTest {
    private val code = "0123456789abcdef0123456789abcdef"
    private val other = "0123456789abcdef0123456789abcdee"
    private val session = "abcdefghijkl"

    @Test fun codeNormalizationAndProofAreBoundToSession() {
        assertEquals(code, TvPairWire.code("01234567-89ABCDEF 01234567-89ABCDEF"))
        assertNull(TvPairWire.code("01234567-89ABCDEG 01234567-89ABCDEF"))
        assertFalse(TvPairWire.matches(TvPairWire.proof(code, session), TvPairWire.proof(other, session)))
        assertFalse(TvPairWire.matches(TvPairWire.proof(code, session), TvPairWire.proof(code, "lkjihgfedcba")))
    }

    @Test fun encryptedPairingIsAuthenticatedAndCannotBeReusedAsConversion() {
        val domain = "pair/$session"
        val privatePayload = """{"acervo":"synthetic","torrentio":"test-secret"}"""
        val wire = TvPairWire.seal(code, domain, privatePayload)
        assertFalse(wire.contains("test-secret"))
        assertEquals(privatePayload, TvPairWire.open(code, domain, wire))
        assertNotEquals(wire, TvPairWire.seal(code, domain, privatePayload))
        assertThrows(GeneralSecurityException::class.java) { TvPairWire.open(other, domain, wire) }
        assertThrows(GeneralSecurityException::class.java) { TvPairWire.open(code, "hybrid/$session", wire) }
        val flipped = Base64.getUrlDecoder().decode(wire).also { it[13] = (it[13].toInt() xor 1).toByte() }
        assertThrows(GeneralSecurityException::class.java) {
            TvPairWire.open(code, domain, Base64.getUrlEncoder().withoutPadding().encodeToString(flipped))
        }
    }
}
