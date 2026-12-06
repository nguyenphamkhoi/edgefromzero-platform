package com.edgefromzero.identity.account.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.RegisterAccount;
import com.edgefromzero.identity.account.application.RegisterCommand;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer only, no Docker: the register endpoint's mapping, validation and error answers. */
@WebMvcTest(controllers = RegisterController.class)
@Import({
    SecurityConfig.class,
    WebSliceSecurityTestConfig.class,
    com.edgefromzero.common.web.RateLimitFilter.class, // this test's own boot configuration scans no filter
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    RegisterController.class
})
class RegisterControllerTest {

    private static final String BODY = """
            {"email":"bob@example.com","password":"correct horse battery","displayName":"Bob","handle":"bob_1"}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private RegisterAccount registerAccount;

    @Test
    void register_validRequestWithoutToken_is202WithAnEmptyBodyAndPassesTheCommand() throws Exception {
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        var command = ArgumentCaptor.forClass(RegisterCommand.class);
        verify(registerAccount).register(command.capture(), eq("127.0.0.1"));
        org.assertj.core.api.Assertions.assertThat(command.getValue().handle()).isEqualTo("bob_1");
        org.assertj.core.api.Assertions.assertThat(command.getValue().website()).isNull();
    }

    @Test
    void register_missingFields_isValidationFailedWithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"displayName\":\"Bob\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(3));

        verifyNoInteractions(registerAccount);
    }

    @Test
    void register_reservedHandle_is400WithItsCode() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.HANDLE_RESERVED, "This handle is reserved."))
                .when(registerAccount)
                .register(any(), any());

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HANDLE_RESERVED"));
    }

    @Test
    void register_weakPassword_is400WithItsCode() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.PASSWORD_TOO_WEAK, "weak"))
                .when(registerAccount)
                .register(any(), any());

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_WEAK"));
    }

    @Test
    void register_takenHandle_is409WithItsCode() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.HANDLE_TAKEN, "This handle is taken."))
                .when(registerAccount)
                .register(any(), any());

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDLE_TAKEN"));
    }

    @Test
    void register_overTheAttemptLimit_is429WithRetryAfter() throws Exception {
        doThrow(new RateLimitedException(1800)).when(registerAccount).register(any(), any());

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "1800"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void register_isPublic_noTokenNeeded() throws Exception {
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isAccepted());
    }

    @Test
    void register_otherMethod_isNotAllowed() throws Exception {
        mvc.perform(get("/api/v1/auth/register")).andExpect(status().isMethodNotAllowed());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
