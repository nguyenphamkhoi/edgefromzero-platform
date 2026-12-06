package com.edgefromzero.app;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RequestIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = ErrorHandlingTest.ProbeController.class)
@Import({
    SecurityConfig.class,
    com.edgefromzero.common.web.RateLimitConfig.class,
    com.edgefromzero.common.web.ClientIpResolver.class,
    com.edgefromzero.common.time.ClockConfig.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    ErrorHandlingTest.ProbeController.class
})
class ErrorHandlingTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void businessException_isAnsweredWithItsStatusAndCode() throws Exception {
        mvc.perform(get("/api/v1/public/business"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("No such thing."));
    }

    @Test
    void invalidBody_isValidationFailedWithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/public/echo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].message").exists());
    }

    @Test
    void malformedBody_isMalformedRequest() throws Exception {
        mvc.perform(post("/api/v1/public/echo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void unsupportedMediaType_isAProblemWithCode() throws Exception {
        mvc.perform(post("/api/v1/public/echo")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void wrongMethod_isMethodNotAllowedWithAllowHeader() throws Exception {
        mvc.perform(get("/api/v1/public/echo"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "POST"))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void unknownPath_isNotFoundProblem() throws Exception {
        mvc.perform(get("/no/such/path"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void unexpectedException_isInternalErrorWithoutItsMessage() throws Exception {
        mvc.perform(get("/api/v1/public/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @Test
    void protectedPath_withoutToken_isUnauthenticated() throws Exception {
        mvc.perform(get("/api/v1/private/thing"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void protectedPath_withUser_isReachable() throws Exception {
        mvc.perform(get("/api/v1/private/thing").with(user("member"))).andExpect(status().isOk());
    }

    @Test
    void accessDeniedInsideController_isForbiddenProblem() throws Exception {
        mvc.perform(get("/api/v1/private/denied").with(user("member")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void everyResponse_carriesARequestId() throws Exception {
        mvc.perform(get("/api/v1/public/business").header("X-Request-Id", "req-12345678"))
                .andExpect(header().string("X-Request-Id", "req-12345678"));
    }

    @RestController
    static class ProbeController {

        record Echo(@NotBlank String name) {}

        @GetMapping("/api/v1/public/business")
        String business() {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "No such thing.");
        }

        @PostMapping("/api/v1/public/echo")
        Echo echo(@Valid @RequestBody Echo body) {
            return body;
        }

        @GetMapping("/api/v1/public/boom")
        String boom() {
            throw new IllegalStateException("secret internals");
        }

        @GetMapping("/api/v1/private/thing")
        String thing() {
            return "ok";
        }

        @GetMapping("/api/v1/private/denied")
        String denied() {
            throw new org.springframework.security.access.AccessDeniedException("no");
        }
    }
}
