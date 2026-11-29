package com.chithira.fierydesk.printqueue;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Names of the jobs this app itself just gave to a printer driver (DRIVER method, DRIVER_API conversion).
 * They also pass through the Windows print queue, but they are already reported to the hub, so the
 * print-queue watcher must not offer them again. Each name is remembered for {@link #REMEMBERED_FOR}.
 */
public final class OwnPrintJobs {

    static final Duration REMEMBERED_FOR = Duration.ofMinutes(2);

    private static final Map<String, Instant> rememberedUntilByName = new ConcurrentHashMap<>();

    private OwnPrintJobs() {}

    /** Call just before handing a job with this name to a printer driver. */
    public static void remember(String jobName) {
        if (jobName == null || jobName.isBlank()) return;
        forgetExpired();
        rememberedUntilByName.put(jobName.trim(), Instant.now().plus(REMEMBERED_FOR));
    }

    /** True if this app printed a job with this document name in the last two minutes. */
    public static boolean isOwn(String documentName) {
        if (documentName == null) return false;
        Instant rememberedUntil = rememberedUntilByName.get(documentName.trim());
        return rememberedUntil != null && rememberedUntil.isAfter(Instant.now());
    }

    private static void forgetExpired() {
        Instant now = Instant.now();
        rememberedUntilByName.values().removeIf(rememberedUntil -> rememberedUntil.isBefore(now));
    }
}
