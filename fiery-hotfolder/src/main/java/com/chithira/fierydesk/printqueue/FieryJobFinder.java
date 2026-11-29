package com.chithira.fierydesk.printqueue;

import com.chithira.fierydesk.core.AppConfig.PrintQueueSettings;
import com.chithira.fierydesk.fiery.JsonParser;
import com.chithira.fierydesk.fiery.Paper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Finds, on the Fiery, the job that a print seen in the Windows print queue became: the newest job whose title
 * matches the document name and that no earlier print has claimed. Programs often add a prefix to the title
 * ("Microsoft Word - card.docx"), so a title that contains the other also matches. The job's paper, copies and
 * duplex are read with the field names from {@link PrintQueueSettings} (not yet confirmed on the real Fiery).
 */
public final class FieryJobFinder {

    /** Where the Fiery's job list comes from ({@code FieryClient::listJobs}; a fake in tests). */
    @FunctionalInterface
    public interface JobListSource {
        String listJobs() throws IOException, InterruptedException;
    }

    static final Duration RETRY_INTERVAL = Duration.ofSeconds(3);

    private final JobListSource jobListSource;
    private final Function<String, Optional<Paper>> paperById;
    private final Set<String> claimedFieryJobIds = ConcurrentHashMap.newKeySet();
    private volatile PrintQueueSettings settings;

    public FieryJobFinder(JobListSource jobListSource, Function<String, Optional<Paper>> paperById,
                          PrintQueueSettings settings) {
        this.jobListSource = jobListSource;
        this.paperById = paperById;
        this.settings = settings;
    }

    public void reconfigure(PrintQueueSettings newSettings) { this.settings = newSettings; }

    /**
     * Asks the Fiery every {@link #RETRY_INTERVAL} until the job shows up or {@code fiery-match-seconds} pass.
     * Never throws for a Fiery problem: the print is then reported without a Fiery job id.
     */
    public Optional<FieryJobMatch> waitForJob(String documentName) throws InterruptedException {
        Instant giveUpAt = Instant.now().plus(settings.fieryMatchTimeout());
        while (true) {
            Optional<FieryJobMatch> match = findOnce(documentName);
            if (match.isPresent() || !Instant.now().plus(RETRY_INTERVAL).isBefore(giveUpAt)) return match;
            Thread.sleep(RETRY_INTERVAL.toMillis());
        }
    }

    /** One look at the Fiery's job list; a found job is claimed so the next print never gets it too. */
    Optional<FieryJobMatch> findOnce(String documentName) throws InterruptedException {
        try {
            Optional<FieryJobMatch> match = pickNewestUnclaimed(jobItems(jobListSource.listJobs()), documentName);
            match.ifPresent(found -> claimedFieryJobIds.add(found.fieryJobId()));
            return match;
        } catch (IOException | RuntimeException fieryProblem) {
            return Optional.empty();
        }
    }

    private Optional<FieryJobMatch> pickNewestUnclaimed(List<Map<?, ?>> jobItems, String documentName) {
        Map<?, ?> newest = null;
        for (Map<?, ?> jobItem : jobItems) {
            String fieryJobId = JsonParser.text(jobItem, "id");
            if (fieryJobId.isEmpty() || claimedFieryJobIds.contains(fieryJobId)) continue;
            if (!titlesMatch(JsonParser.text(jobItem, settings.titleField()), documentName)) continue;
            if (newest == null || isNewer(fieryJobId, JsonParser.text(newest, "id"))) newest = jobItem;
        }
        return Optional.ofNullable(newest).map(this::toMatch);
    }

    private FieryJobMatch toMatch(Map<?, ?> jobItem) {
        String paperId = blankToNull(JsonParser.text(jobItem, settings.paperIdField()));
        String paperName = blankToNull(JsonParser.text(jobItem, settings.paperNameField()));
        if (paperName == null && paperId != null) paperName = paperById.apply(paperId).map(Paper::name).orElse(null);
        return new FieryJobMatch(JsonParser.text(jobItem, "id"), paperId, paperName,
                Math.max(1, wholeNumber(JsonParser.text(jobItem, settings.copiesField()))),
                "true".equalsIgnoreCase(JsonParser.text(jobItem, settings.duplexField()).trim()));
    }

    /** Same title ignoring case, or one contains the other (a program's prefix, a driver's suffix). */
    static boolean titlesMatch(String fieryTitle, String documentName) {
        String title = normalised(fieryTitle);
        String document = normalised(documentName);
        if (title.isEmpty() || document.isEmpty()) return false;
        return title.equals(document) || title.contains(document) || document.contains(title);
    }

    /** Fiery job ids are numbers that grow; when they are not numbers the later item in the list wins. */
    private static boolean isNewer(String fieryJobId, String newestSoFar) {
        try {
            return Long.parseLong(fieryJobId) > Long.parseLong(newestSoFar);
        } catch (NumberFormatException notNumbers) {
            return true;
        }
    }

    /** The job items in {@code {"data":{"items":[...]}}}, {@code {"items":[...]}} or a bare list. */
    static List<Map<?, ?>> jobItems(String listJson) {
        Object parsed = JsonParser.parse(listJson);
        if (parsed instanceof Map<?, ?> top && top.get("data") instanceof Map<?, ?> data) parsed = data;
        if (parsed instanceof Map<?, ?> container) parsed = container.get("items");
        List<Map<?, ?>> jobItems = new ArrayList<>();
        if (parsed instanceof List<?> list) {
            for (Object item : list) if (item instanceof Map<?, ?> jobItem) jobItems.add(jobItem);
        }
        return jobItems;
    }

    private static String normalised(String text) { return text == null ? "" : text.trim().toLowerCase(Locale.ROOT); }

    private static String blankToNull(String text) { return text == null || text.isBlank() ? null : text.trim(); }

    private static int wholeNumber(String number) {
        try {
            return (int) Double.parseDouble(number.trim());
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }
}
