package com.edgefromzero.common.openapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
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
    private static final String NULLABLE = "Nullable";

    @Override
    public Schema<?> resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        if (!chain.hasNext()) {
            return null;
        }
        var next = chain.next();
        var raw = type.getType() == null
                ? null
                : Json.mapper().constructType(type.getType()).getRawClass();
        if (raw == null || !raw.isRecord()) {
            return next.resolve(type, context, chain);
        }
        var nullableReference = next.isOpenapi31() && isNullable(type.getCtxAnnotations());
        Schema<?> schema = next.resolve(nullableReference ? withoutNullable(type) : type, context, chain);
        if (schema == null) {
            return null;
        }
        markRequired(definition(schema, context), raw);
        return nullableReference ? nullableReference(schema) : schema;
    }

    /**
     * swagger-core applies {@code @Nullable} of a property to the schema it resolves for the property's type. For a
     * record that schema is the shared model, which then becomes {@code type: null}; so the record is resolved without
     * the annotation, and the property becomes {@code oneOf: [{$ref}, {type: null}]}, which {@code openapi-typescript}
     * turns into {@code X | null}.
     */
    private static Schema<?> nullableReference(Schema<?> schema) {
        if (schema.get$ref() == null && schema.getName() == null) {
            return schema;
        }
        var ref = schema.get$ref() != null ? schema.get$ref() : REF_PREFIX + schema.getName();
        return new JsonSchema().oneOf(List.of(new JsonSchema().$ref(ref), new JsonSchema().types(Set.of("null"))));
    }

    private static boolean isNullable(Annotation[] annotations) {
        return annotations != null && Arrays.stream(annotations).anyMatch(RequiredRecordComponents::isNullable);
    }

    private static boolean isNullable(Annotation annotation) {
        return annotation.annotationType().getSimpleName().equals(NULLABLE);
    }

    private static AnnotatedType withoutNullable(AnnotatedType type) {
        var annotations = Arrays.stream(type.getCtxAnnotations())
                .filter(annotation -> !isNullable(annotation))
                .toArray(Annotation[]::new);
        return new AnnotatedType(type.getType())
                .name(type.getName())
                .parent(type.getParent())
                .ctxAnnotations(annotations)
                .components(type.getComponents())
                .jsonViewAnnotation(type.getJsonViewAnnotation())
                .includePropertiesWithoutJSONView(type.isIncludePropertiesWithoutJSONView())
                .jsonUnwrappedHandler(type.getJsonUnwrappedHandler())
                .propertyName(type.getPropertyName())
                .resolveAsRef(type.isResolveAsRef())
                .resolveEnumAsRef(type.isResolveEnumAsRef())
                .schemaProperty(type.isSchemaProperty())
                .skipOverride(type.isSkipOverride())
                .skipJsonIdentity(type.isSkipJsonIdentity())
                .skipSchemaName(type.isSkipSchemaName())
                .subtype(type.isSubtype());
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
        return Arrays.stream(element.getAnnotations()).anyMatch(RequiredRecordComponents::isNullable)
                || leftOutWhenEmpty(element);
    }

    private static boolean leftOutWhenEmpty(AnnotatedElement element) {
        var include = element.getAnnotation(JsonInclude.class);
        return include != null
                && include.value() != JsonInclude.Include.ALWAYS
                && include.value() != JsonInclude.Include.USE_DEFAULTS;
    }
}
