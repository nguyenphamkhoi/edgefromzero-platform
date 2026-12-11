package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.mistake.domain.ChosenMistake;
import com.edgefromzero.journal.mistake.domain.Mistake;
import com.edgefromzero.journal.mistake.domain.MistakeRejectedException;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-09: the Mistakes marked on a Trade, each with its estimated cost in R. {@link #replace} is the one application
 * method that writes {@code trade_mistakes}; JRN-08's review calls it inside its own transaction (it joins it). Any
 * Trade status. Another Member's Trade or Mistake answers {@code 404}, whatever the caller's roles.
 */
@Service
public class TradeMistakes {

    private final TradeMistakeStore tradeMistakes;
    private final MistakeStore mistakes;
    private final Clock clock;

    public TradeMistakes(TradeMistakeStore tradeMistakes, MistakeStore mistakes, Clock clock) {
        this.tradeMistakes = tradeMistakes;
        this.mistakes = mistakes;
        this.clock = clock;
    }

    /** The Mistakes on the caller's Trade by group, then name; {@code 404 TRADE_NOT_FOUND} for any other Trade. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public List<TradeMistakeView> listTradeMistakes(UUID member, UUID tradeId) {
        if (!tradeMistakes.tradeExists(member, tradeId)) {
            throw tradeNotFound();
        }
        return tradeMistakes.ofTrade(member, tradeId);
    }

    /**
     * Makes {@code items} the Trade's Mistakes: at most 20, each once, each cost null or 0–100 R with at most 4 decimals
     * ({@code 400}); every Mistake the caller's own ({@code 404 MISTAKE_NOT_FOUND}); a retired one only when the Trade
     * already has it ({@code 409 MISTAKE_RETIRED}). Replacements of one Trade run one after the other (the Trade row is
     * locked), and a Mistake being merged or retired at the same moment is read after that change commits.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public List<TradeMistakeView> replace(UUID member, UUID tradeId, List<TradeMistakeItem> items) {
        var choices = choices(items);
        if (!tradeMistakes.lockTrade(member, tradeId)) {
            throw tradeNotFound();
        }
        var ids = choices.stream().map(ChosenMistake::mistakeId).toList();
        var found = ids.isEmpty() ? List.<Mistake>of() : mistakes.readShared(member, ids);
        if (found.size() != ids.size()) {
            throw MyMistakes.notFound();
        }
        var current = tradeMistakes.mistakeIdsOf(member, tradeId);
        for (var mistake : found) {
            if (mistake.retired() && !current.contains(mistake.id())) {
                throw new BusinessException(
                        MistakeErrorCode.MISTAKE_RETIRED,
                        "“" + mistake.details().name() + "” is retired and cannot be added to a trade.");
            }
        }
        tradeMistakes.replace(member, tradeId, choices, clock.instant());
        return tradeMistakes.ofTrade(member, tradeId);
    }

    private static List<ChosenMistake> choices(List<TradeMistakeItem> items) {
        try {
            var choices = new ArrayList<ChosenMistake>(items.size());
            for (var item : items) {
                choices.add(ChosenMistake.of(item.mistakeId(), item.costR()));
            }
            return ChosenMistake.checked(choices);
        } catch (MistakeRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    private static BusinessException tradeNotFound() {
        return new BusinessException(TradeErrorCode.TRADE_NOT_FOUND, "Trade not found.");
    }
}
