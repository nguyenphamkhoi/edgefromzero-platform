package com.edgefromzero.content.topic.application;

import com.edgefromzero.content.topic.domain.Topic;
import com.edgefromzero.content.topic.domain.TopicName;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code content.topics} and the link table {@code content.post_topics}. */
public interface TopicStore {

    /**
     * The Topics of these names, created when missing (a concurrent creation of the same slug is not an error), in the
     * order of {@code names}.
     */
    List<Topic> findOrCreate(List<TopicName> names, String actor, Instant now);

    /** The Topics of each Post among {@code postIds}, sorted by name, in one query; a Post without any is absent. */
    Map<UUID, List<Topic>> topicsOf(Collection<UUID> postIds);

    /** Makes {@code topicIds} the Post's exact set of Topics. */
    void replaceForPost(UUID postId, Collection<UUID> topicIds, Instant now);

    /** The Topic of {@code slug}, whatever its Posts' status (CMS-05). */
    Optional<Topic> findBySlug(String slug);
}
