package com.edgefromzero.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RequestIdFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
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
            org.springdoc.core.properties.SpringDocConfigProperties.class,
            org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration.class,
            org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration.class
        })
@Import({
    SecurityConfig.class,
    com.edgefromzero.common.web.RateLimitConfig.class,
    com.edgefromzero.common.web.ClientIpResolver.class,
    com.edgefromzero.common.time.ClockConfig.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    OpenApiDocumentIT.ControllerDependencyMocks.class
})
class OpenApiDocumentIT {

    @Autowired
    private MockMvc mvc;

    @Test
    void apiDocs_withAllControllers_isOpenApi3DocumentAndIsWrittenOnRequest() throws Exception {
        var body = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        JsonNode document = new ObjectMapper().readTree(body);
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
