package com.edgefromzero.common.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Schema;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.lang.Nullable;

class RequiredRecordComponentsTest {

    record Sample(String name, @Nullable String bio, int count, List<String> tags, Nested nested) {}

    record Nested(Instant at, @Nullable Instant until) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record LeftOut(String token, boolean flag) {}

    record WithIncludedComponent(
            String name,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> extras) {}

    record Request(@NotBlank String email, @Nullable String website) {}

    record Holder(String name, @Nullable Nested nested) {}

    record PlainHolder(Nested nested) {}

    static class NotARecord {
        public String value;
    }

    @Test
    void resolve_record_marksNonNullableComponentsRequired() {
        var schemas = read(Sample.class);

        assertThat(schemas.get("Sample").getRequired()).containsExactlyInAnyOrder("name", "count", "tags", "nested");
    }

    @Test
    void resolve_nestedRecordReachedThroughAProperty_isMarkedToo() {
        var schemas = read(Sample.class);

        assertThat(schemas.get("Nested").getRequired()).containsExactly("at");
    }

    @Test
    void resolve_jsonIncludeOnTheRecord_keepsOnlyPrimitivesRequired() {
        assertThat(read(LeftOut.class).get("LeftOut").getRequired()).containsExactly("flag");
    }

    @Test
    void resolve_jsonIncludeOnAComponent_keepsThatComponentOptional() {
        assertThat(read(WithIncludedComponent.class)
                        .get("WithIncludedComponent")
                        .getRequired())
                .containsExactly("name");
    }

    @Test
    void resolve_nullableRequestComponent_staysOptional() {
        assertThat(read(Request.class).get("Request").getRequired()).containsExactly("email");
    }

    @Test
    void resolve_classThatIsNotARecord_isLeftAlone() {
        assertThat(read(NotARecord.class).get("NotARecord").getRequired()).isNull();
    }

    @Test
    void resolve_nullableNestedRecordInOpenApi31_isANullableReferenceAndTheModelStaysAnObject() {
        var schemas = read31(Holder.class);

        assertThat(schemas.get("Nested").getTypes()).containsExactly("object");
        assertThat(schemas.get("Nested").getProperties()).containsKeys("at", "until");
        Schema<?> nested = property(schemas.get("Holder"), "nested");
        assertThat(nested.get$ref()).isNull();
        assertThat(nested.getTypes()).isNull();
        assertThat(nested.getOneOf()).hasSize(2);
        assertThat(nested.getOneOf().get(0).get$ref()).isEqualTo("#/components/schemas/Nested");
        assertThat(nested.getOneOf().get(1).getTypes()).containsExactly("null");
        assertThat(schemas.get("Holder").getRequired()).containsExactly("name");
    }

    @Test
    void resolve_nestedRecordInOpenApi31WithoutNullable_staysAPlainRequiredReference() {
        var schemas = read31(PlainHolder.class);

        Schema<?> nested = property(schemas.get("PlainHolder"), "nested");
        assertThat(nested.get$ref()).isEqualTo("#/components/schemas/Nested");
        assertThat(nested.getOneOf()).isNull();
        assertThat(schemas.get("PlainHolder").getRequired()).containsExactly("nested");
    }

    private static Schema<?> property(Schema<?> schema, String name) {
        return schema.getProperties().get(name);
    }

    @SuppressWarnings("rawtypes")
    private static Map<String, Schema> read31(Class<?> type) {
        var converters = new ModelConverters(true);
        converters.addConverter(new RequiredRecordComponents());
        return converters.readAll(type);
    }

    @SuppressWarnings("rawtypes")
    private static Map<String, Schema> read(Class<?> type) {
        var converters = new ModelConverters();
        converters.addConverter(new RequiredRecordComponents());
        return converters.readAll(type);
    }
}
