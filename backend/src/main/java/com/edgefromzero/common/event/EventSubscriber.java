package com.edgefromzero.common.event;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a public method {@code void on(EventEnvelope e)} of a Spring bean in a module's {@code infrastructure} package
 * as a subscriber (ADR 0004).
 *
 * <p>{@link #name()} is unique across the application and is the subscriber's key in the inbox. {@link #patterns()}
 * match the event type word by word: {@code *} is one word, {@code #} zero or more. {@link #schema()} is the
 * subscriber's own module, whose inbox records what it processed. {@link #transactional()} {@code false} is for a call
 * to an outside system (an SMTP send): the inbox row is then written after the call succeeded.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface EventSubscriber {

    String name();

    String[] patterns();

    String schema();

    boolean transactional() default true;
}
