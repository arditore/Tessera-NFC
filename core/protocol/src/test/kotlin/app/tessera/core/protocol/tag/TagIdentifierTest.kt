package app.tessera.core.protocol.tag

import app.tessera.core.common.Hex
import app.tessera.core.model.MemoryRole
import app.tessera.core.model.TagFamily
import app.tessera.core.model.TagTechnology
import app.tessera.core.protocol.HexDump
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagIdentifierTest {

    private val ntagTechs = listOf(TagTechnology.NfcA, TagTechnology.MifareUltralight, TagTechnology.Ndef)

    @Test
    fun ntag215FromGetVersion() {
        val id = TagIdentifier.identify(
            IdentificationInput(
                uid = Hex.decodeOrNull("04A1B2C3D4E5F6"),
                technologies = ntagTechs,
                sak = 0x00,
                ultralightVersion = Hex.decodeOrNull("0004040201001103"),
            ),
        )
        assertEquals("NTAG215", id.chipName)
        assertEquals("NXP Semiconductors", id.manufacturer)
        assertEquals(TagFamily.Type2, id.family)
        assertEquals("GET_VERSION", id.basis)
    }

    @Test
    fun knownProductsCarryTheirSizes() {
        assertEquals(KnownProduct("NTAG213", 45, 144), TagIdentifier.productFromVersion(Hex.decodeOrNull("0004040201000F03")!!))
        assertEquals(KnownProduct("NTAG216", 231, 888), TagIdentifier.productFromVersion(Hex.decodeOrNull("0004040201001303")!!))
        assertEquals("MIFARE Ultralight EV1 (MF0UL11)", TagIdentifier.productFromVersion(Hex.decodeOrNull("0004030101000B03")!!)?.name)
        assertNull(TagIdentifier.productFromVersion(Hex.decodeOrNull("0005040201001103")!!))
    }

    @Test
    fun classicFromAndroidSize() {
        val id = TagIdentifier.identify(
            IdentificationInput(
                uid = Hex.decodeOrNull("DEADBEEF"),
                technologies = listOf(TagTechnology.NfcA, TagTechnology.MifareClassic),
                sak = 0x08,
                classicSizeBytes = 1024,
                classicType = 0,
            ),
        )
        assertEquals("MIFARE Classic 1K", id.chipName)
        assertEquals(TagFamily.MifareClassic, id.family)
        // A four-byte UID carries no manufacturer code; the name comes from the technology.
        assertEquals("NXP Semiconductors", id.manufacturer)
    }

    @Test
    fun isoDepIsType4WithoutGuessingAChip() {
        val id = TagIdentifier.identify(
            IdentificationInput(uid = Hex.decodeOrNull("08112233"), technologies = listOf(TagTechnology.NfcA, TagTechnology.IsoDep), sak = 0x20),
        )
        assertNull(id.chipName)
        assertNull(id.manufacturer)
        assertEquals(TagFamily.Type4, id.family)
    }

    @Test
    fun nfcvManufacturerFromLittleEndianUid() {
        // Android delivers ISO 15693 UIDs least significant byte first: ... 01 04 E0.
        val id = TagIdentifier.identify(
            IdentificationInput(uid = Hex.decodeOrNull("1122334455010 4E0".replace(" ", "")), technologies = listOf(TagTechnology.NfcV)),
        )
        assertEquals("NXP Semiconductors", id.manufacturer)
        assertEquals("NXP ICODE SLI / SLIX", id.chipName)
        assertEquals(TagFamily.Type5, id.family)
    }

    @Test
    fun sakClassification() {
        assertEquals("MIFARE Classic 4K" to TagFamily.MifareClassic, TagIdentifier.classifySak(0x18))
        assertEquals(null to TagFamily.Type4, TagIdentifier.classifySak(0x20))
        assertNull(TagIdentifier.classifySak(0x55))
    }

    @Test
    fun type2CapabilityContainer() {
        val cc = Type2CapabilityContainer.parse(Hex.decodeOrNull("E1103E00")!!)!!
        assertEquals("1.0", cc.version)
        assertEquals(496, cc.dataAreaBytes)
        assertFalse(cc.readOnly)
        assertTrue(Type2CapabilityContainer.parse(Hex.decodeOrNull("E110120F")!!)!!.readOnly)
        assertNull(Type2CapabilityContainer.parse(Hex.decodeOrNull("00000000")!!))
    }

    @Test
    fun type2PageRoles() {
        assertEquals(MemoryRole.Uid, Type2Layout.roleOf(0, 496, 135))
        assertEquals(MemoryRole.Lock, Type2Layout.roleOf(2, 496, 135))
        assertEquals(MemoryRole.CapabilityContainer, Type2Layout.roleOf(3, 496, 135))
        assertEquals(MemoryRole.Data, Type2Layout.roleOf(4, 496, 135))
        assertEquals(MemoryRole.Data, Type2Layout.roleOf(127, 496, 135))
        assertEquals(MemoryRole.Config, Type2Layout.roleOf(128, 496, 135))
        assertEquals(16, Type2Layout.fallbackPageCount(1, Type2CapabilityContainer("1.0", 48, false)))
        assertEquals(48, Type2Layout.fallbackPageCount(2, null))
    }

    @Test
    fun iso15693SystemInfo() {
        // flags 00, info 0F (DSFID, AFI, memory size, IC ref), UID, DSFID 00, AFI 00, 1B blocks-1 (28), 03 size-1 (4), IC 01
        val response = Hex.decodeOrNull("000F" + "1122334455667788" + "00" + "00" + "1B" + "03" + "01")!!
        val info = Iso15693.parseSystemInfo(response)!!
        assertEquals(28, info.blockCount)
        assertEquals(4, info.blockSize)
        assertEquals(1, info.icReference)
        assertNull(Iso15693.parseSystemInfo(Hex.decodeOrNull("010F")!!))
        assertEquals("AABBCCDD", Hex.encode(Iso15693.blockData(Hex.decodeOrNull("00AABBCCDD")!!)!!))
        assertNull(Iso15693.blockData(Hex.decodeOrNull("0110")!!))
        val uid = Hex.decodeOrNull("1122334455667788")!!
        assertEquals("22201122334455667788" + "05", Hex.encode(Iso15693.readSingleBlock(uid, 5)))
        assertEquals("022005", Hex.encode(Iso15693.readSingleBlock(null, 5)))
    }

    @Test
    fun ndefTlvIsFoundAfterLockControlAndNulls() {
        // Lock control TLV (01 03 A0 0C 34), a NULL, then NDEF TLV of 4 bytes, then terminator.
        val data = Hex.decodeOrNull("0103A00C34" + "00" + "0304D1010055" + "FE")!!
        assertEquals("D1010055", Hex.encode(Type2Layout.extractNdefTlv(data)!!))
        // Three-byte length form.
        val long = Hex.decodeOrNull("03FF0003AABBCCFE")!!
        assertEquals("AABBCC", Hex.encode(Type2Layout.extractNdefTlv(long)!!))
        assertNull(Type2Layout.extractNdefTlv(Hex.decodeOrNull("FE000000")!!))
    }

    @Test
    fun hexDumpLines() {
        val lines = HexDump.lines(Hex.decodeOrNull("48656C6C6F00FF41")!! + byteArrayOf(0x42), bytesPerLine = 8)
        assertEquals(2, lines.size)
        assertEquals("48 65 6C 6C 6F 00 FF 41", lines[0].hex)
        assertEquals("Hello..A", lines[0].ascii)
        assertEquals(8, lines[1].offset)
        assertEquals("B", lines[1].ascii)
    }
}
