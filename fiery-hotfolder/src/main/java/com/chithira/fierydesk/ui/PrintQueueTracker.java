package com.chithira.fierydesk.ui;

import com.chithira.fierydesk.core.AppConfig;
import com.chithira.fierydesk.core.PaperCatalog;
import com.chithira.fierydesk.fiery.FieryClient;
import com.chithira.fierydesk.hub.HubConnection;
import com.chithira.fierydesk.hub.JobReport;
import com.chithira.fierydesk.printqueue.FieryJobFinder;
import com.chithira.fierydesk.printqueue.FieryJobMatch;
import com.chithira.fierydesk.printqueue.PrintQueueWatcher;
import com.chithira.fierydesk.printqueue.SpoolerJob;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Prints from other programs: for each new job in the watched Windows print queue it opens a
 * {@link PrintQueueJobDialog} and, at the same time, looks for the job on the Fiery ({@link FieryJobFinder}).
 * When staff have answered and the lookup is done, the job is reported to the hub through the outbox like
 * every other job; from there the hub follows it on the Fiery as usual.
 */
final class PrintQueueTracker {

    /** What the main window shows in its job log. */
    interface Listener {
        void detected(SpoolerJob printed);
        void reported(SpoolerJob printed, String fieryJobId, String details);
        void problem(String message);
    }

    /** A print whose popup is open or whose Fiery lookup is still running. */
    private record OpenPrint(SpoolerJob printed, PrintQueueJobDialog dialog,
                             CompletableFuture<Optional<FieryJobMatch>> fieryLookup, AtomicBoolean reported) {}

    private static final int STACK_OFFSET_PIXELS = 28;

    private final HubConnection hub;
    private final Image icon;
    private final Listener listener;
    private final FieryJobFinder finder;
    private final ExecutorService fieryLookups = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<SpoolerJob, OpenPrint> openPrints = new ConcurrentHashMap<>();
    private PrintQueueWatcher watcher;

    PrintQueueTracker(HubConnection hub, Supplier<FieryClient> currentFiery, PaperCatalog catalog, Image icon,
                      Listener listener) {
        this.hub = hub;
        this.icon = icon;
        this.listener = listener;
        this.finder = new FieryJobFinder(() -> currentFiery.get().listJobs(), catalog::byId,
                AppConfig.PrintQueueSettings.DISABLED);
    }

    /** Starts (or restarts, after "Reload config") watching with these settings. Needs the Print Hub. */
    void start(AppConfig config) {
        stop();
        finder.reconfigure(config.printQueue);
        if (!config.printQueue.enabled() || !config.hub.isConfigured()) return;
        if (!PrintQueueWatcher.isSupported()) {
            listener.problem("Watching the print queue works on Windows only");
            return;
        }
        List<String> printers = config.printQueue.watchedPrinters(config.driverPrinterName);
        watcher = new PrintQueueWatcher(config.printQueue, printers,
                printed -> SwingUtilities.invokeLater(() -> open(printed)),
                message -> SwingUtilities.invokeLater(() -> listener.problem(message)));
        watcher.start();
    }

    void stop() {
        if (watcher != null) watcher.close();
        watcher = null;
    }

    /** App exit: every print not yet reported is reported now with what is known, so none is lost. */
    void stopAndReportOpenPrints() {
        stop();
        for (OpenPrint open : openPrints.values()) {
            open.dialog().finishWithoutCustomer();
            PrintQueueJobDialog.Answer answer = open.dialog().answer().join();
            report(open, answer, open.fieryLookup().getNow(Optional.empty()));
        }
        fieryLookups.shutdownNow();
    }

    private void open(SpoolerJob printed) {
        PrintQueueJobDialog dialog = new PrintQueueJobDialog(printed, hub, icon);
        CompletableFuture<Optional<FieryJobMatch>> fieryLookup =
                CompletableFuture.supplyAsync(() -> lookUpOnFiery(printed), fieryLookups);
        OpenPrint open = new OpenPrint(printed, dialog, fieryLookup, new AtomicBoolean());
        openPrints.put(printed, open);
        listener.detected(printed);

        fieryLookup.thenAccept(match -> SwingUtilities.invokeLater(() -> dialog.showFieryResult(match)));
        dialog.answer().thenCombine(fieryLookup, (answer, match) -> {
            report(open, answer, match);
            return answer;
        });
        showStacked(dialog);
    }

    private Optional<FieryJobMatch> lookUpOnFiery(SpoolerJob printed) {
        try {
            return finder.waitForJob(printed.documentName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();        // app closing: reported without a Fiery job id
        }
    }

    /** Reports once, whichever comes first: the normal path or the app closing. */
    private void report(OpenPrint open, PrintQueueJobDialog.Answer answer, Optional<FieryJobMatch> match) {
        if (!open.reported().compareAndSet(false, true)) return;
        openPrints.remove(open.printed());
        hub.report(JobReport.windowsQueue(open.printed(), match, answer.fileName(), answer.customer()));
        String customerText = answer.customer() == null ? "no customer" : answer.customer().toString();
        String fieryText = match.map(FieryJobMatch::summary).orElse("not found on the Fiery");
        String fieryJobId = match.map(FieryJobMatch::fieryJobId).orElse("");
        SwingUtilities.invokeLater(() -> listener.reported(open.printed(), fieryJobId,
                "From " + open.printed().printerName() + " – " + customerText + " – " + fieryText));
    }

    /** Several prints at once: each popup a little lower and to the right of the one before. */
    private void showStacked(PrintQueueJobDialog dialog) {
        dialog.setLocationRelativeTo(null);
        int offset = STACK_OFFSET_PIXELS * ((openPrints.size() - 1) % 8);
        dialog.setLocation(dialog.getX() + offset, dialog.getY() + offset);
        dialog.setVisible(true);
        dialog.toFront();
    }
}
