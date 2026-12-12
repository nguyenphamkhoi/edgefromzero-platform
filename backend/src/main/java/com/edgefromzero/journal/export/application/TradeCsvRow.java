package com.edgefromzero.journal.export.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Every field of one Trade as the CSV export writes it (JRN-14, decision 31): the Trade with its account, Instrument and
 * Setup names, its Exits and Tags, its Plan and checklist answers, its Review and Mistakes, and its image count. A part
 * the Trade does not have is {@code null} (a value) or empty (a list).
 */
public record TradeCsvRow(
        UUID id,
        String account,
        String accountCurrency,
        String instrument,
        String direction,
        String status,
        String timeframe,
        String setup,
        BigDecimal plannedEntry,
        BigDecimal plannedSl,
        BigDecimal plannedTp,
        BigDecimal plannedSize,
        Instant openedAt,
        BigDecimal entryPrice,
        BigDecimal size,
        BigDecimal initialSl,
        BigDecimal initialTp,
        BigDecimal finalSl,
        BigDecimal finalTp,
        List<ExitPart> exits,
        Instant closedAt,
        BigDecimal commission,
        BigDecimal swap,
        BigDecimal grossResult,
        BigDecimal netResult,
        BigDecimal initialRisk,
        BigDecimal rMultiple,
        String source,
        String positionId,
        List<String> tags,
        List<String> ruleFlags,
        String thesis,
        List<String> confluences,
        String htfContext,
        String rationale,
        String invalidation,
        Integer confidence,
        List<String> emotionsBefore,
        Integer emotionBeforeIntensity,
        List<ChecklistPart> checklist,
        String planFollowed,
        List<MistakePart> mistakes,
        List<String> emotionsAfter,
        Integer emotionAfterIntensity,
        String wentWell,
        String lesson,
        UUID lessonPostId,
        int imageCount) {

    /** One Exit: when, at which price, how much. */
    public record ExitPart(Instant exitedAt, BigDecimal price, BigDecimal size) {}

    /** One checklist answer: the item's text and {@code YES}, {@code NO} or {@code NA}. */
    public record ChecklistPart(String text, String answer) {}

    /** One Mistake of the Review with its estimated cost in R ({@code null} when not estimated). */
    public record MistakePart(String name, BigDecimal costR) {}

    /** The same Trade with its batched children (JRN-14: read per batch of at most 500 Trades). */
    public TradeCsvRow withChildren(
            List<ExitPart> exits,
            List<String> tags,
            List<ChecklistPart> checklist,
            List<MistakePart> mistakes,
            int imageCount) {
        return new TradeCsvRow(
                id,
                account,
                accountCurrency,
                instrument,
                direction,
                status,
                timeframe,
                setup,
                plannedEntry,
                plannedSl,
                plannedTp,
                plannedSize,
                openedAt,
                entryPrice,
                size,
                initialSl,
                initialTp,
                finalSl,
                finalTp,
                List.copyOf(exits),
                closedAt,
                commission,
                swap,
                grossResult,
                netResult,
                initialRisk,
                rMultiple,
                source,
                positionId,
                List.copyOf(tags),
                ruleFlags,
                thesis,
                confluences,
                htfContext,
                rationale,
                invalidation,
                confidence,
                emotionsBefore,
                emotionBeforeIntensity,
                List.copyOf(checklist),
                planFollowed,
                List.copyOf(mistakes),
                emotionsAfter,
                emotionAfterIntensity,
                wentWell,
                lesson,
                lessonPostId,
                imageCount);
    }
}
