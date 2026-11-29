package com.chithira.fierydesk.printqueue;

import com.chithira.fierydesk.fiery.JsonParser;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Optional;

/**
 * Reads the one-line JSON the print-queue PowerShell loop writes per job:
 * {@code {"name":"Fiery Hold, 12","document":"card.pdf","owner":"front1","pages":2,"submitted":"2026-11-29T10:15:00.0000000+05:30"}}.
 * {@code name} is {@code Win32_PrintJob.Name}: the printer name, a comma, then the spooler's job number.
 */
public final class SpoolerJobParser {

    /** A line the loop writes when Windows could not be asked: {@code {"error":"..."}}. */
    public record Problem(String message) {}

    private SpoolerJobParser() {}

    /** The job on this line, or empty for a line that is not a complete job. */
    public static Optional<SpoolerJob> parse(String line) {
        Optional<Map<?, ?>> fields = jsonObject(line);
        if (fields.isEmpty() || !JsonParser.text(fields.get(), "error").isEmpty()) return Optional.empty();
        String printerAndNumber = JsonParser.text(fields.get(), "name");
        int lastComma = printerAndNumber.lastIndexOf(',');
        Optional<Instant> submittedAt = instant(JsonParser.text(fields.get(), "submitted"));
        if (lastComma <= 0 || submittedAt.isEmpty()) return Optional.empty();
        return Optional.of(new SpoolerJob(
                printerAndNumber.substring(0, lastComma).trim(),
                printerAndNumber.substring(lastComma + 1).trim(),
                JsonParser.text(fields.get(), "document").trim(),
                JsonParser.text(fields.get(), "owner").trim(),
                wholeNumber(JsonParser.text(fields.get(), "pages")),
                submittedAt.get()));
    }

    /** The error message on an {@code {"error":...}} line, or empty. */
    public static Optional<Problem> problem(String line) {
        return jsonObject(line)
                .map(fields -> JsonParser.text(fields, "error"))
                .filter(message -> !message.isEmpty())
                .map(Problem::new);
    }

    private static Optional<Map<?, ?>> jsonObject(String line) {
        if (line == null || !line.trim().startsWith("{")) return Optional.empty();
        try {
            return JsonParser.parse(line) instanceof Map<?, ?> fields ? Optional.of(fields) : Optional.empty();
        } catch (RuntimeException notJson) {
            return Optional.empty();
        }
    }

    private static Optional<Instant> instant(String isoDateTime) {
        try {
            return Optional.of(OffsetDateTime.parse(isoDateTime).toInstant());
        } catch (DateTimeParseException notAnOffsetTime) {
            try {
                return Optional.of(Instant.parse(isoDateTime));
            } catch (DateTimeParseException notAnInstant) {
                return Optional.empty();
            }
        }
    }

    private static int wholeNumber(String number) {
        try {
            return (int) Double.parseDouble(number);
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }
}
