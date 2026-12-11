package com.edgefromzero.forum.readtracking;

import com.edgefromzero.forum.readtracking.application.FirstUnread;
import com.edgefromzero.forum.readtracking.application.ReadState;
import com.edgefromzero.forum.readtracking.application.ReadStateStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * An in-memory {@link ReadStateStore}: positions only move forward; the Threads a ping can find, the Unread counts and the
 * first Unread Replies are set by the test (they come from Replies this store does not hold).
 */
public class FakeReadStateStore implements ReadStateStore {

    public final Map<Long, SeenThread> threads = new HashMap<>();
    public final Map<UUID, Integer> unread = new HashMap<>();
    public final Map<UUID, FirstUnread> firstUnread = new HashMap<>();
    public final List<String> authorMoves = new ArrayList<>();
    private final Map<Key, Integer> positions = new HashMap<>();

    private record Key(UUID userId, UUID threadId) {}

    public Integer position(UUID userId, UUID threadId) {
        return positions.get(new Key(userId, threadId));
    }

    @Override
    public Optional<SeenThread> findSeenThread(long threadNumber) {
        return Optional.ofNullable(threads.get(threadNumber));
    }

    @Override
    public void advance(UUID userId, UUID threadId, int lastReadNumber, Instant at) {
        positions.merge(new Key(userId, threadId), lastReadNumber, Math::max);
    }

    @Override
    public void advanceAuthor(UUID userId, UUID threadId, int replyNumber, Instant at) {
        authorMoves.add(userId + "@" + threadId + "#" + replyNumber);
    }

    @Override
    public Map<UUID, ReadState> readStates(UUID userId, Collection<UUID> threadIds) {
        var result = new HashMap<UUID, ReadState>();
        for (var id : threadIds) {
            result.put(id, new ReadState(position(userId, id), unread.getOrDefault(id, 0)));
        }
        return result;
    }

    @Override
    public Optional<FirstUnread> firstUnread(UUID userId, UUID threadId, int pageSize) {
        return Optional.ofNullable(firstUnread.get(threadId));
    }

    @Override
    public int deleteOf(UUID userId) {
        var before = positions.size();
        positions.keySet().removeIf(key -> key.userId().equals(userId));
        return before - positions.size();
    }

    @Override
    public List<ExportedReadThread> readThreadsOf(UUID userId) {
        var numbers = new HashMap<UUID, Long>();
        threads.forEach((number, thread) -> numbers.put(thread.id(), number));
        return positions.entrySet().stream()
                .filter(entry -> entry.getKey().userId().equals(userId))
                .map(entry -> new ExportedReadThread(numbers.get(entry.getKey().threadId()), entry.getValue()))
                .sorted((a, b) -> Long.compare(a.threadNumber(), b.threadNumber()))
                .toList();
    }
}
