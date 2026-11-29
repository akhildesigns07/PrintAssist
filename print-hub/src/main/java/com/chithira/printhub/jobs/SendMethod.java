package com.chithira.printhub.jobs;

/** How the desktop sent the job (same names as the desktop's {@code send.method}). */
public enum SendMethod {
    /** Fiery API to the Hold queue. */
    API,
    /** Converted by the Fiery driver to PostScript, then uploaded with the API. */
    DRIVER_API,
    /** Printed through the Windows printer driver; no Fiery job id. */
    DRIVER,
    /**
     * Printed from another program (Photoshop, Word, …) and seen by the desktop in the Windows print queue.
     * Carries the Fiery job id when the desktop found the job on the Fiery; otherwise it waits for counts.
     */
    WINDOWS_QUEUE;

    /** True for the methods that always get a Fiery job id back (the Fiery API upload). */
    public boolean requiresFieryJobId() { return this == API || this == DRIVER_API; }
}
