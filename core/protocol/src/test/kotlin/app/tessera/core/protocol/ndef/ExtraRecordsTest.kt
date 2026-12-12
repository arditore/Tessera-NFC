package app.tessera.core.protocol.ndef

import app.tessera.core.common.Hex
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.DraftField
import app.tessera.core.model.DraftProblem
import app.tessera.core.model.NdefDraft
import app.tessera.core.model.RecordDraft
import app.tessera.core.model.WifiAuth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtraRecordsTest {

    private fun decoded(record: RecordDraft): DecodedPayload {
        val v = DraftEncoder.validate(NdefDraft(listOf(record)))
        assertTrue("Expected valid, got ${v.issues}", v.isValid)
        return NdefInterpreter.interpret(Hex.decodeOrNull(v.messageHex!!)!!).records.single().decoded
    }

    private fun problems(record: RecordDraft) = DraftEncoder.validate(NdefDraft(listOf(record))).issues.map { it.field to it.problem }

    @Test
    fun phoneKeepsOnlyDialableCharacters() {
        assertEquals(DecodedPayload.Uri("tel:+33612345678", prefixCode = 5), decoded(RecordDraft.Phone("1", "+33 6 12-34.56 (78)")))
        assertEquals(listOf(DraftField.Phone to DraftProblem.InvalidPhone), problems(RecordDraft.Phone("1", "call me")))
        assertEquals(listOf(DraftField.Phone to DraftProblem.Empty), problems(RecordDraft.Phone("1", " ")))
    }

    @Test
    fun emailEncodesSubjectAndBody() {
        val uri = (decoded(RecordDraft.Email("1", "a.b@example.org", "Hello there", "Line 1\nLine 2")) as DecodedPayload.Uri).uri
        assertEquals("mailto:a.b@example.org?subject=Hello%20there&body=Line%201%0ALine%202", uri)
        assertEquals(listOf(DraftField.Email to DraftProblem.InvalidEmail), problems(RecordDraft.Email("1", "not-an-address")))
    }

    @Test
    fun smsAndGeo() {
        assertEquals(DecodedPayload.Uri("sms:+3312?body=Hi%21", prefixCode = null), decoded(RecordDraft.Sms("1", "+33 12", "Hi!")).let {
            (it as DecodedPayload.Uri).copy(prefixCode = null)
        })
        assertEquals("geo:48.8584,2.2945", (decoded(RecordDraft.Geo("1", "48,8584", "2.2945")) as DecodedPayload.Uri).uri)
        assertEquals(listOf(DraftField.Latitude to DraftProblem.InvalidCoordinate), problems(RecordDraft.Geo("1", "91", "0")))
        assertEquals(listOf(DraftField.Longitude to DraftProblem.InvalidCoordinate), problems(RecordDraft.Geo("1", "0", "1e3")))
    }

    @Test
    fun wifiRoundTripsThroughTheParser() {
        val wifi = decoded(RecordDraft.Wifi("1", "Home Network", WifiAuth.Wpa2Personal, "correct horse")) as DecodedPayload.WifiCredential
        assertEquals("Home Network", wifi.ssid)
        assertEquals("WPA2-Personal", wifi.authentication)
        assertEquals("AES", wifi.encryption)
        assertEquals("correct horse", wifi.networkKey)

        val open = decoded(RecordDraft.Wifi("1", "Cafe", WifiAuth.Open, "ignored")) as DecodedPayload.WifiCredential
        assertEquals("Open", open.authentication)
        assertEquals("", open.networkKey)
    }

    @Test
    fun wifiChecksPasswordAndSsid() {
        assertEquals(listOf(DraftField.Password to DraftProblem.InvalidPassword), problems(RecordDraft.Wifi("1", "x", WifiAuth.Wpa2Personal, "short")))
        assertEquals(listOf(DraftField.Ssid to DraftProblem.InvalidSsid), problems(RecordDraft.Wifi("1", "x".repeat(33), WifiAuth.Open)))
        assertTrue(DraftEncoder.validate(NdefDraft(listOf(RecordDraft.Wifi("1", "x", WifiAuth.Wpa2Personal, "A".repeat(64))))).isValid)
    }

    @Test
    fun contactIsAVCardWithEscapedValues() {
        val mime = decoded(RecordDraft.Contact("1", name = "Doe; Jane", phone = "+33 1 23", email = "jane@example.org")) as DecodedPayload.Mime
        assertEquals("text/vcard", mime.mimeType)
        val card = mime.text.orEmpty()
        assertTrue(card, card.contains("FN:Doe\\; Jane\r\n"))
        assertTrue(card, card.contains("TEL:+33 1 23\r\n"))
        assertEquals(listOf(DraftField.Name to DraftProblem.NothingToSave), problems(RecordDraft.Contact("1")))
    }

    @Test
    fun copiedMessageEncodesToTheSameBytes() {
        val original = DraftEncoder.validate(
            NdefDraft(
                listOf(
                    RecordDraft.Url("a", "https://example.com/x"),
                    RecordDraft.Text("b", "hello", "en"),
                    RecordDraft.Wifi("c", "Net", WifiAuth.Wpa2Personal, "password123"),
                    RecordDraft.AndroidApp("d", "org.example.app"),
                ),
            ),
        )
        val bytes = Hex.decodeOrNull(original.messageHex!!)!!
        val copy = MessageCopy.toDraft(bytes)
        assertNotNull(copy)
        assertEquals(original.messageHex, DraftEncoder.validate(copy!!).messageHex)
    }

    @Test
    fun nothingToCopyFromGarbage() {
        assertNull(MessageCopy.toDraft(byteArrayOf(0x12)))
    }
}
