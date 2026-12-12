package app.tessera.core.protocol.ndef

import app.tessera.core.common.Hex
import app.tessera.core.common.toHex
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.Tnf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NdefCodecTest {

    @Test
    fun emptyMessageIsTheErasePattern() {
        assertEquals("D00000", NdefEncoder.emptyMessage().toHex())
        val info = NdefInterpreter.interpret(NdefEncoder.emptyMessage())
        assertEquals(1, info.records.size)
        assertEquals(DecodedPayload.Empty, info.records[0].decoded)
        assertNull(info.parseError)
    }

    @Test
    fun uriRecordMatchesTheNfcForumExample() {
        // "https://www.example.com" with prefix code 0x02, as Android's NdefRecord.createUri encodes it.
        val bytes = Hex.decodeOrNull("D1010C55026578616D706C652E636F6D")!!
        val info = NdefInterpreter.interpret(bytes)
        val record = info.records.single()
        assertEquals(Tnf.WellKnown, record.tnf)
        assertTrue(record.messageBegin && record.messageEnd && record.shortRecord)
        assertEquals(DecodedPayload.Uri("https://www.example.com", prefixCode = 2), record.decoded)
    }

    @Test
    fun textRecordUtf8AndUtf16() {
        val utf8 = NdefInterpreter.decodeText(byteArrayOf(0x02) + "en".toByteArray() + "Héllo".toByteArray())
        assertEquals(DecodedPayload.Text("en", "Héllo", utf16 = false), utf8)
        val utf16 = NdefInterpreter.decodeText(byteArrayOf(0x82.toByte()) + "fr".toByteArray() + "Salut".toByteArray(Charsets.UTF_16BE))
        assertEquals(DecodedPayload.Text("fr", "Salut", utf16 = true), utf16)
    }

    @Test
    fun malformedTextRecordIsReportedNotThrown() {
        // Language length 10, but only 2 bytes follow.
        assertNull(NdefInterpreter.decodeText(byteArrayOf(0x0A, 0x65, 0x6E)))
        val record = ParsedRecord(0, 6, 0xD1, "T".toByteArray(), ByteArray(0), byteArrayOf(0x0A, 0x65, 0x6E))
        assertTrue(NdefInterpreter.decode(record) is DecodedPayload.Opaque)
    }

    @Test
    fun multipleRecordsRoundTrip() {
        val records = listOf(
            RawRecord(Tnf.WellKnown.value, "T".toByteArray(), payload = byteArrayOf(0x02) + "en".toByteArray() + "Hi".toByteArray()),
            RawRecord(Tnf.MimeMedia.value, "text/plain".toByteArray(), id = byteArrayOf(0x01), payload = "body".toByteArray()),
            RawRecord(Tnf.External.value, "example.com:thing".toByteArray(), payload = ByteArray(300) { it.toByte() }),
        )
        val bytes = NdefEncoder.encode(records)
        val parsed = NdefParser.parse(bytes)
        assertTrue(parsed.ok)
        assertEquals(3, parsed.records.size)
        // Flags: MB on the first only, ME on the last only, SR off for the 300-byte payload, IL when an ID is present.
        assertEquals(0x80, parsed.records[0].header and 0xC0)
        assertEquals(0x00, parsed.records[1].header and 0xC0)
        assertEquals(0x40, parsed.records[2].header and 0xC0)
        assertEquals(0x08, parsed.records[1].header and 0x08)
        assertEquals(0x00, parsed.records[2].header and 0x10)
        assertEquals(300, parsed.records[2].payload.size)
        assertEquals("example.com:thing", String(parsed.records[2].type))
        assertEquals(bytes.size, parsed.records.sumOf { it.length })
    }

    @Test
    fun truncatedMessageKeepsWhatWasRead() {
        val good = NdefEncoder.encode(
            listOf(
                RawRecord(Tnf.WellKnown.value, "U".toByteArray(), payload = byteArrayOf(0x04) + "a.b".toByteArray()),
                RawRecord(Tnf.WellKnown.value, "U".toByteArray(), payload = byteArrayOf(0x04) + "c.d".toByteArray()),
            ),
        )
        val cut = good.copyOfRange(0, good.size - 2)
        val result = NdefParser.parse(cut)
        assertEquals(1, result.records.size)
        assertEquals(NdefParseError.Kind.Truncated, result.error?.kind)
        val info = NdefInterpreter.interpret(cut)
        assertNotNull(info.parseError)
        assertEquals(1, info.records.size)
    }

    @Test
    fun hugeClaimedPayloadDoesNotAllocate() {
        // Long record claiming 0x7FFFFFFF bytes of payload.
        val bytes = Hex.decodeOrNull("C1017FFFFFFF55")!!
        val result = NdefParser.parse(bytes)
        assertEquals(NdefParseError.Kind.PayloadTooLarge, result.error?.kind)
        assertTrue(result.records.isEmpty())
    }

    @Test
    fun missingMessageEndIsReported() {
        // MB set, ME not set, then nothing.
        val bytes = Hex.decodeOrNull("9101015504")!!.copyOfRange(0, 5)
        val result = NdefParser.parse(bytes)
        assertEquals(1, result.records.size)
        assertEquals(NdefParseError.Kind.MissingMessageEnd, result.error?.kind)
    }

    @Test
    fun emptyBytesAreAnError() {
        assertEquals(NdefParseError.Kind.Empty, NdefParser.parse(ByteArray(0)).error?.kind)
    }

    @Test
    fun smartPosterDecodesUriTitleAndAction() {
        val nested = NdefEncoder.encode(
            listOf(
                RawRecord(Tnf.WellKnown.value, "U".toByteArray(), payload = byteArrayOf(0x04) + "nfc.example".toByteArray()),
                RawRecord(Tnf.WellKnown.value, "T".toByteArray(), payload = byteArrayOf(0x02) + "en".toByteArray() + "Poster".toByteArray()),
                RawRecord(Tnf.WellKnown.value, "act".toByteArray(), payload = byteArrayOf(0x00)),
            ),
        )
        val bytes = NdefEncoder.encode(listOf(RawRecord(Tnf.WellKnown.value, "Sp".toByteArray(), payload = nested)))
        val decoded = NdefInterpreter.interpret(bytes).records.single().decoded as DecodedPayload.SmartPoster
        assertEquals("https://nfc.example", decoded.uri)
        assertEquals("Poster", decoded.titles.single().text)
        assertEquals("Do the action", decoded.action)
        assertEquals(3, decoded.nested.size)
    }

    @Test
    fun androidApplicationRecord() {
        val bytes = NdefEncoder.encode(listOf(RawRecord(Tnf.External.value, "android.com:pkg".toByteArray(), payload = "org.example.app".toByteArray())))
        assertEquals(DecodedPayload.AndroidApp("org.example.app"), NdefInterpreter.interpret(bytes).records.single().decoded)
    }

    @Test
    fun wifiCredentialIsDecoded() {
        fun tlv(type: Int, value: ByteArray) = byteArrayOf((type ushr 8).toByte(), type.toByte(), (value.size ushr 8).toByte(), value.size.toByte()) + value
        val credential = tlv(0x1045, "HomeNet".toByteArray()) + tlv(0x1003, byteArrayOf(0x00, 0x20)) +
            tlv(0x100F, byteArrayOf(0x00, 0x08)) + tlv(0x1027, "secret-pass".toByteArray())
        val payload = tlv(0x100E, credential)
        val bytes = NdefEncoder.encode(listOf(RawRecord(Tnf.MimeMedia.value, WifiSimpleConfig.MIME_TYPE.toByteArray(), payload = payload)))
        val wifi = NdefInterpreter.interpret(bytes).records.single().decoded as DecodedPayload.WifiCredential
        assertEquals("HomeNet", wifi.ssid)
        assertEquals("WPA2-Personal", wifi.authentication)
        assertEquals("AES", wifi.encryption)
        assertEquals("secret-pass", wifi.networkKey)
    }

    @Test
    fun uriPrefixCompressionPicksTheLongestPrefix() {
        assertEquals(2 to "example.com", UriPrefixes.compress("https://www.example.com"))
        assertEquals(4 to "example.com", UriPrefixes.compress("https://example.com"))
        assertEquals(5 to "+33123456789", UriPrefixes.compress("tel:+33123456789"))
        assertEquals(0 to "geo:48.8,2.3", UriPrefixes.compress("geo:48.8,2.3"))
        assertEquals(0x23, UriPrefixes.table.lastIndex)
    }
}
