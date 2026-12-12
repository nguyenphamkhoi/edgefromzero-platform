package com.edgefromzero.content.topic.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.content.post.domain.PostRejectedException;
import java.util.List;
import org.junit.jupiter.api.Test;

class TopicNameTest {

    @Test
    void of_name_isTrimmedWithItsSlug() {
        var topic = TopicName.of("  Risk   Management ");

        assertThat(topic.name()).isEqualTo("Risk Management");
        assertThat(topic.slug()).isEqualTo("risk-management");
    }

    @Test
    void of_emptySlugOrBadLength_isRejected() {
        assertThatThrownBy(() -> TopicName.of("???")).isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> TopicName.of(" ")).isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> TopicName.of(null)).isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> TopicName.of("t".repeat(51))).isInstanceOf(PostRejectedException.class);
    }

    @Test
    void of_slugLongerThanTheNameAfterLowerCasing_isCutTo50() {
        var topic = TopicName.of("İ".repeat(50));

        assertThat(topic.slug()).hasSizeLessThanOrEqualTo(50).doesNotEndWith("-");
    }

    @Test
    void forPost_namesWithOneSlug_areOneTopic_firstSpellingWins() {
        var topics = TopicName.forPost(List.of("Risk Management", "risk-management", "RISK management!", "Python"));

        assertThat(topics).extracting(TopicName::name).containsExactly("Risk Management", "Python");
    }

    @Test
    void forPost_noneOrMoreThanFive_isRejected() {
        assertThatThrownBy(() -> TopicName.forPost(List.of())).isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> TopicName.forPost(null)).isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> TopicName.forPost(List.of("a", "b", "c", "d", "e", "f")))
                .isInstanceOf(PostRejectedException.class);
        assertThat(TopicName.forPost(List.of("a", "b", "c", "d", "e", "A"))).hasSize(5);
    }
}
