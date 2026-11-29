package com.chithira.fierydesk.printqueue;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lines written by the print-queue PowerShell loop become {@link SpoolerJob}s. */
class SpoolerJobParserTest {

    @Test
    void jobLineGivesPrinterNumberDocumentAndTime() {
        SpoolerJob job = SpoolerJobParser.parse("""
                {"name":"Fiery Hold, 12","document":"Microsoft Word - card.docx","owner":"front1","pages":2,\
                "submitted":"2026-11-29T10:15:00.1234567+05:30"}""").orElseThrow();

        assertEquals("Fiery Hold", job.printerName());
        assertEquals("12", job.spoolJobId());
        assertEquals("Microsoft Word - card.docx", job.documentName());
        assertEquals("front1", job.owner());
        assertEquals(2, job.totalPages());
        assertEquals(Instant.parse("2026-11-29T04:45:00.1234567Z"), job.submittedAt());
    }

    @Test
    void printerNameWithACommaKeepsEverythingBeforeTheLastComma() {
        SpoolerJob job = SpoolerJobParser.parse("""
                {"name":"Fiery, Hold, 7","document":"a.pdf","owner":"x","pages":null,"submitted":"2026-11-29T10:15:00Z"}""")
                .orElseThrow();

        assertEquals("Fiery, Hold", job.printerName());
        assertEquals("7", job.spoolJobId());
        assertEquals(0, job.totalPages());
    }

    @Test
    void errorAndBrokenLinesAreNotJobs() {
        String errorLine = "{\"error\":\"Access denied\"}";

        assertTrue(SpoolerJobParser.parse(errorLine).isEmpty());
        assertEquals(Optional.of(new SpoolerJobParser.Problem("Access denied")), SpoolerJobParser.problem(errorLine));
        assertTrue(SpoolerJobParser.parse("WARNING: something").isEmpty());
        assertTrue(SpoolerJobParser.parse("{\"name\":\"no number\",\"submitted\":\"2026-11-29T10:15:00Z\"}").isEmpty());
        assertTrue(SpoolerJobParser.parse("{\"name\":\"P, 1\",\"submitted\":\"yesterday\"}").isEmpty());
    }
}
