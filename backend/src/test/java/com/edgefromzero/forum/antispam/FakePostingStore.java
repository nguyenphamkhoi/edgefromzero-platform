package com.edgefromzero.forum.antispam;

import com.edgefromzero.forum.antispam.application.PostKind;
import com.edgefromzero.forum.antispam.application.PostingStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The daily counts of {@link PostingStore} in memory: the posts a test records; approval and hiding are IT matters. */
public class FakePostingStore implements PostingStore {

    private record Posted(UUID authorId, PostKind kind, Instant at) {}

    private final List<Posted> posted = new ArrayList<>();

    /** Records an earlier post of {@code authorId} at {@code at}. */
    public void posted(UUID authorId, PostKind kind, Instant at) {
        posted.add(new Posted(authorId, kind, at));
    }

    @Override
    public Counted postedSince(UUID authorId, PostKind kind, Instant since) {
        var counted = posted.stream()
                .filter(p -> p.authorId().equals(authorId) && p.kind() == kind && !p.at().isBefore(since))
                .map(Posted::at)
                .toList();
        return new Counted(
                counted.size(), counted.stream().min(Instant::compareTo).orElse(null));
    }

    @Override
    public Optional<PostState> find(PostKind kind, UUID id) {
        return Optional.empty();
    }

    @Override
    public boolean approve(PostKind kind, UUID id, Instant at, String actor) {
        throw new UnsupportedOperationException("approval is covered by PendingPostsIT");
    }

    @Override
    public boolean reject(PostKind kind, UUID id, Instant at, String actor) {
        throw new UnsupportedOperationException("rejection is covered by PendingPostsIT");
    }

    @Override
    public int hidePendingOf(UUID authorId, Instant at) {
        throw new UnsupportedOperationException("hiding is covered by PendingPostsIT");
    }
}
