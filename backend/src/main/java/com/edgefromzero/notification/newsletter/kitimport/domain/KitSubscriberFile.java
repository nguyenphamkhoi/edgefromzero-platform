package com.edgefromzero.notification.newsletter.kitimport.domain;

import com.edgefromzero.notification.newsletter.domain.NewsletterAddress;
import com.edgefromzero.notification.newsletter.kitimport.domain.KitImportRejectedException.Reason;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * A Kit subscriber export read into what the import would store (MIG-04, Phase 4 plan decision 16). Columns are found by
 * header name, case, spaces, {@code _} and {@code -} ignored: email ({@code email}, {@code email_address}), status
 * ({@code status}, {@code state}), date ({@code created_at}, {@code subscribed_at}); every other column (first names
 * included) is ignored. Rows with the same address are merged into one, {@code UNSUBSCRIBED} winning and the earliest
 * date kept. Pure: the addresses never leave this object except as {@link KitSubscriber}s, whose {@code toString} hides
 * them.
 *
 * @param rows the data rows of the file (the header and blank lines not counted)
 * @param subscribers one entry per distinct address to import, in file order
 * @param skippedUnconfirmed rows never confirmed in Kit ({@code unconfirmed}, {@code pending})
 * @param duplicatesMerged rows merged into an earlier row of the same address
 * @param refusedCount every refused row
 * @param refused the first {@link #MAX_REFUSED} refused rows, by line
 */
public record KitSubscriberFile(
        int rows,
        List<KitSubscriber> subscribers,
        int skippedUnconfirmed,
        int duplicatesMerged,
        int refusedCount,
        List<RefusedRow> refused) {

    public static final int MAX_ROWS = 50_000;
    public static final int MAX_REFUSED = 200;
    private static final int MAX_SHOWN_VALUE = 40;

    private static final Set<String> EMAIL = Set.of("email", "emailaddress");
    private static final Set<String> STATUS = Set.of("status", "state");
    private static final Set<String> DATE = Set.of("createdat", "subscribedat");

    public KitSubscriberFile {
        subscribers = List.copyOf(subscribers);
        refused = List.copyOf(refused);
    }

    /** One address to import with its state and Kit's date (null when absent or not an ISO date). */
    public record KitSubscriber(NewsletterAddress address, KitStatus status, Instant kitDate) {

        @Override
        public String toString() {
            return "KitSubscriber[status=" + status + "]";
        }
    }

    /** A row the import cannot take: its line in the file and why, never its address. */
    public record RefusedRow(int line, String reason) {}

    /**
     * Reads the export. {@code assumeConfirmed} reads every row as {@code CONFIRMED} when the file has no status column
     * (an "active subscribers" export); a status column, when present, is always read.
     *
     * @throws KitImportRejectedException not a CSV, no email column, no status column without {@code assumeConfirmed}
     *     ({@link Reason#INVALID}), more than {@link #MAX_ROWS} data rows ({@link Reason#TOO_LARGE})
     */
    public static KitSubscriberFile read(byte[] content, boolean assumeConfirmed) {
        var records = KitCsvReader.read(content);
        var header = records.get(0).fields();
        var email = column(header, EMAIL);
        var status = column(header, STATUS);
        var date = column(header, DATE);
        if (email < 0) {
            throw new KitImportRejectedException(
                    Reason.INVALID, "The file has no email column (email or email_address) in its first line.");
        }
        if (status < 0 && !assumeConfirmed) {
            throw new KitImportRejectedException(
                    Reason.INVALID,
                    "The file has no status column (status or state); tick \"assume confirmed\" for an export of"
                            + " active subscribers only.");
        }
        var rows = records.size() - 1;
        if (rows > MAX_ROWS) {
            throw new KitImportRejectedException(
                    Reason.TOO_LARGE, "The file has more than " + MAX_ROWS + " rows; import it in parts.");
        }
        var merged = new LinkedHashMap<String, KitSubscriber>();
        var refused = new ArrayList<RefusedRow>();
        var refusedCount = 0;
        var skipped = 0;
        var duplicates = 0;
        for (var record : records.subList(1, records.size())) {
            var fields = record.fields();
            var refusal = Optional.<String>empty();
            var emailValue = field(fields, email);
            var address = NewsletterAddress.parse(emailValue);
            var kitStatus = KitStatus.CONFIRMED;
            if (emailValue.isBlank()) {
                refusal = Optional.of("The email address is missing.");
            } else if (address.isEmpty()) {
                refusal = Optional.of("The email address is not valid.");
            } else if (status >= 0) {
                var value = field(fields, status);
                var parsed = KitStatus.parse(value);
                if (value.isBlank()) {
                    refusal = Optional.of("The status is missing.");
                } else if (parsed.isEmpty()) {
                    refusal = Optional.of(unknownStatus(value));
                } else {
                    kitStatus = parsed.get();
                }
            }
            if (refusal.isPresent()) {
                refusedCount++;
                if (refused.size() < MAX_REFUSED) {
                    refused.add(new RefusedRow(record.line(), refusal.get()));
                }
                continue;
            }
            if (kitStatus == KitStatus.SKIPPED) {
                skipped++;
                continue;
            }
            var row = new KitSubscriber(
                    address.get(),
                    kitStatus,
                    date < 0 ? null : parseDate(field(fields, date)).orElse(null));
            var earlier = merged.putIfAbsent(row.address().value(), row);
            if (earlier != null) {
                duplicates++;
                merged.put(row.address().value(), merge(earlier, row));
            }
        }
        return new KitSubscriberFile(
                rows, new ArrayList<>(merged.values()), skipped, duplicates, refusedCount, refused);
    }

    /**
     * Kit's date as an instant: an ISO date-time with an offset or {@code Z}, without one (UTC), with a space for
     * {@code T} or a trailing {@code UTC}, or an ISO date (midnight UTC); empty for anything else.
     */
    public static Optional<Instant> parseDate(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        var text = value.trim();
        if (text.toUpperCase(Locale.ROOT).endsWith(" UTC")) {
            text = text.substring(0, text.length() - 4).trim() + "Z";
        }
        if (text.length() > 10 && text.charAt(10) == ' ') {
            text = text.substring(0, 10) + "T" + text.substring(11);
        }
        try {
            return Optional.of(OffsetDateTime.parse(text).toInstant());
        } catch (DateTimeParseException ignored) {
            // not with an offset; try the next form
        }
        try {
            return Optional.of(LocalDateTime.parse(text).toInstant(ZoneOffset.UTC));
        } catch (DateTimeParseException ignored) {
            // not a local date-time; try the next form
        }
        try {
            return Optional.of(
                    LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant());
        } catch (DateTimeParseException ignored) {
            return Optional.empty();
        }
    }

    private static KitSubscriber merge(KitSubscriber earlier, KitSubscriber later) {
        var status = earlier.status() == KitStatus.UNSUBSCRIBED || later.status() == KitStatus.UNSUBSCRIBED
                ? KitStatus.UNSUBSCRIBED
                : KitStatus.CONFIRMED;
        Instant date;
        if (earlier.kitDate() == null) {
            date = later.kitDate();
        } else if (later.kitDate() == null) {
            date = earlier.kitDate();
        } else {
            date = earlier.kitDate().isBefore(later.kitDate()) ? earlier.kitDate() : later.kitDate();
        }
        return new KitSubscriber(earlier.address(), status, date);
    }

    /** The index of the first header whose normalised name is one of {@code names}, or -1. */
    private static int column(List<String> header, Set<String> names) {
        for (var i = 0; i < header.size(); i++) {
            if (names.contains(normalise(header.get(i)))) {
                return i;
            }
        }
        return -1;
    }

    static String normalise(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[\\s_-]", "");
    }

    private static String field(List<String> fields, int index) {
        return index < fields.size() ? fields.get(index).trim() : "";
    }

    /** The reason for an unknown status; the value is shown only when it is short and cannot be an address. */
    private static String unknownStatus(String value) {
        var shown = value.trim();
        if (shown.length() > MAX_SHOWN_VALUE
                || shown.contains("@")
                || shown.chars().anyMatch(Character::isISOControl)) {
            return "The status is not one the import knows.";
        }
        return "The status \"" + shown + "\" is not one the import knows.";
    }
}
