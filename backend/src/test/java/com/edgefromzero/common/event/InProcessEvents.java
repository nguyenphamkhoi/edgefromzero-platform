package com.edgefromzero.common.event;

import org.springframework.stereotype.Component;

/**
 * Test helper: delivers an envelope to one subscriber in the test's own thread, with the inbox check and the
 * subscriber's own transaction, exactly as the relay does. It lives in the test sources of the one Maven module, so every
 * module's tests see it.
 */
@Component
public class InProcessEvents {

    private final EventSubscriberRegistry registry;
    private final SubscriberDelivery delivery;

    public InProcessEvents(EventSubscriberRegistry registry, SubscriberDelivery delivery) {
        this.registry = registry;
        this.delivery = delivery;
    }

    /** Throws the subscriber's own exception (checked ones wrapped); an unknown name is an error of the test. */
    public void deliverTo(String subscriberName, EventEnvelope envelope) {
        var subscription = registry.byName(subscriberName);
        if (subscription == null) {
            throw new IllegalArgumentException("No subscriber is named " + subscriberName);
        }
        try {
            delivery.deliver(subscription, envelope);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
