package com.edgefromzero.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class EventSubscriberRegistryTest {

    static class Good {
        @EventSubscriber(
                name = "forum.thread-creator",
                patterns = {"content.post.published", "identity.user.#"},
                schema = "forum")
        public void on(EventEnvelope e) {}
    }

    static class SameName {
        @EventSubscriber(name = "forum.thread-creator", patterns = "x.y.z", schema = "forum")
        public void on(EventEnvelope e) {}
    }

    static class WrongSignature {
        @EventSubscriber(name = "bad.signature", patterns = "x.y.z", schema = "forum")
        public void on(String e) {}
    }

    static class UnknownSchema {
        @EventSubscriber(name = "bad.schema", patterns = "x.y.z", schema = "public")
        public void on(EventEnvelope e) {}
    }

    static class Failing {
        @EventSubscriber(name = "failing", patterns = "x.y.z", schema = "forum")
        public void on(EventEnvelope e) {
            throw new IllegalStateException("boom");
        }
    }

    @Test
    void postProcess_registersAnnotatedMethod() {
        var registry = new EventSubscriberRegistry();

        registry.postProcessAfterInitialization(new Good(), "good");

        assertThat(registry.all()).singleElement().satisfies(s -> {
            assertThat(s.name()).isEqualTo("forum.thread-creator");
            assertThat(s.schema()).isEqualTo("forum");
            assertThat(s.transactional()).isTrue();
        });
    }

    @Test
    void matching_returnsOnlySubscribersWithAMatchingPattern() {
        var registry = new EventSubscriberRegistry();
        registry.postProcessAfterInitialization(new Good(), "good");

        assertThat(registry.matching("content.post.published")).hasSize(1);
        assertThat(registry.matching("identity.user.banned")).hasSize(1);
        assertThat(registry.matching("forum.reply.created")).isEmpty();
    }

    @Test
    void postProcess_duplicateName_failsStartup() {
        var registry = new EventSubscriberRegistry();
        registry.postProcessAfterInitialization(new Good(), "good");

        assertThatThrownBy(() -> registry.postProcessAfterInitialization(new SameName(), "same"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("forum.thread-creator");
    }

    @Test
    void postProcess_wrongSignature_failsStartup() {
        var registry = new EventSubscriberRegistry();

        assertThatThrownBy(() -> registry.postProcessAfterInitialization(new WrongSignature(), "bad"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void postProcess_unknownSchema_failsStartup() {
        var registry = new EventSubscriberRegistry();

        assertThatThrownBy(() -> registry.postProcessAfterInitialization(new UnknownSchema(), "bad"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invoke_subscriberThrows_rethrowsTheOriginalException() {
        var registry = new EventSubscriberRegistry();
        registry.postProcessAfterInitialization(new Failing(), "failing");
        var subscription = registry.byName("failing");

        assertThatThrownBy(() -> subscription.invoke(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("boom");
    }
}
