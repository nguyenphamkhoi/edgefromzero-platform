package com.edgefromzero.journal.trade.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.account.application.AccountErrorCode;
import com.edgefromzero.journal.account.application.TradingAccountStore;
import com.edgefromzero.journal.account.domain.TradingAccount;
import com.edgefromzero.journal.instrument.application.InstrumentErrorCode;
import com.edgefromzero.journal.instrument.application.InstrumentStore;
import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import com.edgefromzero.journal.plan.application.PlanCommand;
import com.edgefromzero.journal.plan.application.TradePlanStore;
import com.edgefromzero.journal.plan.domain.PlanDetails;
import com.edgefromzero.journal.plan.domain.TradePlan;
import com.edgefromzero.journal.settings.application.JournalSettingsStore;
import com.edgefromzero.journal.setup.application.SetupErrorCode;
import com.edgefromzero.journal.setup.application.SetupStore;
import com.edgefromzero.journal.setup.domain.SetupRejectedException;
import com.edgefromzero.journal.setup.domain.Timeframe;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.Execution;
import com.edgefromzero.journal.trade.domain.ExitDraft;
import com.edgefromzero.journal.trade.domain.PlanRequirement;
import com.edgefromzero.journal.trade.domain.PlannedLevels;
import com.edgefromzero.journal.trade.domain.Tags;
import com.edgefromzero.journal.trade.domain.Trade;
import com.edgefromzero.journal.trade.domain.TradeExitsInvalidException;
import com.edgefromzero.journal.trade.domain.TradeNumbers;
import com.edgefromzero.journal.trade.domain.TradePlanRequiredException;
import com.edgefromzero.journal.trade.domain.TradeRejectedException;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import com.edgefromzero.journal.trade.domain.TradeTerms;
import com.edgefromzero.journal.trade.domain.TradeTransitionException;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-02: a Member records Trades by hand at any stage ({@code JOURNAL_USE}). Every method reads or writes only the
 * caller's rows: another member's Trade answers {@code 404 TRADE_NOT_FOUND}, whatever the caller's roles, and the
 * account, Instrument and Setup a request names are looked up with the caller's id, so another member's id answers the
 * {@code 404} of its kind (ADR 0024). The status moves only through the aggregate (decision 9); the figures are
 * recomputed and stored on every change (decision 8). When a Trade gets its entry, every {@link TradeEntryHook} runs in
 * the same transaction. Not audited, no event (decision 30).
 */
@Service
public class TradeService {

    public static final int MAX_SIZE = 100;

    private final TradeStore trades;
    private final TradingAccountStore accounts;
    private final InstrumentStore instruments;
    private final SetupStore setups;
    private final ObjectProvider<TradeEntryHook> entryHooks;
    private final TradePlanStore plans;
    private final JournalSettingsStore settings;
    private final ObjectProvider<TradeDeletionHook> deletionHooks;
    private final Clock clock;

    public TradeService(
            TradeStore trades,
            TradingAccountStore accounts,
            InstrumentStore instruments,
            SetupStore setups,
            ObjectProvider<TradeEntryHook> entryHooks,
            TradePlanStore plans,
            JournalSettingsStore settings,
            ObjectProvider<TradeDeletionHook> deletionHooks,
            Clock clock) {
        this.trades = trades;
        this.accounts = accounts;
        this.instruments = instruments;
        this.setups = setups;
        this.entryHooks = entryHooks;
        this.plans = plans;
        this.settings = settings;
        this.deletionHooks = deletionHooks;
        this.clock = clock;
    }

    /** One page of the caller's Trades of the filter, newest entry first ("to review": oldest close first). */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public TradePage listMyTrades(UUID member, TradeFilter filter, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        return new TradePage(trades.pageOf(member, filter, page, size), page, size, trades.count(member, filter));
    }

    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public TradeView getMyTrade(UUID member, UUID id) {
        return view(owned(member, id));
    }

    /**
     * A new Trade at the stage {@code status} ({@code PLANNED}, {@code OPEN} or {@code CLOSED}): planned needs the planned
     * entry, SL and size and takes no execution fields or Exits; open and closed need the entry, and closed needs Exits
     * whose sizes add up to the size. An archived account is {@code 409 ACCOUNT_ARCHIVED}, a retired Setup
     * {@code 409 SETUP_RETIRED}. The optional {@code plan} (JRN-05) is stored with the Trade; with the owner's "require
     * plan" on, a Trade that is open after its Exits needs it complete ({@code 409 TRADE_PLAN_REQUIRED}).
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeView createTrade(
            UUID member, String status, TradeCommand command, List<TradeCommand.ExitCommand> exits, PlanCommand plan) {
        var stage = stage(status);
        var planDetails = plan == null ? null : plan.details();
        var account = account(member, command.accountId());
        if (account.archived()) {
            throw new BusinessException(
                    TradeErrorCode.ACCOUNT_ARCHIVED, "This account is archived; unarchive it to add trades.");
        }
        var instrument = instrument(member, command.instrumentId());
        if (command.setupId() != null) {
            activeSetup(member, command.setupId());
        }
        var now = clock.instant();
        var trade = domain(() -> {
            var terms = terms(command, instrument);
            if (stage == TradeStatus.PLANNED) {
                if (command.hasExecution() || !exits.isEmpty()) {
                    throw new TradeRejectedException(
                            "A planned trade takes no execution fields or exits; create it as OPEN or CLOSED.");
                }
                return Trade.plan(Ids.newId(), member, terms, now);
            }
            var entered = Trade.enter(
                    Ids.newId(),
                    member,
                    terms,
                    execution(command, instrument),
                    drafts(exits, instrument),
                    instrument,
                    stage == TradeStatus.OPEN ? planRequirement(member, planDetails) : PlanRequirement.NONE,
                    now);
            if (stage == TradeStatus.CLOSED && entered.status() != TradeStatus.CLOSED) {
                throw new TradeRejectedException("A closed trade needs exits whose sizes add up to its size.");
            }
            return entered;
        });
        trades.insert(trade, member.toString());
        if (planDetails != null) {
            plans.save(TradePlan.written(trade.id(), member, planDetails, now));
        }
        if (trade.status().entered()) {
            entered(trade);
            return view(owned(member, trade.id())); // with the rule flags the entry hooks wrote (JRN-13)
        }
        return view(trade);
    }

    /**
     * Replaces the fields of the Trade (not its status or Exits) when {@code version} is the stored one (else
     * {@code 409 CONFLICT}); its Exits must still fit, and a closed Trade stays closed. A Setup newly chosen must be
     * active, an account newly chosen not archived; the ones already on the Trade stay.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeView updateTrade(UUID member, UUID id, long version, TradeCommand command) {
        var trade = owned(member, id, version);
        var account = account(member, command.accountId());
        if (account.archived() && !account.id().equals(trade.terms().accountId())) {
            throw new BusinessException(
                    TradeErrorCode.ACCOUNT_ARCHIVED, "This account is archived; unarchive it to move trades to it.");
        }
        var instrument = instrument(member, command.instrumentId());
        if (command.setupId() != null && !command.setupId().equals(trade.terms().setupId())) {
            activeSetup(member, command.setupId());
        }
        domain(() -> {
            var terms = terms(command, instrument);
            trade.edit(
                    terms, command.hasExecution() ? execution(command, instrument) : null, instrument, clock.instant());
            return trade;
        });
        return stored(member, trade, version);
    }

    /**
     * {@code PLANNED} → {@code OPEN} with the entry; any other status is {@code 409 TRADE_TRANSITION_INVALID}. With the
     * owner's "require plan" on, the Trade needs a complete Plan ({@code 409 TRADE_PLAN_REQUIRED}, JRN-05).
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeView openTrade(UUID member, UUID id, long version, TradeCommand.OpenCommand command) {
        var trade = owned(member, id, version);
        var instrument = instrument(member, trade.terms().instrumentId());
        var planRequirement = planRequirement(
                member, plans.find(member, id).map(TradePlan::details).orElse(null));
        domain(() -> {
            var spec = instrument;
            trade.open(
                    new Execution(
                            command.openedAt(),
                            TradeNumbers.price("entryPrice", command.entryPrice(), spec.digits()),
                            TradeNumbers.size("size", command.size()),
                            TradeNumbers.optionalPrice("initialSl", command.initialSl(), spec.digits()),
                            TradeNumbers.optionalPrice("initialTp", command.initialTp(), spec.digits()),
                            null,
                            null),
                    spec,
                    planRequirement,
                    clock.instant());
            return trade;
        });
        stored(member, trade, version);
        entered(trade);
        return view(owned(member, id)); // with the rule flags the entry hooks wrote (JRN-13)
    }

    /** Replaces the Exits of an open or closed Trade; its status follows from their sizes (decision 9). */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeView replaceTradeExits(UUID member, UUID id, long version, List<TradeCommand.ExitCommand> exits) {
        var trade = owned(member, id, version);
        var instrument = instrument(member, trade.terms().instrumentId());
        domain(() -> {
            trade.replaceExits(drafts(exits, instrument), instrument, clock.instant());
            return trade;
        });
        return stored(member, trade, version);
    }

    /** {@code PLANNED} → {@code CANCELLED}; any other status is {@code 409 TRADE_TRANSITION_INVALID}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeView cancelTrade(UUID member, UUID id, long version) {
        var trade = owned(member, id, version);
        domain(() -> {
            trade.cancel(clock.instant());
            return trade;
        });
        return stored(member, trade, version);
    }

    /**
     * Deletes the Trade with its Exits and Tags (later features' child rows cascade with it); every
     * {@link TradeDeletionHook} runs first, in the same transaction (JRN-06: image bytes and files).
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public void deleteTrade(UUID member, UUID id) {
        deletionHooks.orderedStream().forEach(hook -> hook.deleting(member, List.of(id)));
        if (!trades.delete(member, id)) {
            throw notFound();
        }
    }

    private TradeView stored(UUID member, Trade trade, long version) {
        if (!trades.update(trade, version, member.toString())) {
            throw versionConflict();
        }
        trade.stored();
        return view(trade);
    }

    private void entered(Trade trade) {
        var event =
                new TradeEntered(trade.userId(), trade.id(), trade.execution().openedAt(), trade.source());
        entryHooks.orderedStream().forEach(hook -> hook.entered(event));
    }

    /** The owner's "require plan" and whether {@code plan} (null: none) is complete (decision 16). */
    private PlanRequirement planRequirement(UUID member, PlanDetails plan) {
        return new PlanRequirement(settings.of(member).requirePlan(), plan != null && plan.complete());
    }

    private TradeView view(Trade trade) {
        var labels = trades.labelsOf(trade.userId(), trade.id()).orElseThrow(TradeService::notFound);
        return TradeView.of(trade, labels);
    }

    private Trade owned(UUID member, UUID id) {
        return trades.findOwned(member, id).orElseThrow(TradeService::notFound);
    }

    private Trade owned(UUID member, UUID id, long version) {
        var trade = owned(member, id);
        if (trade.version() != version) {
            throw versionConflict();
        }
        return trade;
    }

    private TradingAccount account(UUID member, UUID id) {
        return accounts.find(member, id)
                .orElseThrow(() -> new BusinessException(
                        AccountErrorCode.TRADING_ACCOUNT_NOT_FOUND, "Trading account not found."));
    }

    private InstrumentSpec instrument(UUID member, UUID id) {
        return instruments
                .find(member, id)
                .orElseThrow(
                        () -> new BusinessException(InstrumentErrorCode.INSTRUMENT_NOT_FOUND, "Instrument not found."))
                .spec();
    }

    private void activeSetup(UUID member, UUID id) {
        var setup = setups.findOwned(member, id)
                .orElseThrow(() -> new BusinessException(SetupErrorCode.SETUP_NOT_FOUND, "Setup not found."));
        if (!setup.active()) {
            throw new BusinessException(
                    TradeErrorCode.SETUP_RETIRED, "This setup is retired; make it active again to choose it.");
        }
    }

    private static TradeStatus stage(String status) {
        return switch (Objects.requireNonNullElse(status, "")) {
            case "PLANNED" -> TradeStatus.PLANNED;
            case "OPEN" -> TradeStatus.OPEN;
            case "CLOSED" -> TradeStatus.CLOSED;
            default -> throw invalid("status must be PLANNED, OPEN or CLOSED.");
        };
    }

    private static TradeTerms terms(TradeCommand command, InstrumentSpec instrument) {
        var digits = instrument.digits();
        var planned = command.planned() == null
                ? PlannedLevels.NONE
                : new PlannedLevels(
                        TradeNumbers.optionalPrice(
                                "planned.entry", command.planned().entry(), digits),
                        TradeNumbers.optionalPrice(
                                "planned.sl", command.planned().sl(), digits),
                        TradeNumbers.optionalPrice(
                                "planned.tp", command.planned().tp(), digits),
                        TradeNumbers.optionalSize(
                                "planned.size", command.planned().size()));
        return new TradeTerms(
                command.accountId(),
                command.instrumentId(),
                command.setupId(),
                Direction.of(command.direction()),
                timeframe(command.timeframe()),
                planned,
                TradeNumbers.money("commission", command.commission()),
                TradeNumbers.money("swap", command.swap()),
                Tags.of(command.tags()));
    }

    private static Timeframe timeframe(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Timeframe.of(value);
        } catch (SetupRejectedException rejected) {
            throw new TradeRejectedException("timeframe must be one of M1 M5 M15 M30 H1 H4 D1 W1 MN1.");
        }
    }

    private static Execution execution(TradeCommand command, InstrumentSpec instrument) {
        var digits = instrument.digits();
        if (command.entryPrice() == null || command.size() == null) {
            throw new TradeRejectedException("An open or closed trade needs openedAt, entryPrice and size.");
        }
        return new Execution(
                command.openedAt(),
                TradeNumbers.price("entryPrice", command.entryPrice(), digits),
                TradeNumbers.size("size", command.size()),
                TradeNumbers.optionalPrice("initialSl", command.initialSl(), digits),
                TradeNumbers.optionalPrice("initialTp", command.initialTp(), digits),
                TradeNumbers.optionalPrice("finalSl", command.finalSl(), digits),
                TradeNumbers.optionalPrice("finalTp", command.finalTp(), digits));
    }

    private static List<ExitDraft> drafts(List<TradeCommand.ExitCommand> exits, InstrumentSpec instrument) {
        return exits.stream()
                .map(exit -> new ExitDraft(
                        exit.exitedAt(),
                        TradeNumbers.price("exits.price", exit.price(), instrument.digits()),
                        TradeNumbers.exitSize("exits.size", exit.size()),
                        TradeNumbers.optionalMoney("exits.result", exit.result())))
                .toList();
    }

    /** Runs a step of the domain and answers its refusals with their codes. */
    private static <T> T domain(Supplier<T> step) {
        try {
            return step.get();
        } catch (TradeRejectedException rejected) {
            throw invalid(rejected.getMessage());
        } catch (TradeExitsInvalidException exits) {
            throw new BusinessException(TradeErrorCode.TRADE_EXITS_INVALID, exits.getMessage());
        } catch (TradeTransitionException transition) {
            throw new BusinessException(TradeErrorCode.TRADE_TRANSITION_INVALID, transition.getMessage());
        } catch (TradePlanRequiredException required) {
            throw new BusinessException(TradeErrorCode.TRADE_PLAN_REQUIRED, required.getMessage());
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }

    private static BusinessException notFound() {
        return new BusinessException(TradeErrorCode.TRADE_NOT_FOUND, "Trade not found.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                CommonErrorCode.CONFLICT, "The trade changed since you opened it; reload it and try again.");
    }
}
