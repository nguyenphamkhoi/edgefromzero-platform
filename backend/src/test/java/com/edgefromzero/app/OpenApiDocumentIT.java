package com.edgefromzero.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.openapi.OpenApiSchemaConfig;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RestController;

/**
 * Builds the OpenAPI document from the web layer only: every controller, each constructor dependency of a controller a
 * generated mock, no DataSource, Flyway or JPA. It needs no Docker and no change for a new controller. With
 * {@code -Dopenapi.write=true} it writes the document to {@code openapi.output} (default
 * {@code target/openapi.json}); {@code scripts/gen-api.sh} does that.
 */
@WebMvcTest(properties = "springdoc.api-docs.enabled=true")
@ImportAutoConfiguration(
        classes = {
            org.springdoc.core.configuration.SpringDocConfiguration.class,
            org.springdoc.core.configuration.SpringDocSecurityConfiguration.class,
            org.springdoc.core.properties.SpringDocConfigProperties.class,
            org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration.class,
            org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration.class
        })
@Import({
    SecurityConfig.class,
    com.edgefromzero.common.web.WebSliceSecurityTestConfig.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    OpenApiSchemaConfig.class,
    OpenApiDocumentIT.ControllerDependencyMocks.class
})
class OpenApiDocumentIT {

    @Autowired
    private MockMvc mvc;

    /** springdoc names a second method of the same name {@code <name>_1}, which renames the generated function. */
    private static final Pattern NUMBERED_OPERATION_ID = Pattern.compile(".*_\\d+$");

    @Test
    void apiDocs_withAllControllers_isOpenApi3DocumentAndIsWrittenOnRequest() throws Exception {
        JsonNode document = document();
        assertThat(document.path("openapi").asText()).startsWith("3.");
        assertThat(document.has("paths")).isTrue();

        if (Boolean.getBoolean("openapi.write")) {
            var target = Path.of(System.getProperty("openapi.output", "target/openapi.json"));
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(
                    target, new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(document));
        }
    }

    @Test
    void apiDocs_operationIds_noneEndsInANumberSuffix() throws Exception {
        var operationIds = new ArrayList<String>();
        document()
                .path("paths")
                .forEach(path -> path.forEach(operation -> {
                    if (operation.has("operationId")) {
                        operationIds.add(operation.path("operationId").asText());
                    }
                }));

        assertThat(operationIds).isNotEmpty();
        assertThat(operationIds)
                .as("controller methods need unique names (CODING_RULES, Backend)")
                .noneMatch(id -> NUMBERED_OPERATION_ID.matcher(id).matches());
    }

    @Test
    void apiDocs_errorCodeValue_listsTheCodesOfEveryErrorCodeEnumAndTypesTheProblemCode() throws Exception {
        var schemas = document().path("components").path("schemas");
        var values = new ArrayList<String>();
        schemas.path("ErrorCodeValue").path("enum").forEach(value -> values.add(value.asText()));

        var expected = Stream.of(CommonErrorCode.values(), IdentityErrorCode.values(), NotificationErrorCode.values())
                .flatMap(Arrays::stream)
                .map(ErrorCode::code)
                .toList();
        assertThat(schemas.path("ErrorCodeValue").path("type").asText()).isEqualTo("string");
        assertThat(values).containsAll(expected).doesNotHaveDuplicates().isSorted();
        assertThat(schemas.path("ProblemDetail")
                        .path("properties")
                        .path("code")
                        .path("$ref")
                        .asText())
                .isEqualTo("#/components/schemas/ErrorCodeValue");
        assertThat(texts(schemas.path("ProblemDetail").path("required"))).contains("code", "status");
    }

    @Test
    void apiDocs_recordComponents_areRequiredUnlessNullableOrLeftOutOfTheJson() throws Exception {
        var schemas = document().path("components").path("schemas");

        assertThat(texts(schemas.path("ProfileView").path("required")))
                .contains("id", "email", "emailVerified", "handle", "displayName", "roles", "createdAt")
                .doesNotContain("bio", "websiteUrl", "avatarUrl", "handleChangeableAt");
        assertThat(texts(schemas.path("PublicProfile").path("required")))
                .contains("handle", "trustLevel", "roles")
                .doesNotContain("sanctions", "bio");
        assertThat(texts(schemas.path("LoginResponse").path("required"))).containsExactly("mfaRequired");
        assertThat(texts(schemas.path("RegisterRequest").path("required")))
                .contains("email", "password", "displayName", "handle")
                .doesNotContain("website", "captchaToken");
        assertThat(schemas.path("UpdateProfileRequest").has("required")).isFalse();
    }

    @Test
    void apiDocs_nullableRecordComponentOfARecordType_isANullableReferenceToAnObjectSchema() throws Exception {
        var schemas = document().path("components").path("schemas");

        assertThat(schemas.path("AuthorView").path("type").asText()).isEqualTo("object");
        assertThat(texts(schemas.path("AuthorView").path("required"))).contains("id", "handle", "displayName");
        for (var holder : List.of("PostView", "PostListItem")) {
            var author = schemas.path(holder).path("properties").path("author");
            assertThat(author.path("oneOf").path(0).path("$ref").asText())
                    .as(holder + ".author")
                    .isEqualTo("#/components/schemas/AuthorView");
            assertThat(author.path("oneOf").path(1).path("type").asText()).isEqualTo("null");
            assertThat(texts(schemas.path(holder).path("required"))).doesNotContain("author");
        }
        for (var holder : List.of("CategoryView", "AdminCategoryView")) {
            var latest = schemas.path(holder).path("properties").path("latest");
            assertThat(latest.path("oneOf").path(0).path("$ref").asText())
                    .as(holder + ".latest")
                    .isEqualTo("#/components/schemas/LatestThread");
            assertThat(latest.path("oneOf").path(1).path("type").asText()).isEqualTo("null");
        }
        assertThat(schemas.path("LatestThread").path("type").asText()).isEqualTo("object");
    }

    @Test
    void apiDocs_authenticationPrincipal_isNoRequestParameter() throws Exception {
        var document = document();
        var parameters = new ArrayList<String>();
        document.path("paths")
                .forEach(path -> path.forEach(operation -> operation
                        .path("parameters")
                        .forEach(parameter ->
                                parameters.add(parameter.path("name").asText()))));

        assertThat(parameters).doesNotContain("jwt");
        assertThat(document.path("components").path("schemas").has("Jwt")).isFalse();
    }

    private JsonNode document() throws Exception {
        var body = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return new ObjectMapper().readTree(body);
    }

    private static List<String> texts(JsonNode array) {
        var result = new ArrayList<String>();
        array.forEach(item -> result.add(item.asText()));
        return result;
    }

    /** Registers a Mockito mock for every constructor parameter type of a controller that has no bean yet. */
    @TestConfiguration(proxyBeanMethods = false)
    static class ControllerDependencyMocks {

        @Bean
        static BeanFactoryPostProcessor controllerDependencyMocksProcessor() {
            return new BeanFactoryPostProcessor() {
                @Override
                public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
                    var registry = (BeanDefinitionRegistry) beanFactory;
                    for (var name : beanFactory.getBeanDefinitionNames()) {
                        var type = beanFactory.getType(name, false);
                        if (type == null
                                || !type.getName().startsWith("com.edgefromzero.")
                                || !type.isAnnotationPresent(RestController.class)) {
                            continue;
                        }
                        Arrays.stream(type.getDeclaredConstructors())
                                .map(Constructor::getParameterTypes)
                                .flatMap(Arrays::stream)
                                .distinct()
                                .filter(dependency ->
                                        beanFactory.getBeanNamesForType(dependency, true, false).length == 0)
                                .forEach(dependency -> registry.registerBeanDefinition(
                                        "mock#" + dependency.getName(), mockDefinition(dependency)));
                    }
                }
            };
        }

        private static <T> RootBeanDefinition mockDefinition(Class<T> type) {
            return new RootBeanDefinition(type, () -> Mockito.mock(type));
        }
    }
}
