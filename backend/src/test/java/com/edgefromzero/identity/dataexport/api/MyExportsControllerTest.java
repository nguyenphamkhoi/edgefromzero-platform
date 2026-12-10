package com.edgefromzero.identity.dataexport.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.dataexport.application.ExportErrorCode;
import com.edgefromzero.identity.dataexport.application.RequestExport;
import com.edgefromzero.identity.dataexport.domain.DataExport;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer with the real resource-server chain and real tokens: mapping, status codes and error answers. */
@WebMvcTest(controllers = MyExportsController.class)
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
    MyExportsController.class
})
class MyExportsControllerTest {

    private final UUID user = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @MockitoBean
    private RequestExport exports;

    private String auth() {
        return "Bearer " + new TestTokens(issuer).of(user, true, false, Role.MEMBER);
    }

    @Test
    void post_member_is202WithIdAndRequestedStatus() throws Exception {
        var id = UUID.randomUUID();
        when(exports.request(user)).thenReturn(new RequestExport.Requested(id, ExportStatus.REQUESTED));

        mvc.perform(post("/api/v1/me/exports").header("Authorization", auth()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
    }

    @Test
    void post_tooSoon_is409ExportTooSoon() throws Exception {
        when(exports.request(any()))
                .thenThrow(new BusinessException(ExportErrorCode.EXPORT_TOO_SOON, "One export every 24 hours."));

        mvc.perform(post("/api/v1/me/exports").header("Authorization", auth()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EXPORT_TOO_SOON"));
    }

    @Test
    void post_withoutToken_is401() throws Exception {
        mvc.perform(post("/api/v1/me/exports")).andExpect(status().isUnauthorized());
    }

    @Test
    void get_member_listsTheirRowsWithoutTheStorageKey() throws Exception {
        var id = UUID.randomUUID();
        var at = Instant.parse("2026-12-10T10:00:00Z");
        when(exports.mine(user))
                .thenReturn(List.of(new DataExport(
                        id,
                        user,
                        ExportStatus.READY,
                        "private/identity/exports/2026/x.zip",
                        at,
                        at,
                        at.plusSeconds(60))));

        mvc.perform(get("/api/v1/me/exports").header("Authorization", auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].status").value("READY"))
                .andExpect(jsonPath("$[0].requestedAt").value("2026-12-10T10:00:00Z"))
                .andExpect(jsonPath("$[0].expiresAt").value("2026-12-10T10:01:00Z"))
                .andExpect(jsonPath("$[0].fileKey").doesNotExist());
        verify(exports).mine(user);
    }

    @Test
    void get_withoutToken_is401() throws Exception {
        mvc.perform(get("/api/v1/me/exports")).andExpect(status().isUnauthorized());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
