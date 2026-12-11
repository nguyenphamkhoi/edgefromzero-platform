package com.edgefromzero.journal.trade.domain;

import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * The computed figures of a Trade (Phase 3 plan, decision 8), exact in {@link BigDecimal}, money and R with 4 decimals
 * {@code HALF_UP}:
 *
 * <ul>
 *   <li>exit result = favourable move / tick size × tick value × exit size (tick value in the account currency), unless
 *       the Exit carries its own result;
 *   <li>gross = Σ exit results; net = gross + commission + swap;
 *   <li>initial risk = |entry − initial SL| / tick size × tick value × size;
 *   <li>R = Σ (favourable move × exit size) / (|entry − initial SL| × size), null without an initial SL or when it equals
 *       the entry: from prices only, the same for imported and manual Trades.
 * </ul>
 */
public final class TradeResults {

    public static final int SCALE = 4;

    private static final BigDecimal MONEY_LIMIT = new BigDecimal("1000000000000000"); // NUMERIC(19,4)
    private static final BigDecimal R_LIMIT = new BigDecimal("1000000"); // NUMERIC(10,4)

    private TradeResults() {}

    /** The money result of one exit, computed from the prices. */
    public static BigDecimal exitResult(
            Direction direction,
            BigDecimal entryPrice,
            BigDecimal exitPrice,
            BigDecimal exitSize,
            InstrumentSpec instrument) {
        var amount = direction
                .favourableMove(entryPrice, exitPrice)
                .multiply(instrument.tickValue())
                .multiply(exitSize);
        return money("An exit result", amount.divide(instrument.tickSize(), SCALE, RoundingMode.HALF_UP));
    }

    /** The money at risk at the entry; null without an initial SL. */
    public static BigDecimal initialRisk(
            BigDecimal entryPrice, BigDecimal initialSl, BigDecimal size, InstrumentSpec instrument) {
        if (initialSl == null) {
            return null;
        }
        var amount = entryPrice
                .subtract(initialSl)
                .abs()
                .multiply(instrument.tickValue())
                .multiply(size);
        return money("The initial risk", amount.divide(instrument.tickSize(), SCALE, RoundingMode.HALF_UP));
    }

    /** The R-multiple of the Exits; null without an initial SL or when it equals the entry. */
    public static BigDecimal rMultiple(
            Direction direction, BigDecimal entryPrice, BigDecimal initialSl, BigDecimal size, List<Exit> exits) {
        if (initialSl == null || initialSl.compareTo(entryPrice) == 0) {
            return null;
        }
        var gained = BigDecimal.ZERO;
        for (var exit : exits) {
            gained = gained.add(
                    direction.favourableMove(entryPrice, exit.price()).multiply(exit.size()));
        }
        var risked = entryPrice.subtract(initialSl).abs().multiply(size);
        var r = gained.divide(risked, SCALE, RoundingMode.HALF_UP);
        if (r.abs().compareTo(R_LIMIT) >= 0) {
            throw new TradeRejectedException("The R-multiple of this trade is out of range; check the initial SL.");
        }
        return r;
    }

    /**
     * The figures of a Trade with {@code execution} and {@code exits}: the gross and net result and the R-multiple only
     * once it is closed ({@code closed}), the initial risk as soon as it has an entry with an initial SL.
     */
    public static TradeFigures of(
            Direction direction,
            Execution execution,
            List<Exit> exits,
            boolean closed,
            BigDecimal commission,
            BigDecimal swap,
            InstrumentSpec instrument) {
        var risk = initialRisk(execution.entryPrice(), execution.initialSl(), execution.size(), instrument);
        if (!closed) {
            return new TradeFigures(null, null, risk, null);
        }
        var gross = BigDecimal.ZERO.setScale(SCALE);
        for (var exit : exits) {
            gross = gross.add(exit.result());
        }
        gross = money("The gross result", gross);
        var net = money("The net result", gross.add(commission).add(swap).setScale(SCALE, RoundingMode.HALF_UP));
        var r = rMultiple(direction, execution.entryPrice(), execution.initialSl(), execution.size(), exits);
        return new TradeFigures(gross, net, risk, r);
    }

    private static BigDecimal money(String what, BigDecimal value) {
        if (value.abs().compareTo(MONEY_LIMIT) >= 0) {
            throw new TradeRejectedException(what + " of this trade is out of range; check the prices and sizes.");
        }
        return value;
    }
}
