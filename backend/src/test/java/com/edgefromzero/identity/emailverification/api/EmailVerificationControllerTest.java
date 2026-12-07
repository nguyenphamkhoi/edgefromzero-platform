package com.edgefromzero.identity.emailverification.api;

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
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.emailverification.application.ResendVerification;
import com.edgefromzero.identity.emailverification.application.VerifyEmail;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer only, no Docker: mapping, validation and error answers of the two verification endpoints. */
@WebMvcTest(controllers = EmailVerificationController.class)
@Import({
    SecurityConfig.class,
    WebSliceSecurityTestConfig.class,
    com.edgefromzero.common.web.RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    EmailVerificationController.class
})
class EmailVerificationControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private VerifyEmail verifyEmail;

    @MockitoBean
    private ResendVerification resendVerification;

    @Test
    void verify_validToken_is204WithoutATokenInTheRequest() throws Exception {
        mvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(verifyEmail).verify("abc");
    }

    @Test
    void verify_blankToken_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(verifyEmail);
    }

    @Test
    void verify_usedExpiredOrUnknownToken_is400TokenInvalid() throws Exception {
        doThrow(new BusinessException(IdentityErrorCode.TOKEN_INVALID, "This link is invalid or expired."))
                .when(verifyEmail)
                .verify(any());

        mvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void verify_otherMethod_isNotAllowed() throws Exception {
        mvc.perform(get("/api/v1/auth/verify-email")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void resend_validEmail_is202WithAnEmptyBody() throws Exception {
        mvc.perform(post("/api/v1/auth/verify-email/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bob@example.com\"}"))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        verify(resendVerification).resend("bob@example.com");
    }

    @Test
    void resend_missingEmail_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/auth/verify-email/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(resendVerification);
    }

    @Test
    void resend_malformedEmail_isValidationFailed() throws Exception {
        doThrow(new BusinessException(CommonErrorCode.VALIDATION_FAILED, "Enter a valid email address."))
                .when(resendVerification)
                .resend(any());

        mvc.perform(post("/api/v1/auth/verify-email/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nope\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
