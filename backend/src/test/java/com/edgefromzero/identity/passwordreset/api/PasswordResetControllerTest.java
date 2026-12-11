package com.edgefromzero.identity.passwordreset.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.passwordreset.application.ForgotPassword;
import com.edgefromzero.identity.passwordreset.application.SetPassword;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer only, no Docker: mapping, validation and error answers of the three endpoints of IDN-06. */
@WebMvcTest(controllers = PasswordResetController.class)
@Import({
    SecurityConfig.class,
    WebSliceSecurityTestConfig.class,
    com.edgefromzero.common.web.RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    PasswordResetController.class
})
class PasswordResetControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ForgotPassword forgotPassword;

    @MockitoBean
    private SetPassword setPassword;

    @MockitoBean
    private ClientIpResolver clientIps;

    @Test
    void forgot_validEmail_is202WithAnEmptyBody() throws Exception {
        mvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bob@example.com\"}"))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        verify(forgotPassword).forgot("bob@example.com");
    }

    @Test
    void forgot_missingEmail_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(forgotPassword);
    }

    @Test
    void forgot_malformedEmail_isValidationFailed() throws Exception {
        doThrow(new BusinessException(CommonErrorCode.VALIDATION_FAILED, "Enter a valid email address."))
                .when(forgotPassword)
                .forgot(any());

        mvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nope\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void forgot_otherMethod_isNotAllowed() throws Exception {
        mvc.perform(get("/api/v1/auth/password/forgot")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void reset_validBody_is204() throws Exception {
        mvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\",\"newPassword\":\"a-long-new-passphrase\"}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(setPassword).reset(any(), any(), any());
    }

    @Test
    void reset_blankToken_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\" \",\"newPassword\":\"a-long-new-passphrase\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(setPassword);
    }

    @Test
    void reset_invalidToken_is400TokenInvalid() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.TOKEN_INVALID, "This link is invalid or expired."))
                .when(setPassword)
                .reset(any(), any(), any());

        mvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\",\"newPassword\":\"a-long-new-passphrase\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void reset_weakPassword_is400PasswordTooWeak() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.PASSWORD_TOO_WEAK, "Too weak."))
                .when(setPassword)
                .reset(any(), any(), any());

        mvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\",\"newPassword\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_WEAK"));
    }

    @Test
    void accept_validBody_is204() throws Exception {
        mvc.perform(post("/api/v1/auth/invitation/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\",\"password\":\"a-long-new-passphrase\"}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(setPassword).acceptInvitation(any(), any(), any());
    }

    @Test
    void accept_missingPassword_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/auth/invitation/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(setPassword);
    }

    @Test
    void accept_invalidToken_is400TokenInvalid() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.TOKEN_INVALID, "This link is invalid or expired."))
                .when(setPassword)
                .acceptInvitation(any(), any(), any());

        mvc.perform(post("/api/v1/auth/invitation/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\",\"password\":\"a-long-new-passphrase\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
