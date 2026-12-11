package com.edgefromzero.content.redirect.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.content.redirect.domain.Redirect;
import com.edgefromzero.content.redirect.domain.RedirectLoopException;
import com.edgefromzero.content.redirect.domain.RedirectPath;
import com.edgefromzero.content.redirect.domain.RedirectRejectedException;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-06: an Administrator ({@code REDIRECT_MANAGE}, which needs {@code mfa: true}) lists, adds, retargets and deletes
 * Redirects. Both paths are Post paths {@code /posts/<slug>/}; the target is followed to its final path and must be a
 * Post's path now, the source must not be one. Each change is audited in its transaction with the old and new values.
 */
@Service
public class ManageRedirects {

    public static final int MAX_SIZE = 100;
    static final int MAX_QUERY = 100;

    private final RedirectStore redirects;
    private final RedirectAudit audit;
    private final Clock clock;

    public ManageRedirects(RedirectStore redirects, RedirectAudit audit, Clock clock) {
        this.redirects = redirects;
        this.audit = audit;
        this.clock = clock;
    }

    /** Newest first; {@code q} (at most 100 characters) is searched in both paths. */
    @PreAuthorize("hasAuthority('REDIRECT_MANAGE')")
    @Transactional(readOnly = true)
    public RedirectPage searchRedirects(String q, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to 100.");
        }
        var text = q == null || q.isBlank() ? null : q.strip();
        if (text != null && text.length() > MAX_QUERY) {
            throw invalid("q must be at most 100 characters.");
        }
        var items = redirects.search(text, page, size).stream()
                .map(RedirectView::of)
                .toList();
        return new RedirectPage(items, page, size, redirects.count(text));
    }

    /**
     * A new Redirect from {@code fromPath} to the final target of {@code toPath}. A source that already redirects is
     * {@code 409 REDIRECT_EXISTS}, one a Post holds {@code 409 REDIRECT_FROM_IN_USE}, a target that leads back
     * {@code 409 REDIRECT_LOOP}; a target that is no Post's path is {@code 400}.
     */
    @PreAuthorize("hasAuthority('REDIRECT_MANAGE')")
    @Transactional
    public RedirectView createRedirect(RedirectActor actor, String fromPath, String toPath) {
        var from = path(fromPath, "fromPath");
        var to = path(toPath, "toPath");
        if (from.equals(to)) {
            throw loop();
        }
        if (redirects.findBySource(from).isPresent()) {
            throw exists();
        }
        if (redirects.postHolds(from.slug())) {
            throw new BusinessException(
                    RedirectErrorCode.REDIRECT_FROM_IN_USE,
                    "A post holds this address now; a redirect from it would hide the post.");
        }
        var target = finalPostTarget(from, to);
        var now = clock.instant();
        var redirect = loopChecked(() -> Redirect.create(Ids.newId(), from, target, now));
        var by = actor.id().toString();
        redirects.retargetAll(from, target, by, now);
        redirects.insert(redirect, by);
        audit.record(
                actor,
                RedirectAudit.CREATED,
                RedirectAudit.REDIRECT,
                redirect.id().toString(),
                null,
                Map.of("fromPath", from.value(), "toPath", target.value()),
                now);
        return RedirectView.of(redirect);
    }

    /** Points the Redirect to the final target of {@code toPath}; an unchanged target records nothing. */
    @PreAuthorize("hasAuthority('REDIRECT_MANAGE')")
    @Transactional
    public RedirectView updateRedirect(RedirectActor actor, UUID id, String toPath) {
        var to = path(toPath, "toPath");
        var redirect = found(id);
        var before = redirect.to();
        var target = finalPostTarget(redirect.from(), to);
        var now = clock.instant();
        if (!loopChecked(() -> redirect.retarget(target, now))) {
            return RedirectView.of(redirect);
        }
        if (!redirects.updateTarget(redirect, actor.id().toString())) {
            throw notFound();
        }
        audit.record(
                actor,
                RedirectAudit.UPDATED,
                RedirectAudit.REDIRECT,
                id.toString(),
                Map.of("toPath", before.value()),
                Map.of("toPath", target.value()),
                now);
        return RedirectView.of(redirect);
    }

    @PreAuthorize("hasAuthority('REDIRECT_MANAGE')")
    @Transactional
    public void deleteRedirect(RedirectActor actor, UUID id) {
        var redirect = found(id);
        if (!redirects.delete(id)) {
            throw notFound();
        }
        audit.record(
                actor,
                RedirectAudit.DELETED,
                RedirectAudit.REDIRECT,
                id.toString(),
                Map.of(
                        "fromPath",
                        redirect.from().value(),
                        "toPath",
                        redirect.to().value()),
                null,
                clock.instant());
    }

    /** The final target of {@code from → to}; it must be the path of a Post that exists now ({@code 400} otherwise). */
    private RedirectPath finalPostTarget(RedirectPath from, RedirectPath to) {
        var target = loopChecked(() -> Redirect.finalTarget(
                from, to, path -> redirects.findBySource(path).map(Redirect::to)));
        if (!redirects.postHolds(target.slug())) {
            throw invalid("toPath must be the address of an existing post.");
        }
        return target;
    }

    private Redirect found(UUID id) {
        return redirects.findById(id).orElseThrow(ManageRedirects::notFound);
    }

    private static RedirectPath path(String raw, String field) {
        try {
            return RedirectPath.parse(raw);
        } catch (RedirectRejectedException rejected) {
            throw invalid(field + " must be a post address /posts/<slug>/ of at most 100 characters.");
        }
    }

    private static <T> T loopChecked(Supplier<T> step) {
        try {
            return step.get();
        } catch (RedirectLoopException loop) {
            throw loop();
        }
    }

    public static BusinessException loop() {
        return new BusinessException(
                RedirectErrorCode.REDIRECT_LOOP, "This redirect would lead back to its own address.");
    }

    public static BusinessException exists() {
        return new BusinessException(
                RedirectErrorCode.REDIRECT_EXISTS, "A redirect from this address exists; delete it first.");
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Redirect not found.");
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
