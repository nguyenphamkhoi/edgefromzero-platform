package com.edgefromzero.content.topic;

import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.content.topic.domain.Topic;
import com.edgefromzero.content.topic.domain.TopicName;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** An in-memory {@link TopicStore}. */
public class FakeTopicStore implements TopicStore {

    private final Map<String, Topic> bySlug = new HashMap<>();
    private final Map<UUID, Set<UUID>> links = new HashMap<>();
    public int topicsOfCalls;

    @Override
    public synchronized List<Topic> findOrCreate(List<TopicName> names, String actor, Instant now) {
        return names.stream()
                .map(name ->
                        bySlug.computeIfAbsent(name.slug(), slug -> new Topic(UUID.randomUUID(), slug, name.name())))
                .toList();
    }

    @Override
    public synchronized Map<UUID, List<Topic>> topicsOf(Collection<UUID> postIds) {
        topicsOfCalls++;
        var byId = new HashMap<UUID, Topic>();
        bySlug.values().forEach(topic -> byId.put(topic.id(), topic));
        var result = new HashMap<UUID, List<Topic>>();
        for (var postId : postIds) {
            var linked = links.get(postId);
            if (linked != null && !linked.isEmpty()) {
                var list = new ArrayList<Topic>();
                linked.forEach(id -> list.add(byId.get(id)));
                list.sort(Comparator.comparing(topic -> topic.name().toLowerCase(Locale.ROOT)));
                result.put(postId, list);
            }
        }
        return result;
    }

    @Override
    public synchronized void replaceForPost(UUID postId, Collection<UUID> topicIds, Instant now) {
        links.put(postId, new LinkedHashSet<>(topicIds));
    }

    @Override
    public synchronized Optional<Topic> findBySlug(String slug) {
        return Optional.ofNullable(bySlug.get(slug));
    }

    public synchronized int count() {
        return bySlug.size();
    }
}
