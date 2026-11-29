package com.chithira.fierydesk.printqueue;

import com.chithira.fierydesk.core.AppConfig.PrintQueueSettings;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which print-queue jobs are offered to staff (each once, only from the watched printers). */
class PrintQueueWatcherTest {

    private static final String USER = System.getProperty("user.name", "");

    @Test
    void newJobOnAWatchedPrinterIsOfferedOnce() {
        List<SpoolerJob> offered = new ArrayList<>();
        PrintQueueWatcher watcher = watcher(offered);

        watcher.handleLine(line("Fiery Hold, 3", "card.pdf"));
        watcher.handleLine(line("Fiery Hold, 3", "card.pdf"));       // next poll: still spooling

        assertEquals(1, offered.size());
        assertEquals("card.pdf", offered.get(0).documentName());
    }

    @Test
    void otherPrintersAndThisAppsOwnPrintsAreNotOffered() {
        List<SpoolerJob> offered = new ArrayList<>();
        PrintQueueWatcher watcher = watcher(offered);
        OwnPrintJobs.remember("sent-by-the-app.pdf");

        watcher.handleLine(line("Office Laser, 4", "letter.docx"));
        watcher.handleLine(line("Fiery Hold, 5", "sent-by-the-app.pdf"));

        assertTrue(offered.isEmpty());
    }

    @Test
    void sharedPrinterMatchesByItsShareName() {
        PrintQueueWatcher watcher = watcher(new ArrayList<>());

        assertTrue(watcher.isWatchedPrinter("\\\\shop-server\\Fiery Hold"));
        assertTrue(watcher.isWatchedPrinter("fiery hold"));
        assertFalse(watcher.isWatchedPrinter("Fiery Hold 2"));
    }

    private static PrintQueueWatcher watcher(List<SpoolerJob> offered) {
        return new PrintQueueWatcher(PrintQueueSettings.DISABLED, List.of("Fiery Hold"), offered::add, message -> {});
    }

    private static String line(String printerAndNumber, String document) {
        return "{\"name\":\"" + printerAndNumber.replace("\\", "\\\\") + "\",\"document\":\"" + document
                + "\",\"owner\":\"" + USER + "\",\"pages\":1,\"submitted\":\"2026-11-29T10:15:00Z\"}";
    }
}
