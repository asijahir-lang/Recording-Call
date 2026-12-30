package com.example

import com.example.data.CallDirection
import com.example.data.RecordingRepository
import com.example.ui.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun parseXiaomiCallRecordingFilename_extractsNamePhoneAndTimestamp() {
        val parsed = RecordingRepository.parseFilenameMetadata(
            "Call recording Alice Smith_+919876543210_20261229143015.m4a",
        )
        assertEquals("Alice Smith", parsed.contactName)
        assertEquals("+919876543210", parsed.phoneNumber)
        assertEquals("Alice Smith", parsed.title)
        assertNotNull(parsed.timestampMs)
    }

    @Test
    fun parseHyperOsParenthesizedNumber_extractsDetails() {
        val parsed = RecordingRepository.parseFilenameMetadata(
            "Rohan(00919811223344)_20261229101500.mp3",
        )
        assertEquals("Rohan", parsed.contactName)
        assertEquals("00919811223344", parsed.phoneNumber)
        assertNotNull(parsed.timestampMs)
    }

    @Test
    fun parseDirectionTokens_identifiesIncomingAndOutgoing() {
        val incoming = RecordingRepository.parseFilenameMetadata("call_incoming_5550199_20261229_090000.m4a")
        val outgoing = RecordingRepository.parseFilenameMetadata("call_outgoing_5550199_20261229_090500.m4a")
        assertEquals(CallDirection.INCOMING, incoming.direction)
        assertEquals(CallDirection.OUTGOING, outgoing.direction)
    }

    @Test
    fun supportedAudioFilter_acceptsStandardFormatsAndRejectsOthers() {
        assertTrue(RecordingRepository.isSupportedAudio("call.m4a", ""))
        assertTrue(RecordingRepository.isSupportedAudio("note.mp3", ""))
        assertTrue(RecordingRepository.isSupportedAudio("clip.unknown", "audio/ogg"))
        assertTrue(!RecordingRepository.isSupportedAudio("notes.txt", "text/plain"))
    }

    @Test
    fun formatUtils_formatsDurationAndBytesAccurately() {
        assertEquals("00:00", FormatUtils.formatDuration(0L))
        assertEquals("01:05", FormatUtils.formatDuration(65_000L))
        assertEquals("01:01:01", FormatUtils.formatDuration(3_661_000L))
        assertEquals("512 B", FormatUtils.formatBytes(512L))
        assertEquals("2.0 KB", FormatUtils.formatBytes(2048L))
    }
}
