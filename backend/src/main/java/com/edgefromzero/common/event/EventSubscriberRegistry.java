package com.edgefromzero.common.event;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;

/**
 * Finds every {@link EventSubscriber} method while the beans are created and keeps it by name. A wrong declaration (an
 * unknown schema, a second subscriber with the same name, a method that is not {@code void on(EventEnvelope)}) stops the
 * start-up.
 */
@Component
public class EventSubscriberRegistry implements BeanPostProcessor {

    /** One subscriber method: {@code method} is invocable on {@code bean} (the proxy, when there is one). */
    public record Subscription(
            String name, String schema, List<String> patterns, boolean transactional, Object bean, Method method) {

        public boolean matches(String eventType) {
            return patterns.stream().anyMatch(pattern -> TopicPattern.matches(pattern, eventType));
        }

        public void invoke(EventEnvelope envelope) throws Exception {
            try {
                method.invoke(bean, envelope);
            } catch (java.lang.reflect.InvocationTargetException e) {
                if (e.getCause() instanceof Exception cause) {
                    throw cause;
                }
                throw e;
            }
        }
    }

    private final Map<String, Subscription> byName = new LinkedHashMap<>();

    @Override
    public synchronized Object postProcessAfterInitialization(Object bean, String beanName) {
        var targetClass = AopUtils.getTargetClass(bean);
        ReflectionUtils.doWithMethods(targetClass, method -> register(bean, targetClass, method), method -> {
            return AnnotatedElementUtils.hasAnnotation(method, EventSubscriber.class);
        });
        return bean;
    }

    private void register(Object bean, Class<?> targetClass, Method method) {
        var annotation = AnnotatedElementUtils.findMergedAnnotation(method, EventSubscriber.class);
        var where = targetClass.getName() + "#" + method.getName();
        if (method.getParameterCount() != 1
                || method.getParameterTypes()[0] != EventEnvelope.class
                || method.getReturnType() != void.class
                || !java.lang.reflect.Modifier.isPublic(method.getModifiers())) {
            throw new IllegalStateException("A subscriber must be public void m(EventEnvelope): " + where);
        }
        if (annotation.patterns().length == 0) {
            throw new IllegalStateException("A subscriber needs at least one pattern: " + where);
        }
        var invocable = AopUtils.selectInvocableMethod(method, bean.getClass());
        var subscription = new Subscription(
                annotation.name(),
                EventSchemas.require(annotation.schema()),
                List.of(annotation.patterns()),
                annotation.transactional(),
                bean,
                invocable);
        if (byName.putIfAbsent(subscription.name(), subscription) != null) {
            throw new IllegalStateException("Two subscribers are named " + subscription.name() + ": " + where);
        }
    }

    /** Every subscriber, in registration order. */
    public synchronized List<Subscription> all() {
        return new ArrayList<>(byName.values());
    }

    /** The subscribers whose patterns match the event type. */
    public synchronized List<Subscription> matching(String eventType) {
        return byName.values().stream().filter(s -> s.matches(eventType)).toList();
    }

    public synchronized Subscription byName(String name) {
        return byName.get(name);
    }
}
