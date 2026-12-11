package com.edgefromzero.identity.accountchange.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.accountchange.application.ChangePassword;
import com.edgefromzero.identity.accountchange.application.ConfirmEmailChange;
import com.edgefromzero.identity.accountchange.application.RequestEmailChange;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer of IDN-07 with the real resource-server chain and real tokens; the application services are mocked. */
@WebMvcTest(controllers = AccountChangeController.class)
@Import({
    SecurityConfig.class,
    TokenConfig.class,
    TestKeys.class,
    WebSliceSecurityTestConfig.RateLimitBeans.class,
    com.edgefromzero.common.web.RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    AccountChangeController.class
})
class AccountChangeControllerTest {

    private static final String PASSWORD_BODY =
            "{\"currentPassword\":\"old-password-1\",\"newPassword\":\"a-long-new-passphrase\"}";
    private static final String EMAIL_BODY =
            "{\"newEmail\":\"new@example.com\",\"currentPassword\":\"old-password-1\"}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @MockitoBean
    private ChangePassword changePassword;

    @MockitoBean
    private RequestEmailChange requestEmailChange;

    @MockitoBean
    private ConfirmEmailChange confirmEmailChange;

    private String auth(UUID id) {
        return "Bearer " + new TestTokens(issuer).of(id, true, false, Role.MEMBER);
    }

    @Test
    void changePassword_validBody_is204AndPassesTheTokenSubject() throws Exception {
        var id = UUID.randomUUID();

        mvc.perform(put("/api/v1/me/password")
                        .header("Authorization", auth(id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_BODY))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(changePassword)
                .change(eq(id), any(UUID.class), eq("old-password-1"), eq("a-long-new-passphrase"), any());
    }

    @Test
    void changePassword_blankField_isValidationFailed() throws Exception {
        mvc.perform(put("/api/v1/me/password")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\" \",\"newPassword\":\"a-long-new-passphrase\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(changePassword);
    }

    @Test
    void changePassword_noToken_isUnauthorized() throws Exception {
        mvc.perform(put("/api/v1/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(changePassword);
    }

    @Test
    void changePassword_wrongCurrentPassword_is400CurrentPasswordInvalid() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.CURRENT_PASSWORD_INVALID, "Wrong."))
                .when(changePassword)
                .change(any(), any(), any(), any(), any());

        mvc.perform(put("/api/v1/me/password")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
    }

    @Test
    void changePassword_weakNewPassword_is400PasswordTooWeak() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.PASSWORD_TOO_WEAK, "Too weak."))
                .when(changePassword)
                .change(any(), any(), any(), any(), any());

        mvc.perform(put("/api/v1/me/password")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_WEAK"));
    }

    @Test
    void changePassword_noPasswordYet_is409PasswordNotSet() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.PASSWORD_NOT_SET, "No password."))
                .when(changePassword)
                .change(any(), any(), any(), any(), any());

        mvc.perform(put("/api/v1/me/password")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PASSWORD_NOT_SET"));
    }

    @Test
    void changePassword_overTheLimit_is429WithRetryAfter() throws Exception {
        doThrow(new RateLimitedException(120)).when(changePassword).change(any(), any(), any(), any(), any());

        mvc.perform(put("/api/v1/me/password")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "120"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void requestEmailChange_validBody_is202() throws Exception {
        var id = UUID.randomUUID();

        mvc.perform(post("/api/v1/me/email-change")
                        .header("Authorization", auth(id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EMAIL_BODY))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        verify(requestEmailChange).request(id, "new@example.com", "old-password-1");
    }

    @Test
    void requestEmailChange_missingEmail_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/me/email-change")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"old-password-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(requestEmailChange);
    }

    @Test
    void requestEmailChange_noToken_isUnauthorized() throws Exception {
        mvc.perform(post("/api/v1/me/email-change")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EMAIL_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void requestEmailChange_sameAddress_is400EmailUnchanged() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.EMAIL_UNCHANGED, "Same."))
                .when(requestEmailChange)
                .request(any(), any(), any());

        mvc.perform(post("/api/v1/me/email-change")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EMAIL_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_UNCHANGED"));
    }

    @Test
    void requestEmailChange_noPasswordYet_is409PasswordNotSet() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.PASSWORD_NOT_SET, "No password."))
                .when(requestEmailChange)
                .request(any(), any(), any());

        mvc.perform(post("/api/v1/me/email-change")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EMAIL_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PASSWORD_NOT_SET"));
    }

    @Test
    void requestEmailChange_wrongCurrentPassword_is400CurrentPasswordInvalid() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.CURRENT_PASSWORD_INVALID, "Wrong."))
                .when(requestEmailChange)
                .request(any(), any(), any());

        mvc.perform(post("/api/v1/me/email-change")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EMAIL_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
    }

    @Test
    void requestEmailChange_overTheLimit_is429() throws Exception {
        doThrow(new RateLimitedException(30)).when(requestEmailChange).request(any(), any(), any());

        mvc.perform(post("/api/v1/me/email-change")
                        .header("Authorization", auth(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EMAIL_BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void confirm_validBody_is204WithoutAToken() throws Exception {
        mvc.perform(post("/api/v1/auth/email-change/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(confirmEmailChange).confirm(eq("abc"), any());
    }

    @Test
    void confirm_blankToken_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/auth/email-change/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(confirmEmailChange);
    }

    @Test
    void confirm_invalidToken_is400TokenInvalid() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.TOKEN_INVALID, "Invalid."))
                .when(confirmEmailChange)
                .confirm(any(), any());

        mvc.perform(post("/api/v1/auth/email-change/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void confirm_addressTaken_is409EmailTaken() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.EMAIL_TAKEN, "Taken."))
                .when(confirmEmailChange)
                .confirm(any(), any());

        mvc.perform(post("/api/v1/auth/email-change/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
