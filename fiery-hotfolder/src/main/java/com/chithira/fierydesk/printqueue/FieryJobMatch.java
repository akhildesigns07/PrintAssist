package com.chithira.fierydesk.printqueue;

/**
 * The job on the Fiery that belongs to a print seen in the Windows print queue.
 *
 * @param fieryJobId the Fiery's job id (the hub follows the job with it)
 * @param paperId    Paper Catalog id (pcmid), or null
 * @param paperName  paper name, or null
 * @param copies     copies the job asks for (at least 1)
 * @param duplex     two-sided
 */
public record FieryJobMatch(String fieryJobId, String paperId, String paperName, int copies, boolean duplex) {

    /** "Fiery job 123 · 300gsm Art Card" for the popup and the log. */
    public String summary() {
        return "Fiery job " + fieryJobId + (paperName == null ? "" : " · " + paperName);
    }
}
