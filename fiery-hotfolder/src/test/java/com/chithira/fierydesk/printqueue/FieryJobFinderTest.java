package com.chithira.fierydesk.printqueue;

import com.chithira.fierydesk.core.AppConfig.PrintQueueSettings;
import com.chithira.fierydesk.fiery.Paper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Finding the Fiery job for a print seen in the Windows print queue. */
class FieryJobFinderTest {

    private static final String JOB_LIST = """
            {"time":"2026-11-29T10:00:00Z","data":{"kind":"jobs","items":[
              {"id":"101","title":"card.pdf","pcmid":"5598","media":"13x19 300 GSM","num copies":"4","duplex":"true"},
              {"id":"105","title":"Microsoft Word - card.pdf","pcmid":"","media":"","num copies":"1","duplex":"false"},
              {"id":"103","title":"poster.pdf","pcmid":"77","media":"","num copies":"2","duplex":"false"}
            ]}}""";

    @Test
    void newestJobWithMatchingTitleIsFoundAndThenClaimed() throws InterruptedException {
        FieryJobFinder finder = finder(() -> JOB_LIST);

        assertEquals("105", finder.findOnce("card.pdf").orElseThrow().fieryJobId());
        FieryJobMatch older = finder.findOnce("card.pdf").orElseThrow();
        assertEquals("101", older.fieryJobId());
        assertEquals("5598", older.paperId());
        assertEquals("13x19 300 GSM", older.paperName());
        assertEquals(4, older.copies());
        assertTrue(older.duplex());
        assertTrue(finder.findOnce("card.pdf").isEmpty(), "both card jobs are claimed now");
    }

    @Test
    void paperNameComesFromTheCatalogWhenTheJobHasOnlyThePaperId() throws InterruptedException {
        FieryJobFinder finder = new FieryJobFinder(() -> JOB_LIST,
                id -> id.equals("77") ? Optional.of(new Paper("77", "A3 Matt", 0, 0, null, null, null, null, null)) : Optional.empty(),
                PrintQueueSettings.DISABLED);

        FieryJobMatch poster = finder.findOnce("POSTER.PDF").orElseThrow();
        assertEquals("A3 Matt", poster.paperName());
        assertFalse(poster.duplex());
    }

    @Test
    void jobWithoutPaperHasNullPaper() throws InterruptedException {
        FieryJobMatch word = finder(() -> JOB_LIST).findOnce("Microsoft Word - card.pdf").orElseThrow();

        assertNull(word.paperId());
        assertNull(word.paperName());
    }

    @Test
    void unreachableFieryGivesNoMatchInsteadOfAnError() throws InterruptedException {
        FieryJobFinder finder = finder(() -> { throw new IOException("Fiery offline"); });

        assertTrue(finder.findOnce("card.pdf").isEmpty());
    }

    @Test
    void titlesMatchIgnoringCaseAndProgramPrefixes() {
        assertTrue(FieryJobFinder.titlesMatch("Microsoft Word - Card.docx", "card.docx"));
        assertTrue(FieryJobFinder.titlesMatch("card.docx", "Microsoft Word - card.docx"));
        assertFalse(FieryJobFinder.titlesMatch("poster.pdf", "card.pdf"));
        assertFalse(FieryJobFinder.titlesMatch("", "card.pdf"));
    }

    private static FieryJobFinder finder(FieryJobFinder.JobListSource source) {
        return new FieryJobFinder(source, id -> Optional.empty(), PrintQueueSettings.DISABLED);
    }
}
