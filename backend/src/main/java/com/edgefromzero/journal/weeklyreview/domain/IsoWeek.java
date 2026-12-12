package com.edgefromzero.journal.weeklyreview.domain;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * An ISO-8601 week ({@code yyyy-Www}, {@code 2026-W50}): weeks start on Monday and week 1 is the one holding the year's
 * first Thursday, so a year has 52 or 53 weeks and the days around New Year may belong to the other year's week
 * (2026-W53 runs from 2026-12-28 to 2027-01-03). A Weekly review's week runs from its Monday 00:00 to the next Monday
 * 00:00 in the Member's time zone (JRN-11).
 */
public record IsoWeek(int year, int week) implements Comparable<IsoWeek> {

    /** When the job creates the previous week's review: this local time on Monday (Phase 3 plan decision 25). */
    public static final LocalTime DUE_AT = LocalTime.of(6, 0);

    private static final Pattern FORMAT = Pattern.compile("(\\d{4})-W(\\d{2})");

    public IsoWeek {
        if (year < 1000 || year > 9999) {
            throw new IllegalArgumentException("An ISO week's year has four digits");
        }
        if (week < 1 || week > weeksIn(year)) {
            throw new IllegalArgumentException(year + " has no ISO week " + week);
        }
    }

    /** The week of {@code text} ({@code yyyy-Www}); empty when malformed or when the year has no such week. */
    public static Optional<IsoWeek> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        var match = FORMAT.matcher(text);
        if (!match.matches()) {
            return Optional.empty();
        }
        var year = Integer.parseInt(match.group(1));
        var week = Integer.parseInt(match.group(2));
        if (year < 1000 || week < 1 || week > weeksIn(year)) {
            return Optional.empty();
        }
        return Optional.of(new IsoWeek(year, week));
    }

    /** The week holding {@code date}. */
    public static IsoWeek of(LocalDate date) {
        return new IsoWeek(date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }

    /** The week holding {@code instant} in {@code zone}. */
    public static IsoWeek at(Instant instant, ZoneId zone) {
        return of(instant.atZone(zone).toLocalDate());
    }

    /**
     * The week whose review is due at {@code now} in {@code zone}: the previous week once the local time has passed
     * Monday {@link #DUE_AT} of the current week; empty before (Monday night, the previous week's review waits).
     */
    public static Optional<IsoWeek> dueAt(Instant now, ZoneId zone) {
        var current = at(now, zone);
        var dueFrom = current.monday().atTime(DUE_AT).atZone(zone).toInstant();
        return now.isBefore(dueFrom) ? Optional.empty() : Optional.of(current.previous());
    }

    /** The number of ISO weeks of {@code year} (52 or 53). */
    public static int weeksIn(int year) {
        return LocalDate.of(year, 12, 28).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR); // 28 December is in the last week
    }

    /** The week's Monday. */
    public LocalDate monday() {
        return LocalDate.of(year, 1, 4)
                .with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** The week's first instant in {@code zone}: Monday 00:00 (or the zone's first moment of that day). */
    public Instant start(ZoneId zone) {
        return monday().atStartOfDay(zone).toInstant();
    }

    /** The first instant after the week in {@code zone}: the next Monday 00:00 (exclusive bound). */
    public Instant end(ZoneId zone) {
        return monday().plusWeeks(1).atStartOfDay(zone).toInstant();
    }

    /** True once the week is over in {@code zone} at {@code now}. */
    public boolean endedAt(Instant now, ZoneId zone) {
        return !now.isBefore(end(zone));
    }

    public IsoWeek previous() {
        return of(monday().minusWeeks(1));
    }

    @Override
    public int compareTo(IsoWeek other) {
        Objects.requireNonNull(other, "other");
        return year != other.year ? Integer.compare(year, other.year) : Integer.compare(week, other.week);
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%04d-W%02d", year, week);
    }
}
