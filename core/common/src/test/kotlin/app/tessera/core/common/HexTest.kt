package app.tessera.core.common

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HexTest {

    @Test
    fun encodesUpperCaseWithOptionalSeparator() {
        val bytes = byteArrayOf(0x04, 0xA2.toByte(), 0x1F, 0x00)
        assertEquals("04A21F00", bytes.toHex())
        assertEquals("04:A2:1F:00", bytes.toHex(":"))
        assertEquals("", ByteArray(0).toHex())
    }

    @Test
    fun decodesWhatPeoplePaste() {
        val expected = byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00)
        assertArrayEquals(expected, Hex.decodeOrNull("00A40400"))
        assertArrayEquals(expected, Hex.decodeOrNull("00 a4 04 00"))
        assertArrayEquals(expected, Hex.decodeOrNull("00:A4:04:00"))
        assertArrayEquals(expected, Hex.decodeOrNull("0x00 0xA4 0x04 0x00"))
        assertArrayEquals(expected, Hex.decodeOrNull("00-A4\n04-00"))
        assertArrayEquals(ByteArray(0), Hex.decodeOrNull("   "))
    }

    @Test
    fun rejectsOddLengthInsteadOfGuessing() {
        val result = Hex.decode("ABC")
        assertTrue(result is HexParseResult.Invalid)
        assertEquals(HexError.OddLength(3), (result as HexParseResult.Invalid).error)
    }

    @Test
    fun rejectsNonHexCharactersWithTheirPosition() {
        val result = Hex.decode("00G1") as HexParseResult.Invalid
        assertEquals(HexError.InvalidCharacter('G', 2), result.error)
    }

    @Test
    fun unsignedByte() {
        assertEquals(255, 0xFF.toByte().u())
        assertEquals("0x1F", 0x1F.toHexByte())
    }
}
