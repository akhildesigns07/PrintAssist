package com.chithira.fierydesk.printqueue;

import java.time.Instant;

/**
 * One print job seen in the Windows print queue (a {@code Win32_PrintJob}), e.g. a card printed from Photoshop
 * to the Fiery printer.
 *
 * @param printerName  Windows printer name, e.g. "Fiery Hold" or "\\server\Fiery Hold"
 * @param spoolJobId   the spooler's number for the job on that printer (reused by Windows later)
 * @param documentName the title the program gave the job, usually the file name
 * @param owner        Windows user who printed it
 * @param totalPages   pages the spooler counted so far (0 while still spooling)
 * @param submittedAt  when Windows received the job
 */
public record SpoolerJob(String printerName, String spoolJobId, String documentName, String owner,
                         int totalPages, Instant submittedAt) {

    /** Identifies this job across polls: Windows reuses job numbers, so the submit time is part of it. */
    public String identity() { return printerName + "|" + spoolJobId + "|" + submittedAt; }
}
