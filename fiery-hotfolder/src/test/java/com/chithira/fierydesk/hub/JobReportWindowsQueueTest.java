package com.chithira.fierydesk.hub;

import com.chithira.fierydesk.core.CustomerRef;
import com.chithira.fierydesk.fiery.JsonParser;
import com.chithira.fierydesk.printqueue.FieryJobMatch;
import com.chithira.fierydesk.printqueue.SpoolerJob;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A print from another program, reported with what the Fiery lookup found. */
class JobReportWindowsQueueTest {

    private static final SpoolerJob PRINTED = new SpoolerJob("Fiery Hold", "12", "Microsoft Word - card.docx",
            "front1", 2, Instant.parse("2026-11-29T04:45:00Z"));

    @Test
    void foundOnTheFieryCarriesJobIdPaperAndCopies() {
        FieryJobMatch match = new FieryJobMatch("105", "5598", "13x19 300 GSM", 4, true);

        Map<?, ?> json = json(JobReport.windowsQueue(PRINTED, Optional.of(match), "card.docx",
                new CustomerRef(7, "C-0007", "Anu Weddings")));

        assertEquals("WINDOWS_QUEUE", json.get("sendMethod"));
        assertEquals("SENT", json.get("outcome"));
        assertEquals("105", json.get("fieryJobId"));
        assertEquals("7", json.get("customerId"));
        assertEquals("card.docx", json.get("fileName"));
        assertEquals("Microsoft Word - card.docx", json.get("jobName"));
        assertEquals("5598", json.get("paperId"));
        assertEquals("4", json.get("sheets"));
        assertEquals(Boolean.TRUE, json.get("duplex"));
        assertEquals("front1", json.get("operator"));
        assertEquals("2026-11-29T04:45:00Z", json.get("sentAt"));
    }

    @Test
    void notFoundOnTheFieryAndNoCustomerStillReportsTheDocument() {
        Map<?, ?> json = json(JobReport.windowsQueue(PRINTED, Optional.empty(), " ", null));

        assertNull(json.get("fieryJobId"));
        assertNull(json.get("customerId"));
        assertNull(json.get("paperName"));
        assertEquals("Microsoft Word - card.docx", json.get("fileName"));
        assertEquals("1", json.get("sheets"));
    }

    private static Map<?, ?> json(JobReport report) { return (Map<?, ?>) JsonParser.parse(report.toJson()); }
}
