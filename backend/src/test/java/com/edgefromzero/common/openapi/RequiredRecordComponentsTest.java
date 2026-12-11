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

    @SuppressWarnings("rawtypes")
    private static Map<String, Schema> read(Class<?> type) {
        var converters = new ModelConverters();
        converters.addConverter(new RequiredRecordComponents());
        return converters.readAll(type);
    }
}
