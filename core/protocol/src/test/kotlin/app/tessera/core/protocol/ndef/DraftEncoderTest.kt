package app.tessera.core.protocol.ndef

import app.tessera.core.common.Hex
import app.tessera.core.model.DecodedPayload
import app.tessera.core.model.DraftField
import app.tessera.core.model.DraftProblem
import app.tessera.core.model.NdefDraft
import app.tessera.core.model.PayloadFormat
import app.tessera.core.model.RecordDraft
import app.tessera.core.model.Tnf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftEncoderTest {

    private fun valid(vararg records: RecordDraft) = DraftEncoder.validate(NdefDraft(records.toList())).also {
        assertTrue("Expected valid, got ${it.issues}", it.isValid)
    }

    private fun problems(vararg records: RecordDraft) = DraftEncoder.validate(NdefDraft(records.toList())).issues.map { it.field to it.problem }

    @Test
    fun emptyDraftCannotBeWritten() {
        val validation = DraftEncoder.validate(NdefDraft())
        assertFalse(validation.isValid)
        assertEquals(DraftProblem.NoRecords, validation.issues.single().problem)
    }

    @Test
    fun urlWithoutSchemeBecomesHttpsAndIsCompressed() {
        val v = valid(RecordDraft.Url("1", "www.example.com/path"))
        // https://www. prefix (0x02) + "example.com/path"
        assertEquals("D1011155026578616D706C652E636F6D2F70617468", v.messageHex)
        assertEquals(21, v.encodedSize)
    }

    @Test
    fun invalidUrlsAreRejected() {
        assertEquals(listOf(DraftField.Url to DraftProblem.InvalidUrl), problems(RecordDraft.Url("1", "https://exa mple.com")))
        assertEquals(listOf(DraftField.Url to DraftProblem.InvalidUrl), problems(RecordDraft.Url("1", "ftp://example.com")))
        assertEquals(listOf(DraftField.Url to DraftProblem.Empty), problems(RecordDraft.Url("1", "  ")))
    }

    @Test
    fun uriNeedsASchemeAndKeepsItLowerCase() {
        val v = valid(RecordDraft.Uri("1", "TEL:+33100000000"))
        val decoded = NdefInterpreter.interpret(Hex.decodeOrNull(v.messageHex!!)!!).records.single().decoded
        assertEquals(DecodedPayload.Uri("tel:+33100000000", prefixCode = 5), decoded)
        assertEquals(listOf(DraftField.Uri to DraftProblem.InvalidUri), problems(RecordDraft.Uri("1", "no-scheme-here")))
        assertEquals(listOf(DraftField.Uri to DraftProblem.InvalidUri), problems(RecordDraft.Uri("1", "mailto:")))
    }

    @Test
    fun textRecordRoundTripsThroughTheInterpreter() {
        val v = valid(RecordDraft.Text("1", "Bonjour à tous", "fr"))
        val decoded = NdefInterpreter.interpret(Hex.decodeOrNull(v.messageHex!!)!!).records.single().decoded
        assertEquals(DecodedPayload.Text("fr", "Bonjour à tous", utf16 = false), decoded)
        val v16 = valid(RecordDraft.Text("1", "Hello", "en-US", utf16 = true))
        val decoded16 = NdefInterpreter.interpret(Hex.decodeOrNull(v16.messageHex!!)!!).records.single().decoded
        assertEquals(DecodedPayload.Text("en-US", "Hello", utf16 = true), decoded16)
    }

    @Test
    fun textRecordChecksLanguageAndContent() {
        assertEquals(
            listOf(DraftField.Language to DraftProblem.InvalidLanguage, DraftField.Text to DraftProblem.Empty),
            problems(RecordDraft.Text("1", "", "e n")),
        )
    }

    @Test
    fun mimeRecordValidatesTypeAndHexPayload() {
        valid(RecordDraft.Mime("1", "Application/JSON", "{\"a\":1}"))
        valid(RecordDraft.Mime("1", "application/octet-stream", "DE AD BE EF", PayloadFormat.Hex))
        assertEquals(listOf(DraftField.MimeType to DraftProblem.InvalidMimeType), problems(RecordDraft.Mime("1", "not a type", "x")))
        assertEquals(listOf(DraftField.Payload to DraftProblem.InvalidHex), problems(RecordDraft.Mime("1", "application/x", "ABC", PayloadFormat.Hex)))
    }

    @Test
    fun externalAndAndroidAppRecords() {
        val v = valid(RecordDraft.External("1", "Example.com", "Config", "v=1"))
        val record = NdefInterpreter.interpret(Hex.decodeOrNull(v.messageHex!!)!!).records.single()
        assertEquals(DecodedPayload.External("example.com:config", "v=1"), record.decoded)
        assertEquals(listOf(DraftField.Domain to DraftProblem.InvalidDomain), problems(RecordDraft.External("1", "nodot", "t", "")))

        val aar = valid(RecordDraft.AndroidApp("1", "org.example.app"))
        val decoded = NdefInterpreter.interpret(Hex.decodeOrNull(aar.messageHex!!)!!).records.single().decoded
        assertEquals(DecodedPayload.AndroidApp("org.example.app"), decoded)
        assertEquals(listOf(DraftField.PackageName to DraftProblem.InvalidPackageName), problems(RecordDraft.AndroidApp("1", "noDots")))
    }

    @Test
    fun customRecordEnforcesTnfRules() {
        valid(RecordDraft.Custom("1", Tnf.Empty, "", PayloadFormat.Text, "", "", PayloadFormat.Hex))
        assertEquals(listOf(DraftField.Type to DraftProblem.MustBeEmpty), problems(RecordDraft.Custom("1", Tnf.Unknown, type = "x", payload = "00")))
        assertEquals(listOf(DraftField.Type to DraftProblem.Empty), problems(RecordDraft.Custom("1", Tnf.WellKnown, type = "", payload = "00")))
        assertEquals(listOf(DraftField.Type to DraftProblem.ReservedTnf), problems(RecordDraft.Custom("1", Tnf.Unchanged)))
        val v = valid(RecordDraft.Custom("1", Tnf.WellKnown, type = "x", recordIdHex = "0102", payload = "CAFE"))
        val record = NdefInterpreter.interpret(Hex.decodeOrNull(v.messageHex!!)!!).records.single()
        assertEquals("0102", record.idHex)
        assertEquals("CAFE", record.payloadHex)
    }

    @Test
    fun multiRecordDraftReportsIssuesPerRecord() {
        val validation = DraftEncoder.validate(
            NdefDraft(listOf(RecordDraft.Text("a", "ok"), RecordDraft.Url("b", "bad url"), RecordDraft.Uri("c", ""))),
        )
        assertFalse(validation.isValid)
        assertNull(validation.messageHex)
        assertTrue(validation.issuesFor("a").isEmpty())
        assertEquals(DraftProblem.InvalidUrl, validation.issuesFor("b").single().problem)
        assertEquals(DraftProblem.Empty, validation.issuesFor("c").single().problem)
    }

    @Test
    fun multiRecordMessageEncodesAllRecordsInOrder() {
        val v = valid(RecordDraft.Url("1", "https://a.example"), RecordDraft.Text("2", "two"), RecordDraft.AndroidApp("3", "a.b"))
        val info = NdefInterpreter.interpret(Hex.decodeOrNull(v.messageHex!!)!!)
        assertNull(info.parseError)
        assertEquals(3, info.records.size)
        assertTrue(info.records[0].messageBegin && !info.records[0].messageEnd)
        assertTrue(info.records[2].messageEnd)
    }
}
