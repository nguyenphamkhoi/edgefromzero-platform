package com.edgefromzero.journal.trade.domain;

import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * A Trade of one Member (JRN-02), seen by nobody else. Its status moves only through these methods (Phase 3 plan,
 * decision 9): {@link #plan} or {@link #enter} create it, {@link #open} takes a {@code PLANNED} Trade to {@code OPEN},
 * {@link #replaceExits} derives {@code OPEN} or {@code CLOSED} from the Exits' sizes, {@link #cancel} takes a
 * {@code PLANNED} Trade to {@code CANCELLED}. A {@code CLOSED} Trade never returns to {@code OPEN}. Every change
 * recomputes the figures ({@link TradeResults}) from the Instrument it is given.
 */
public final class Trade {

    /** The most Exits one Trade holds. */
    public static final int MAX_EXITS = 50;

    private final UUID id;
    private final UUID userId;
    private final TradeSource source;
    private final UUID importBatchId;
    private final String externalPositionId;
    private final List<String> ruleFlags;
    private final Instant createdAt;
    private long version;
    private TradeStatus status;
    private TradeTerms terms;
    private Execution execution;
    private List<Exit> exits;
    private Instant closedAt;
    private TradeFigures figures;
    private Instant updatedAt;

    /** A stored Trade as the store reads it. */
    public Trade(
            UUID id,
            UUID userId,
            TradeSource source,
            UUID importBatchId,
            String externalPositionId,
            List<String> ruleFlags,
            TradeStatus status,
            TradeTerms terms,
            Execution execution,
            List<Exit> exits,
            Instant closedAt,
            TradeFigures figures,
            Instant createdAt,
            Instant updatedAt,
            long version) {
        this.id = id;
        this.userId = userId;
        this.source = source;
        this.importBatchId = importBatchId;
        this.externalPositionId = externalPositionId;
        this.ruleFlags = List.copyOf(ruleFlags);
        this.status = status;
        this.terms = terms;
        this.execution = execution;
        this.exits = List.copyOf(exits);
        this.closedAt = closedAt;
        this.figures = figures;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** A new {@code PLANNED} Trade typed by its owner; it needs the planned entry, SL and size. */
    public static Trade plan(UUID id, UUID userId, TradeTerms terms, Instant now) {
        requireCompletePlan(terms.planned());
        return new Trade(
                id,
                userId,
                TradeSource.MANUAL,
                null,
                null,
                List.of(),
                TradeStatus.PLANNED,
                terms,
                null,
                List.of(),
                null,
                TradeFigures.NONE,
                now,
                now,
                0);
    }

    /**
     * A new Trade typed by its owner with its entry and Exits: {@code OPEN}, or {@code CLOSED} when the Exits' sizes sum
     * to the size.
     */
    public static Trade enter(
            UUID id,
            UUID userId,
            TradeTerms terms,
            Execution execution,
            List<ExitDraft> exits,
            InstrumentSpec instrument,
            Instant now) {
        return enter(id, userId, terms, execution, exits, instrument, PlanRequirement.NONE, now);
    }

    /**
     * {@link #enter(UUID, UUID, TradeTerms, Execution, List, InstrumentSpec, Instant)} by hand under the owner's "require
     * plan" (JRN-05): a Trade that is {@code OPEN} after its Exits needs a complete Plan when {@code plan} requires one
     * ({@link TradePlanRequiredException}); one entered as {@code CLOSED} is exempt.
     */
    public static Trade enter(
            UUID id,
            UUID userId,
            TradeTerms terms,
            Execution execution,
            List<ExitDraft> exits,
            InstrumentSpec instrument,
            PlanRequirement plan,
            Instant now) {
        var trade = new Trade(
                id,
                userId,
                TradeSource.MANUAL,
                null,
                null,
                List.of(),
                TradeStatus.OPEN,
                terms,
                execution,
                List.of(),
                null,
                TradeFigures.NONE,
                now,
                now,
                0);
        trade.applyExits(exits, instrument);
        if (trade.status == TradeStatus.OPEN) {
            plan.check();
        }
        return trade;
    }

    /**
     * Replaces the owner's fields. A Trade with an entry needs {@code execution} and keeps its Exits, which must still fit
     * (recomputed with {@code instrument}; a typed result stays); a {@code PLANNED} or {@code CANCELLED} Trade takes no
     * execution ({@code execution} null) and needs a complete plan.
     */
    public void edit(TradeTerms next, Execution nextExecution, InstrumentSpec instrument, Instant now) {
        if (status.entered()) {
            if (nextExecution == null) {
                throw new TradeRejectedException("An open or closed trade needs openedAt, entryPrice and size.");
            }
            terms = next;
            execution = nextExecution;
            applyExits(drafts(exits), instrument);
        } else {
            if (nextExecution != null) {
                throw new TradeRejectedException(
                        "A planned or cancelled trade takes no execution fields; open the trade to enter them.");
            }
            requireCompletePlan(next.planned());
            terms = next;
        }
        updatedAt = now;
    }

    /**
     * {@code PLANNED} → {@code OPEN} with its entry; any other status is refused. With the owner's "require plan" on,
     * the Trade needs a complete Plan ({@link TradePlanRequiredException}, JRN-05).
     */
    public void open(Execution entry, InstrumentSpec instrument, PlanRequirement plan, Instant now) {
        if (status != TradeStatus.PLANNED) {
            throw new TradeTransitionException("Only a planned trade can be opened; this one is " + status + ".");
        }
        plan.check();
        status = TradeStatus.OPEN;
        execution = entry;
        applyExits(List.of(), instrument);
        updatedAt = now;
    }

    /**
     * Replaces the Exits of an {@code OPEN} or {@code CLOSED} Trade and derives its status from their sizes: equal to the
     * size → {@code CLOSED} (closed at the latest Exit), less → {@code OPEN}, which a {@code CLOSED} Trade refuses.
     */
    public void replaceExits(List<ExitDraft> next, InstrumentSpec instrument, Instant now) {
        if (!status.entered()) {
            throw new TradeTransitionException("Only an open or closed trade has exits; this one is " + status + ".");
        }
        applyExits(next, instrument);
        updatedAt = now;
    }

    /** {@code PLANNED} → {@code CANCELLED}; any other status is refused. */
    public void cancel(Instant now) {
        if (status != TradeStatus.PLANNED) {
            throw new TradeTransitionException("Only a planned trade can be cancelled; this one is " + status + ".");
        }
        status = TradeStatus.CANCELLED;
        updatedAt = now;
    }

    /**
     * A new {@code CLOSED} Trade from one closed position of an MT5 report (JRN-03, decision 13): {@code IMPORT}, one Exit
     * whose result is the report's profit, no initial SL or TP (R stays null until the owner enters the initial SL).
     */
    public static Trade imported(
            UUID id,
            UUID userId,
            TradeTerms terms,
            Execution execution,
            ExitDraft exit,
            UUID importBatchId,
            String externalPositionId,
            InstrumentSpec instrument,
            Instant now) {
        var trade = new Trade(
                id,
                userId,
                TradeSource.IMPORT,
                importBatchId,
                externalPositionId,
                List.of(),
                TradeStatus.OPEN,
                terms,
                new Execution(
                        execution.openedAt(),
                        execution.entryPrice(),
                        execution.size(),
                        null,
                        null,
                        execution.finalSl(),
                        execution.finalTp()),
                List.of(),
                null,
                TradeFigures.NONE,
                now,
                now,
                0);
        trade.applyExits(List.of(exit), instrument);
        return trade;
    }

    /**
     * The same position imported again (JRN-03): only the execution fields change (entry time, price and size, the
     * final SL and TP, the one Exit, commission and swap, and the figures); the plan, Setup, Tags, initial SL and TP and
     * everything later features hang on the Trade stay. The Trade stays {@code CLOSED}.
     */
    public void reimport(
            Execution next,
            ExitDraft exit,
            BigDecimal commission,
            BigDecimal swap,
            InstrumentSpec instrument,
            Instant now) {
        if (!status.entered()) {
            throw new TradeTransitionException("Only an open or closed trade takes an imported execution.");
        }
        terms = new TradeTerms(
                terms.accountId(),
                terms.instrumentId(),
                terms.setupId(),
                terms.direction(),
                terms.timeframe(),
                terms.planned(),
                commission,
                swap,
                terms.tags());
        execution = new Execution(
                next.openedAt(),
                next.entryPrice(),
                next.size(),
                execution.initialSl(),
                execution.initialTp(),
                next.finalSl(),
                next.finalTp());
        applyExits(List.of(exit), instrument);
        updatedAt = now;
    }

    /** The stored version after a successful update. */
    public void stored() {
        version++;
    }

    private void applyExits(List<ExitDraft> drafts, InstrumentSpec instrument) {
        if (drafts.size() > MAX_EXITS) {
            throw new TradeRejectedException("A trade has at most " + MAX_EXITS + " exits.");
        }
        var total = BigDecimal.ZERO;
        var next = new ArrayList<Exit>();
        for (var draft : drafts) {
            if (draft.size().signum() <= 0) {
                throw new TradeExitsInvalidException("Every exit needs a size greater than 0.");
            }
            if (draft.exitedAt().isBefore(execution.openedAt())) {
                throw new TradeExitsInvalidException("An exit cannot be before the entry.");
            }
            total = total.add(draft.size());
            var entered = draft.result() != null;
            var result = entered
                    ? draft.result()
                    : TradeResults.exitResult(
                            terms.direction(), execution.entryPrice(), draft.price(), draft.size(), instrument);
            next.add(new Exit(draft.exitedAt(), draft.price(), draft.size(), result, entered));
        }
        var comparison = total.compareTo(execution.size());
        if (comparison > 0) {
            throw new TradeExitsInvalidException("The exits' sizes add up to more than the trade's size.");
        }
        var derived = comparison == 0 ? TradeStatus.CLOSED : TradeStatus.OPEN;
        if (status == TradeStatus.CLOSED && derived == TradeStatus.OPEN) {
            throw new TradeTransitionException(
                    "A closed trade cannot become open again: its exits must still add up to its size.");
        }
        next.sort(Comparator.comparing(Exit::exitedAt));
        status = derived;
        exits = List.copyOf(next);
        closedAt = derived == TradeStatus.CLOSED ? exits.get(exits.size() - 1).exitedAt() : null;
        figures = TradeResults.of(
                terms.direction(),
                execution,
                exits,
                derived == TradeStatus.CLOSED,
                terms.commission(),
                terms.swap(),
                instrument);
    }

    private static List<ExitDraft> drafts(List<Exit> exits) {
        return exits.stream()
                .map(exit -> new ExitDraft(
                        exit.exitedAt(), exit.price(), exit.size(), exit.resultEntered() ? exit.result() : null))
                .toList();
    }

    private static void requireCompletePlan(PlannedLevels planned) {
        if (!planned.complete()) {
            throw new TradeRejectedException("A planned trade needs the planned entry, SL and size.");
        }
    }

    /** The seconds from the entry to the close of a {@code CLOSED} Trade; null before. */
    public Long durationSeconds() {
        if (closedAt == null || execution == null) {
            return null;
        }
        return closedAt.getEpochSecond() - execution.openedAt().getEpochSecond();
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public TradeSource source() {
        return source;
    }

    public UUID importBatchId() {
        return importBatchId;
    }

    public String externalPositionId() {
        return externalPositionId;
    }

    public List<String> ruleFlags() {
        return ruleFlags;
    }

    public TradeStatus status() {
        return status;
    }

    public TradeTerms terms() {
        return terms;
    }

    /** The entry of an {@code OPEN} or {@code CLOSED} Trade; null for a {@code PLANNED} or {@code CANCELLED} one. */
    public Execution execution() {
        return execution;
    }

    public List<Exit> exits() {
        return exits;
    }

    public Instant closedAt() {
        return closedAt;
    }

    public TradeFigures figures() {
        return figures;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }
}
