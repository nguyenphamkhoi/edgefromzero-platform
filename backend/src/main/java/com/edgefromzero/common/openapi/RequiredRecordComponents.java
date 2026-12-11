package com.edgefromzero.common.openapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.stream.Stream;

/**
 * Marks the components of a record {@code required} in the OpenAPI schema, so the generated TypeScript fields are not
 * optional (Phase 1 retrospective R7). A component stays optional when it may be null or absent: a primitive never is;
 * a reference is optional when it is annotated {@code @Nullable} (any annotation of that simple name, usually
 * {@code org.springframework.lang.Nullable}) or left out of the JSON by {@code @JsonInclude} (other than
 * {@code ALWAYS}) on the component or the record.
 */
public class RequiredRecordComponents implements ModelConverter {

    private static final String REF_PREFIX = "#/components/schemas/";

    @Override
    public Schema<?> resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        if (!chain.hasNext()) {
            return null;
        }
        Schema<?> schema = chain.next().resolve(type, context, chain);
        if (schema == null || type.getType() == null) {
            return schema;
        }
        var raw = Json.mapper().constructType(type.getType()).getRawClass();
        if (raw != null && raw.isRecord()) {
            markRequired(definition(schema, context), raw);
        }
        return schema;
    }

    /** The schema with the properties: the resolved one, or the defined model a {@code $ref} points to. */
    private static Schema<?> definition(Schema<?> schema, ModelConverterContext context) {
        var ref = schema.get$ref();
        if (ref == null) {
            return schema;
        }
        var name = ref.startsWith(REF_PREFIX) ? ref.substring(REF_PREFIX.length()) : ref;
        return context.getDefinedModels().get(name);
    }

    static void markRequired(Schema<?> schema, Class<?> record) {
        if (schema == null || schema.getProperties() == null) {
            return;
        }
        var required = schema.getRequired() == null ? new ArrayList<String>() : new ArrayList<>(schema.getRequired());
        for (var component : record.getRecordComponents()) {
            var name = component.getName();
            if (schema.getProperties().containsKey(name) && !required.contains(name) && neverEmpty(record, component)) {
                required.add(name);
            }
        }
        schema.setRequired(required.isEmpty() ? null : required);
    }

    private static boolean neverEmpty(Class<?> record, RecordComponent component) {
        if (component.getType().isPrimitive()) {
            return true;
        }
        if (leftOutWhenEmpty(record)) {
            return false;
        }
        return annotatedElements(record, component).noneMatch(RequiredRecordComponents::mayBeEmpty);
    }

    /** A record component's annotations land on its field, accessor or the component itself, by their targets. */
    private static Stream<AnnotatedElement> annotatedElements(Class<?> record, RecordComponent component) {
        var elements = new ArrayList<AnnotatedElement>();
        elements.add(component);
        elements.add(component.getAccessor());
        Arrays.stream(record.getDeclaredFields())
                .filter(field -> field.getName().equals(component.getName()))
                .forEach(elements::add);
        return elements.stream();
    }

    private static boolean mayBeEmpty(AnnotatedElement element) {
        return Arrays.stream(element.getAnnotations())
                        .anyMatch(annotation ->
                                annotation.annotationType().getSimpleName().equals("Nullable"))
                || leftOutWhenEmpty(element);
    }

    private static boolean leftOutWhenEmpty(AnnotatedElement element) {
        var include = element.getAnnotation(JsonInclude.class);
        return include != null
                && include.value() != JsonInclude.Include.ALWAYS
                && include.value() != JsonInclude.Include.USE_DEFAULTS;
    }
}
