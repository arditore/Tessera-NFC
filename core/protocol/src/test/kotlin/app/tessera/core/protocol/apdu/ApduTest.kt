package app.tessera.core.protocol.apdu

import app.tessera.core.common.Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApduTest {

    private fun valid(hex: String): CommandApdu {
        val result = CommandApduParser.parse(hex)
        assertTrue("Expected valid: $result", result is ApduParse.Valid)
        return (result as ApduParse.Valid).apdu
    }

    private fun invalid(hex: String) = CommandApduParser.parse(hex) as ApduParse.Invalid

    @Test
    fun recognisesTheFourShortCases() {
        assertEquals(ApduCase.Case1, valid("00A40000").case)
        valid("00B0000010").let {
            assertEquals(ApduCase.Case2, it.case)
            assertEquals(16, it.le)
        }
        valid("00B0000000").let { assertEquals(256, it.le) }
        valid("00A4000C02E103").let {
            assertEquals(ApduCase.Case3, it.case)
            assertEquals("E103", Hex.encode(it.data))
        }
        valid("00A4040007D276000085010100").let {
            assertEquals(ApduCase.Case4, it.case)
            assertEquals(7, it.data.size)
            assertEquals(256, it.le)
            assertEquals("SELECT", it.instructionName)
        }
    }

    @Test
    fun recognisesExtendedForms() {
        valid("00B00000000100").let {
            assertEquals(ApduCase.Case2, it.case)
            assertTrue(it.extended)
            assertEquals(256, it.le)
        }
        valid("00D60000000003AABBCC").let {
            assertEquals(ApduCase.Case3, it.case)
            assertTrue(it.extended)
            assertEquals(3, it.data.size)
        }
        valid("00D60000000002AABB0000").let {
            assertEquals(ApduCase.Case4, it.case)
            assertEquals(65_536, it.le)
        }
    }

    @Test
    fun rejectsStructuralMistakesBeforeTheyReachTheCard() {
        assertEquals(ApduParse.Reason.TooShort, invalid("00A4").reason)
        assertEquals(ApduParse.Reason.NotHex, invalid("00A4ZZ00").reason)
        // Odd number of digits.
        assertEquals(ApduParse.Reason.NotHex, invalid("00A40").reason)
        // Lc = 5 but only 2 data bytes.
        assertEquals(ApduParse.Reason.LengthMismatch, invalid("00A4000005E103").reason)
    }

    @Test
    fun statusWordsInPlainWords() {
        assertEquals("Success", StatusWords.describe(0x90, 0x00))
        assertEquals("File or application not found", StatusWords.describe(0x6A, 0x82))
        assertEquals("Verification failed, 2 tries left", StatusWords.describe(0x63, 0xC2))
        assertEquals("Success; 16 more bytes available with GET RESPONSE", StatusWords.describe(0x61, 0x10))
        assertEquals("Wrong Le; the card has 32 bytes to return", StatusWords.describe(0x6C, 0x20))
        assertEquals("Unknown status", StatusWords.describe(0x12, 0x34))
    }

    @Test
    fun everyPresetIsAWellFormedApdu() {
        ApduPreset.entries.forEach { preset -> valid(preset.hex) }
    }

    @Test
    fun parsesAType4CapabilityContainer() {
        val cc = Type4CapabilityContainer.parse(Hex.decodeOrNull("000F20003B00340406E10400FF00FF")!!)!!
        assertEquals(15, cc.length)
        assertEquals("2.0", cc.mappingVersion)
        assertEquals(0x3B, cc.maxReadSize)
        assertEquals("E104", cc.ndefFileId)
        assertEquals(0xFF, cc.ndefMaxSize)
        assertEquals(0x00, cc.readAccess)
        assertEquals(0xFF, cc.writeAccess)
    }
}
