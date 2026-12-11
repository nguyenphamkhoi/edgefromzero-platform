package com.edgefromzero.common.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * What the OpenAPI document needs beyond the controllers (Phase 1 retrospective R6, R7): {@code required} lists for
 * record components, and the problem document with {@code code} typed as {@code ErrorCodeValue}, the enum of every
 * error code. The API document is served only by the local profile; {@code scripts/gen-api.sh} turns it into
 * {@code frontend/src/shared/types/api.ts}.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiSchemaConfig {

    public static final String ERROR_CODE_SCHEMA = "ErrorCodeValue";
    public static final String PROBLEM_SCHEMA = "ProblemDetail";
    public static final String FIELD_PROBLEM_SCHEMA = "FieldProblem";

    private static final String BASE_PACKAGE = "com.edgefromzero";
    private static final String REF = "#/components/schemas/";

    @Bean
    RequiredRecordComponents requiredRecordComponents() {
        return new RequiredRecordComponents();
    }

    @Bean
    OpenApiCustomizer problemDocumentSchemas() {
        return openApi -> {
            var errorCodes = new StringSchema();
            errorCodes.setEnum(List.copyOf(ErrorCodeCatalog.codes(BASE_PACKAGE)));
            errorCodes.setDescription("Every value of the `code` property of a problem document.");

            Schema<?> fieldProblem = new ObjectSchema()
                    .addProperty("field", new StringSchema())
                    .addProperty("message", new StringSchema())
                    .required(List.of("field", "message"));

            Schema<?> problem = new ObjectSchema()
                    .description("RFC 7807 problem document of every error answer.")
                    .addProperty("type", new StringSchema().format("uri"))
                    .addProperty("title", new StringSchema())
                    .addProperty("status", new IntegerSchema())
                    .addProperty("detail", new StringSchema())
                    .addProperty("instance", new StringSchema().format("uri"))
                    .addProperty("code", new Schema<>().$ref(REF + ERROR_CODE_SCHEMA))
                    .addProperty(
                            "errors",
                            new ArraySchema()
                                    .items(new Schema<>().$ref(REF + FIELD_PROBLEM_SCHEMA))
                                    .description(
                                            "The rejected fields with VALIDATION_FAILED; the rejected setting key with SETTING_INVALID."))
                    .required(List.of("title", "status", "code"));

            if (openApi.getComponents() == null) {
                openApi.setComponents(new Components());
            }
            openApi.getComponents()
                    .addSchemas(ERROR_CODE_SCHEMA, errorCodes)
                    .addSchemas(FIELD_PROBLEM_SCHEMA, fieldProblem)
                    .addSchemas(PROBLEM_SCHEMA, problem);
        };
    }
}
