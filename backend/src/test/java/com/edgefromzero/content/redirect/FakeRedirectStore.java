package com.edgefromzero.content.redirect;

import com.edgefromzero.content.redirect.application.RedirectStore;
import com.edgefromzero.content.redirect.domain.Redirect;
import com.edgefromzero.content.redirect.domain.RedirectPath;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** An in-memory {@link RedirectStore}: Posts' Slugs and Published Slugs come from the test. */
public class FakeRedirectStore implements RedirectStore {

    private final Map<UUID, Redirect> redirects = new LinkedHashMap<>();
    /** The Slugs held by Posts of any status. */
    public final Set<String> postSlugs = ConcurrentHashMap.newKeySet();
    /** The Slugs of Published Posts. */
    public final Set<String> publishedSlugs = ConcurrentHashMap.newKeySet();
    /** Optional: decides {@link #postHolds} instead of {@link #postSlugs}. */
    public Predicate<String> holds;
    /** The hits counted, by source path. */
    public final Map<String, Long> hits = new ConcurrentHashMap<>();

    public Redirect put(String from, String to) {
        var redirect = new Redirect(
                UUID.randomUUID(),
                new RedirectPath(from),
                new RedirectPath(to),
                0,
                null,
                Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-01T00:00:00Z"));
        redirects.put(redirect.id(), redirect);
        return redirect;
    }

    public List<Redirect> all() {
        return List.copyOf(redirects.values());
    }

    @Override
    public Optional<Redirect> findById(UUID id) {
        return Optional.ofNullable(redirects.get(id));
    }

    @Override
    public Optional<Redirect> findBySource(RedirectPath from) {
        return redirects.values().stream().filter(r -> r.from().equals(from)).findFirst();
    }

    @Override
    public boolean postHolds(String slug) {
        return holds != null ? holds.test(slug) : postSlugs.contains(slug);
    }

    @Override
    public void insert(Redirect redirect, String actor) {
        if (findBySource(redirect.from()).isPresent()) {
            throw new IllegalStateException("redirects_from_uq");
        }
        redirects.put(redirect.id(), redirect);
    }

    @Override
    public boolean updateTarget(Redirect redirect, String actor) {
        if (!redirects.containsKey(redirect.id())) {
            return false;
        }
        redirects.put(redirect.id(), redirect);
        return true;
    }

    @Override
    public int retargetAll(RedirectPath oldTarget, RedirectPath newTarget, String actor, Instant now) {
        var count = 0;
        for (var redirect : redirects.values()) {
            if (redirect.to().equals(oldTarget)) {
                redirect.retarget(newTarget, now);
                count++;
            }
        }
        return count;
    }

    @Override
    public boolean delete(UUID id) {
        return redirects.remove(id) != null;
    }

    @Override
    public List<Redirect> search(String contains, int page, int size) {
        return matching(contains).stream()
                .sorted(Comparator.comparing(Redirect::createdAt).reversed())
                .skip((long) page * size)
                .limit(size)
                .toList();
    }

    @Override
    public long count(String contains) {
        return matching(contains).size();
    }

    @Override
    public Optional<RedirectPath> hitPublished(RedirectPath from, Instant now) {
        var found = findBySource(from).filter(r -> publishedSlugs.contains(r.to().slug()));
        found.ifPresent(r -> hits.merge(from.value(), 1L, Long::sum));
        return found.map(Redirect::to);
    }

    private List<Redirect> matching(String contains) {
        if (contains == null) {
            return List.copyOf(redirects.values());
        }
        var text = contains.toLowerCase(Locale.ROOT);
        return redirects.values().stream()
                .filter(r -> r.from().value().contains(text) || r.to().value().contains(text))
                .toList();
    }
}
