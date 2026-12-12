package app.tessera.core.database

import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.MemoryDump
import app.tessera.core.model.MemoryKind
import app.tessera.core.model.MemoryUnit
import app.tessera.core.model.NdefInfo
import app.tessera.core.model.NdefMessageInfo
import app.tessera.core.model.NdefRecordInfo
import app.tessera.core.model.TagFamily
import app.tessera.core.model.TagIdentification
import app.tessera.core.model.TagSnapshot
import app.tessera.core.model.TagTechnology
import app.tessera.core.model.TechDetail
import javax.crypto.KeyGenerator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorageCodecTest {

    private val snapshot = TagSnapshot(
        id = "s",
        scannedAt = 1L,
        uidHex = "04A1B2C3D4E5F6",
        technologies = listOf(TagTechnology.NfcA, TagTechnology.MifareUltralight, TagTechnology.Ndef),
        identification = TagIdentification("NTAG213", "NXP Semiconductors", TagFamily.Type2, "GET_VERSION"),
        details = listOf(
            TechDetail.NfcA("4400", 0, 253, 618),
            TechDetail.Ndef("org.nfcforum.ndef.type2", 137, true, true),
            TechDetail.NdefFormatable,
            TechDetail.MifareUltralight("Ultralight", "0004040201000F03", "NTAG213", 144),
        ),
        ndef = NdefInfo(
            type = "org.nfcforum.ndef.type2",
            maxSize = 137,
            writable = true,
            canMakeReadOnly = true,
            message = NdefMessageInfo(
                records = listOf(
                    NdefRecordInfo(0, 0, 10, 0xD1, app.tessera.core.model.Tnf.WellKnown, "55", "", "0465", 2, DecodedPayload.Uri("https://e", 4)),
                    NdefRecordInfo(1, 10, 8, 0x54, app.tessera.core.model.Tnf.External, "61", "", "", 0, DecodedPayload.External("a:b", null)),
                ),
                byteLength = 18,
                rawHex = "00",
                parseError = null,
            ),
        ),
        memory = MemoryDump(MemoryKind.Pages, 4, listOf(MemoryUnit(0, "04A1B2C3"), MemoryUnit(1, null)), 45),
    )

    @Test
    fun snapshotSurvivesJsonRoundTripIncludingTypeProperties() {
        // Several classes have a "type" property; the class discriminator must not collide with it.
        assertEquals(snapshot, SnapshotCodec.decode(SnapshotCodec.encode(snapshot)))
    }

    @Test
    fun garbageDecodesToNull() {
        assertNull(SnapshotCodec.decode("{not json".encodeToByteArray()))
    }

    @Test
    fun fieldCipherRoundTripsAndBindsTheFieldName() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val sealed = FieldCipher.seal(key, "04A1B2".encodeToByteArray(), FieldCipher.FIELD_UID)
        assertArrayEquals("04A1B2".encodeToByteArray(), FieldCipher.open(key, sealed, FieldCipher.FIELD_UID))
        assertNull(FieldCipher.open(key, sealed, FieldCipher.FIELD_SNAPSHOT))
        assertNull(FieldCipher.open(other, sealed, FieldCipher.FIELD_UID))
        sealed[sealed.size - 1] = (sealed[sealed.size - 1].toInt() xor 1).toByte()
        assertNull(FieldCipher.open(key, sealed, FieldCipher.FIELD_UID))
    }

    @Test
    fun twoSealsOfTheSameValueDiffer() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val a = FieldCipher.seal(key, byteArrayOf(1, 2, 3), FieldCipher.FIELD_UID)
        val b = FieldCipher.seal(key, byteArrayOf(1, 2, 3), FieldCipher.FIELD_UID)
        assert(!a.contentEquals(b))
    }
}
