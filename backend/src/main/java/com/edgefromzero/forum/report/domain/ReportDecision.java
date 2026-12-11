package com.edgefromzero.forum.report.domain;

/**
 * A Moderator's Report decision on a target (Phase 2 decision 20): it closes every open Report of the target, as
 * {@code DISMISSED} for {@link #DISMISS} and {@code UPHELD} for the others, and is told to the reporters as an
 * {@link Outcome}.
 */
public enum ReportDecision {
    DISMISS(Outcome.DISMISSED),
    HIDE(Outcome.HIDDEN),
    DELETE(Outcome.DELETED),
    MUTE_AUTHOR(Outcome.AUTHOR_MUTED);

    /** The decision as {@code forum.report.decided} names it. */
    public enum Outcome {
        DISMISSED,
        HIDDEN,
        DELETED,
        AUTHOR_MUTED
    }

    private final Outcome outcome;

    ReportDecision(Outcome outcome) {
        this.outcome = outcome;
    }

    public Outcome outcome() {
        return outcome;
    }

    /** The status the decision gives the Reports it closes. */
    public ReportStatus closingStatus() {
        return this == DISMISS ? ReportStatus.DISMISSED : ReportStatus.UPHELD;
    }

    /**
     * A Ban request goes with every decision but {@code DISMISS}; else {@link ReportRejectedException} of kind
     * {@code INVALID}.
     */
    public void checkBanRequest(boolean banRequest) {
        if (banRequest && this == DISMISS) {
            throw ReportRejectedException.invalid("banRequest is allowed with every decision but DISMISS.");
        }
    }

    /**
     * Whether the decision may be taken on the target, else {@link ReportRejectedException} of kind
     * {@code DECISION_NOT_ALLOWED}. A Member target allows only {@code DISMISS} and {@code MUTE_AUTHOR}; a target without
     * an author (a system Thread) allows no author-based decision ({@code MUTE_AUTHOR}, a Ban request); a Discussion
     * thread is never deleted (its blog post owns it; it can be hidden).
     *
     * @param hasAuthor false for a system Thread
     * @param discussion true for a Discussion thread of a blog post
     */
    public void checkTarget(ReportTargetType targetType, boolean banRequest, boolean hasAuthor, boolean discussion) {
        if (targetType == ReportTargetType.MEMBER && (this == HIDE || this == DELETE)) {
            throw ReportRejectedException.notAllowed("A member can only be dismissed or muted.");
        }
        if (!hasAuthor && (this == MUTE_AUTHOR || banRequest)) {
            throw ReportRejectedException.notAllowed("This content has no author to act against.");
        }
        if (discussion && this == DELETE) {
            throw ReportRejectedException.notAllowed("A blog discussion cannot be deleted; hide it instead.");
        }
    }
}
