package com.edgefromzero.journal.mistake.domain;

import com.edgefromzero.journal.money.domain.Decimals;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/**
 * One Mistake marked on a Trade with its estimated cost in R: null (not estimated) or 0 to 100 with at most 4 decimals
 * ({@code trade_mistakes.cost_r NUMERIC(10,4)}).
 */
public record ChosenMistake(UUID mistakeId, BigDecimal costR) {

    public static final int MAX_PER_TRADE = 20;
    public static final BigDecimal COST_MAX = BigDecimal.valueOf(100);

    /** The checked choice; a missing id or a cost out of range is a {@link MistakeRejectedException}. */
    public static ChosenMistake of(UUID mistakeId, String costR) {
        if (mistakeId == null) {
            throw new MistakeRejectedException("Each item needs a mistakeId.");
        }
        return new ChosenMistake(mistakeId, cost(costR));
    }

    /** At most {@value #MAX_PER_TRADE} choices, each Mistake once. */
    public static List<ChosenMistake> checked(List<ChosenMistake> choices) {
        if (choices.size() > MAX_PER_TRADE) {
            throw new MistakeRejectedException("A trade can have at most " + MAX_PER_TRADE + " mistakes.");
        }
        var seen = new HashSet<UUID>();
        for (var choice : choices) {
            if (!seen.add(choice.mistakeId())) {
                throw new MistakeRejectedException("A mistake can be marked once per trade.");
            }
        }
        return List.copyOf(choices);
    }

    private static BigDecimal cost(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        BigDecimal value;
        try {
            value = Decimals.parse("costR", raw, 3, 4);
        } catch (IllegalArgumentException rejected) {
            throw new MistakeRejectedException(rejected.getMessage());
        }
        if (value.signum() < 0 || value.compareTo(COST_MAX) > 0) {
            throw new MistakeRejectedException("costR must be 0 to 100.");
        }
        return value;
    }
}
