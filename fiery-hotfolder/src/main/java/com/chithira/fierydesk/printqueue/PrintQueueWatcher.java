package com.chithira.fierydesk.printqueue;

import com.chithira.fierydesk.core.AppConfig.PrintQueueSettings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Watches the Windows print queue for prints sent from other programs to the Fiery printer(s).
 * One long-running PowerShell process reads {@code Win32_PrintJob} every {@code print-queue.poll-millis} and
 * writes one JSON line per job; this class reads those lines and passes on each new job once, if it is on a
 * watched printer, printed by this Windows user (when {@code only-my-jobs}) and not printed by this app itself
 * ({@link OwnPrintJobs}). If PowerShell stops, it is started again after {@link #RESTART_DELAY}.
 * Does nothing on other systems than Windows.
 */
public final class PrintQueueWatcher implements AutoCloseable {

    static final Duration RESTART_DELAY = Duration.ofSeconds(5);
    private static final int REMEMBERED_JOBS = 500;

    private final PrintQueueSettings settings;
    private final List<String> watchedPrinters;
    private final Consumer<SpoolerJob> onNewJob;
    private final Consumer<String> onError;
    private final String windowsUser = System.getProperty("user.name", "");
    /** Jobs already passed on (or ignored), oldest dropped first. */
    private final Map<String, Boolean> seenJobIdentities = new LinkedHashMap<>(16, 0.75f, false) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) { return size() > REMEMBERED_JOBS; }
    };
    private volatile boolean closed;
    private volatile Process powerShell;
    private Thread readerThread;

    public PrintQueueWatcher(PrintQueueSettings settings, List<String> watchedPrinters,
                             Consumer<SpoolerJob> onNewJob, Consumer<String> onError) {
        this.settings = settings;
        this.watchedPrinters = watchedPrinters;
        this.onNewJob = onNewJob;
        this.onError = onError;
    }

    /** True on Windows, the only system with a print queue to watch. */
    public static boolean isSupported() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    public void start() {
        if (!isSupported() || watchedPrinters.isEmpty()) return;
        readerThread = new Thread(this::keepReading, "print-queue-watcher");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    @Override
    public void close() {
        closed = true;
        Process running = powerShell;
        if (running != null) running.destroy();
        if (readerThread != null) readerThread.interrupt();
    }

    private void keepReading() {
        while (!closed) {
            try {
                readUntilPowerShellStops();
            } catch (IOException e) {
                if (!closed) onError.accept("Print queue not readable: " + e.getMessage());
            }
            if (closed) return;
            try {
                Thread.sleep(RESTART_DELAY.toMillis());
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void readUntilPowerShellStops() throws IOException {
        powerShell = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-EncodedCommand", encodedScript()).redirectErrorStream(true).start();
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(powerShell.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (!closed && (line = lines.readLine()) != null) handleLine(line);
        } finally {
            powerShell.destroy();
        }
    }

    void handleLine(String line) {
        SpoolerJobParser.problem(line).ifPresent(problem -> onError.accept("Print queue: " + problem.message()));
        SpoolerJobParser.parse(line).filter(this::isFirstSighting).filter(this::shouldOffer).ifPresent(onNewJob);
    }

    private boolean isFirstSighting(SpoolerJob job) {
        return seenJobIdentities.put(job.identity(), Boolean.TRUE) == null;
    }

    private boolean shouldOffer(SpoolerJob job) {
        return isWatchedPrinter(job.printerName())
                && (!settings.onlyMyJobs() || windowsUser.equalsIgnoreCase(job.owner()))
                && !OwnPrintJobs.isOwn(job.documentName());
    }

    /** "Fiery Hold" also matches a shared printer "\\server\Fiery Hold". */
    boolean isWatchedPrinter(String printerName) {
        String shareName = printerName.substring(printerName.lastIndexOf('\\') + 1);
        return watchedPrinters.stream().anyMatch(watched -> watched.equalsIgnoreCase(printerName)
                || watched.equalsIgnoreCase(shareName));
    }

    /** The PowerShell loop, base64 UTF-16 as {@code -EncodedCommand} wants it (no quoting problems). */
    private String encodedScript() {
        String script = """
                [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                while ($true) {
                  try {
                    Get-CimInstance -ClassName Win32_PrintJob -ErrorAction Stop | Where-Object { $_.TimeSubmitted } | ForEach-Object {
                      [pscustomobject]@{ name = $_.Name; document = $_.Document; owner = $_.Owner;
                                         pages = $_.TotalPages; submitted = $_.TimeSubmitted.ToString('o') } | ConvertTo-Json -Compress
                    }
                  } catch {
                    [pscustomobject]@{ error = $_.Exception.Message } | ConvertTo-Json -Compress
                  }
                  [Console]::Out.Flush()
                  Start-Sleep -Milliseconds %d
                }
                """.formatted(settings.pollInterval().toMillis());
        return Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
    }
}
