package com.edgefromzero.identity.totp.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RateLimitFilter;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenClaims;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.identity.totp.application.TwoFactor;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer with the real resource-server chain and real tokens: mapping, validation, auth, staff gate and error answers. */
@WebMvcTest(controllers = TotpController.class)
@Import({
    SecurityConfig.class,
    TokenConfig.class,
    TestKeys.class,
    WebSliceSecurityTestConfig.RateLimitBeans.class,
    RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    TotpController.class
})
class TotpControllerTest {

    private static final String CODE = "{\"code\":\"123456\"}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @MockitoBean
    private TwoFactor twoFactor;

    private UUID ann;
    private String auth;
    private final UUID sessionId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ann = UUID.randomUUID();
        auth = "Bearer " + issuer.issue(new AccessTokenClaims(ann, sessionId, List.of("MEMBER"), List.of(), false));
    }

    @Test
    void setup_authenticated_returnsSecretAndLinkWithoutCaching() throws Exception {
        when(twoFactor.setup(eq(ann), eq(sessionId), any()))
                .thenReturn(new TwoFactor.Setup("ABCDEFGH", "otpauth://totp/x"));

        mvc.perform(post("/api/v1/me/totp/setup").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.secret").value("ABCDEFGH"))
                .andExpect(jsonPath("$.otpauthUrl").value("otpauth://totp/x"));
    }

    @Test
    void setup_withThePasswordInTheBody_passesItWithTheSession() throws Exception {
        when(twoFactor.setup(ann, sessionId, "the-password"))
                .thenReturn(new TwoFactor.Setup("ABCDEFGH", "otpauth://totp/x"));

        mvc.perform(post("/api/v1/me/totp/setup")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"the-password\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").value("ABCDEFGH"));
    }

    @Test
    void setup_wrongPassword_is400AndPasswordTooLong_isValidationFailed() throws Exception {
        when(twoFactor.setup(ann, sessionId, "wrong"))
                .thenThrow(new BusinessException(IdentityErrorCode.CURRENT_PASSWORD_INVALID, "no"));

        mvc.perform(post("/api/v1/me/totp/setup")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"wrong\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        mvc.perform(post("/api/v1/me/totp/setup")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"" + "x".repeat(1025) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void setup_withoutToken_is401() throws Exception {
        mvc.perform(post("/api/v1/me/totp/setup")).andExpect(status().isUnauthorized());

        verifyNoInteractions(twoFactor);
    }

    @Test
    void setup_alreadyEnabled_is409() throws Exception {
        when(twoFactor.setup(eq(ann), eq(sessionId), any()))
                .thenThrow(new BusinessException(IdentityErrorCode.TOTP_ALREADY_ENABLED, "on"));

        mvc.perform(post("/api/v1/me/totp/setup").header("Authorization", auth))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOTP_ALREADY_ENABLED"));
    }

    @Test
    void setup_staffTokenWithoutMfa_reachesSetupButNotAdminEndpoints() throws Exception {
        var staff = "Bearer " + new TestTokens(issuer).of(ann, true, false, Role.ADMIN);
        when(twoFactor.setup(eq(ann), any(), any())).thenReturn(new TwoFactor.Setup("ABCDEFGH", "otpauth://totp/x"));

        mvc.perform(post("/api/v1/me/totp/setup").header("Authorization", staff))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/users").header("Authorization", staff))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    @Test
    void confirm_validCode_returnsTheRecoveryCodesOnce() throws Exception {
        when(twoFactor.confirm(eq(ann), eq(sessionId), eq("123456"), any()))
                .thenReturn(List.of("AAAAA-BBBBB", "CCCCC-DDDDD"));

        mvc.perform(post("/api/v1/me/totp/confirm")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CODE))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.recoveryCodes[0]").value("AAAAA-BBBBB"))
                .andExpect(jsonPath("$.recoveryCodes.length()").value(2));
    }

    @Test
    void confirm_blankOrMissingCode_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/me/totp/confirm")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/me/totp/confirm")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(twoFactor);
    }

    @Test
    void confirm_wrongCodeNotPendingAndOverTheLimit_mapToTheirStatuses() throws Exception {
        when(twoFactor.confirm(any(), any(), any(), any()))
                .thenThrow(new BusinessException(IdentityErrorCode.MFA_CODE_INVALID, "bad"))
                .thenThrow(new BusinessException(IdentityErrorCode.TOTP_NOT_PENDING, "none"))
                .thenThrow(new RateLimitedException(600));

        confirmExpecting(status().isBadRequest(), "MFA_CODE_INVALID");
        confirmExpecting(status().isConflict(), "TOTP_NOT_PENDING");
        mvc.perform(post("/api/v1/me/totp/confirm")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CODE))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "600"));
    }

    private void confirmExpecting(org.springframework.test.web.servlet.ResultMatcher status, String code)
            throws Exception {
        mvc.perform(post("/api/v1/me/totp/confirm")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CODE))
                .andExpect(status)
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void disable_validCode_is204() throws Exception {
        mvc.perform(delete("/api/v1/me/totp")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CODE))
                .andExpect(status().isNoContent());

        verify(twoFactor).disable(eq(ann), eq("123456"), any());
    }

    @Test
    void disable_notEnabledStaffAndWrongCode_mapToTheirErrors() throws Exception {
        org.mockito.Mockito.doThrow(new BusinessException(IdentityErrorCode.TOTP_NOT_ENABLED, "off"))
                .doThrow(new BusinessException(IdentityErrorCode.TOTP_REQUIRED_FOR_STAFF, "staff"))
                .doThrow(new BusinessException(IdentityErrorCode.MFA_CODE_INVALID, "bad"))
                .when(twoFactor)
                .disable(any(), any(), any());

        disableExpecting(status().isConflict(), "TOTP_NOT_ENABLED");
        disableExpecting(status().isConflict(), "TOTP_REQUIRED_FOR_STAFF");
        disableExpecting(status().isBadRequest(), "MFA_CODE_INVALID");
    }

    private void disableExpecting(org.springframework.test.web.servlet.ResultMatcher status, String code)
            throws Exception {
        mvc.perform(delete("/api/v1/me/totp")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CODE))
                .andExpect(status)
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void disable_unknownAccount_is404() throws Exception {
        org.mockito.Mockito.doThrow(new BusinessException(CommonErrorCode.NOT_FOUND, "gone"))
                .when(twoFactor)
                .disable(any(), any(), any());

        disableExpecting(status().isNotFound(), "NOT_FOUND");
    }

    @Test
    void status_returnsEnabledSinceAndCodesLeft() throws Exception {
        when(twoFactor.status(ann)).thenReturn(new TwoFactor.Status(true, Instant.parse("2026-12-07T10:00:00Z"), 7));

        mvc.perform(get("/api/v1/me/totp").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.recoveryCodesLeft").value(7))
                .andExpect(jsonPath("$.confirmedAt").exists());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
