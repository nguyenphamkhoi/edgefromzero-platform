package com.edgefromzero.identity.dataexport.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.dataexport.application.DownloadExport;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer only, no Docker: the public download endpoint, anonymous, its headers and its error answers. */
@WebMvcTest(controllers = ExportDownloadController.class)
@Import({
    SecurityConfig.class,
    WebSliceSecurityTestConfig.class,
    com.edgefromzero.common.web.RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    ExportDownloadController.class
})
class ExportDownloadControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private DownloadExport download;

    @Test
    void download_validToken_streamsTheZipAsAnAttachmentWithoutCaching() throws Exception {
        when(download.open("abc"))
                .thenReturn(new DownloadExport.ExportFile(
                        new ByteArrayInputStream(new byte[] {1, 2, 3}), 3, LocalDate.of(2026, 12, 10)));

        var result = mvc.perform(post("/api/v1/public/exports/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/zip"))
                .andExpect(header().string(
                                "Content-Disposition", "attachment; filename=\"edgefromzero-export-2026-12-10.zip\""))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().longValue("Content-Length", 3))
                .andReturn();

        assertThat(result.getResponse().getContentAsByteArray()).containsExactly(1, 2, 3);
    }

    @Test
    void download_blankToken_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/public/exports/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(download);
    }

    @Test
    void download_usedExpiredOrUnknownToken_is400TokenInvalid() throws Exception {
        when(download.open(any()))
                .thenThrow(new BusinessException(IdentityErrorCode.TOKEN_INVALID, "This link is invalid or expired."));

        mvc.perform(post("/api/v1/public/exports/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void download_otherMethod_isNotAllowed() throws Exception {
        mvc.perform(get("/api/v1/public/exports/download")).andExpect(status().isMethodNotAllowed());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
