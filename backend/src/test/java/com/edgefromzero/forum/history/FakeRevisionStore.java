package com.edgefromzero.forum.history;

import com.edgefromzero.forum.history.application.RevisionStore;
import com.edgefromzero.forum.history.domain.Revision;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** {@code forum.reply_revisions} in memory. */
public class FakeRevisionStore implements RevisionStore {

    public final List<Revision> rows = new ArrayList<>();

    @Override
    public int appendFirstPost(UUID threadId, String title, String bodyHtml, UUID editedBy, Instant at) {
        var number = next(threadId, null);
        rows.add(new Revision(threadId, null, number, title, bodyHtml, editedBy, at));
        return number;
    }

    @Override
    public int appendReply(UUID threadId, UUID replyId, String bodyHtml, UUID editedBy, Instant at) {
        var number = next(threadId, replyId);
        rows.add(new Revision(threadId, replyId, number, null, bodyHtml, editedBy, at));
        return number;
    }

    @Override
    public int deleteOfReply(UUID replyId) {
        var before = rows.size();
        rows.removeIf(row -> replyId.equals(row.replyId()));
        return before - rows.size();
    }

    @Override
    public List<Revision> pageOfFirstPost(UUID threadId, int page, int size) {
        return page(of(threadId, null), page, size);
    }

    @Override
    public long countOfFirstPost(UUID threadId) {
        return of(threadId, null).size();
    }

    @Override
    public List<Revision> pageOfReply(UUID replyId, int page, int size) {
        return page(ofReply(replyId), page, size);
    }

    @Override
    public long countOfReply(UUID replyId) {
        return ofReply(replyId).size();
    }

    private int next(UUID threadId, UUID replyId) {
        return (replyId == null ? of(threadId, null) : ofReply(replyId))
                        .stream().mapToInt(Revision::revision).max().orElse(0)
                + 1;
    }

    private List<Revision> of(UUID threadId, UUID replyId) {
        return rows.stream()
                .filter(row -> row.threadId().equals(threadId) && Objects.equals(row.replyId(), replyId))
                .toList();
    }

    private List<Revision> ofReply(UUID replyId) {
        return rows.stream().filter(row -> replyId.equals(row.replyId())).toList();
    }

    private static List<Revision> page(List<Revision> rows, int page, int size) {
        return rows.stream()
                .sorted(Comparator.comparingInt(Revision::revision).reversed())
                .skip((long) page * size)
                .limit(size)
                .toList();
    }
}
