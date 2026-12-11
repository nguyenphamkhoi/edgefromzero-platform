package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.mistake.domain.Mistake;
import com.edgefromzero.journal.mistake.domain.MistakeDetails;
import com.edgefromzero.journal.mistake.domain.MistakeMergeInvalidException;
import com.edgefromzero.journal.mistake.domain.MistakeMergedException;
import com.edgefromzero.journal.mistake.domain.MistakeRejectedException;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-09: a Member keeps their Mistake taxonomy ({@code JOURNAL_USE}). Every method reads or writes only the caller's
 * rows: another Member's Mistake answers {@code 404 MISTAKE_NOT_FOUND}, as an unknown one does, whatever the caller's
 * roles. Not audited (Phase 3 plan, decision 30); no event.
 */
@Service
public class MyMistakes {

    /** The most Mistakes a Member keeps, retired ones included, so the list stays one short answer. */
    public static final int MAX_MISTAKES = 200;

    private final MistakeStore mistakes;
    private final MistakeDefaults defaults;
    private final Clock clock;

    public MyMistakes(MistakeStore mistakes, MistakeDefaults defaults, Clock clock) {
        this.mistakes = mistakes;
        this.defaults = defaults;
        this.clock = clock;
    }

    /**
     * The caller's Mistakes by group, then name, with their trade counts; the retired ones only when asked. The first
     * read copies the default list into the caller's rows (decision 6), so this read may write.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public List<MistakeView> listMyMistakes(UUID member, boolean includeRetired) {
        defaults.seedIfNone(member, clock.instant());
        return mistakes.listOf(member, includeRetired).stream()
                .map(counted -> MistakeView.of(counted.mistake(), counted.tradeCount()))
                .toList();
    }

    /** A new, active custom Mistake; a name the caller already uses (case ignored) is {@code 409 MISTAKE_NAME_TAKEN}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public MistakeView createMistake(UUID member, String group, String name) {
        var mistake = Mistake.create(Ids.newId(), member, details(group, name), clock.instant());
        if (mistakes.nameTaken(member, mistake.details().name(), null)) {
            throw nameTaken();
        }
        if (mistakes.count(member) >= MAX_MISTAKES) {
            throw new BusinessException(
                    MistakeErrorCode.MISTAKE_LIMIT_REACHED,
                    "You can keep at most " + MAX_MISTAKES + " mistakes; merge or rename one instead.");
        }
        try {
            mistakes.insert(mistake, member.toString());
        } catch (MistakeNameTakenException taken) {
            throw nameTaken();
        }
        return MistakeView.of(mistake, 0);
    }

    /**
     * Renames, regroups, retires or reactivates a Mistake (defaults included, decision 6). A merged Mistake cannot be made
     * active again ({@code 409 MISTAKE_MERGED}). An edit that changes nothing writes nothing.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public MistakeView updateMistake(UUID member, UUID id, String group, String name, boolean retired) {
        var next = details(group, name);
        var mistake = mistakes.lock(member, id).orElseThrow(MyMistakes::notFound);
        boolean changed;
        try {
            changed = mistake.edit(next, retired, clock.instant());
        } catch (MistakeMergedException merged) {
            throw new BusinessException(
                    MistakeErrorCode.MISTAKE_MERGED, "This mistake was merged into another one and stays retired.");
        }
        if (changed) {
            if (mistakes.nameTaken(member, next.name(), id)) {
                throw nameTaken();
            }
            try {
                mistakes.update(mistake, member.toString());
            } catch (MistakeNameTakenException taken) {
                throw nameTaken();
            }
        }
        return MistakeView.of(mistake, mistakes.tradeCount(member, id));
    }

    /**
     * Merges the Mistake into {@code targetId} (decision 21): in one transaction the source's Trades get the target
     * (a Trade with both keeps one row, costs added) and the source is retired with {@code mergedIntoId}. Either side
     * unknown is {@code 404}; the same Mistake, or a retired side, is {@code 409 MISTAKE_MERGE_INVALID}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public MergeResult mergeMistake(UUID member, UUID id, UUID targetId) {
        var locked = mistakes.lockAll(member, List.of(id, targetId));
        var source = locked.stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow(MyMistakes::notFound);
        var target =
                locked.stream().filter(m -> m.id().equals(targetId)).findFirst().orElseThrow(MyMistakes::notFound);
        try {
            source.mergeInto(target, clock.instant());
        } catch (MistakeMergeInvalidException invalid) {
            throw new BusinessException(
                    MistakeErrorCode.MISTAKE_MERGE_INVALID,
                    "Merge needs two different mistakes of yours that are both active.");
        }
        var moved = mistakes.moveTradeRows(member, source.id(), target.id());
        mistakes.update(source, member.toString());
        return new MergeResult(moved);
    }

    private static MistakeDetails details(String group, String name) {
        try {
            return MistakeDetails.of(group, name);
        } catch (MistakeRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    static BusinessException notFound() {
        return new BusinessException(MistakeErrorCode.MISTAKE_NOT_FOUND, "Mistake not found.");
    }

    private static BusinessException nameTaken() {
        return new BusinessException(MistakeErrorCode.MISTAKE_NAME_TAKEN, "You already have a mistake with this name.");
    }
}
