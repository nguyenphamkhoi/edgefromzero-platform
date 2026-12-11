package com.edgefromzero.content.view.api;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RateLimitFilter;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.content.view.application.RecordPostView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Web layer only, no Docker: the view ping's mapping, its {@code 404}, and the general request limiter answering
 * {@code 429} with {@code Retry-After} (a small budget in this slice's own context, never in a shared one).
 */
@WebMvcTest(controllers = PostViewController.class)
@Import({
    SecurityConfig.class,
    WebSliceSecurityTestConfig.class,
    RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    PostViewController.class
})
@TestPropertySource(
        properties = {
            "platform.ratelimit.burst=3",
            "platform.ratelimit.per-second=0.01",
            "platform.proxy.trusted-header=CF-Connecting-IP"
        })
class PostViewControllerTest {

    private static final String AGENT = "Mozilla/5.0 (X11; Linux x86_64) Firefox/133.0";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private RecordPostView views;

    @Test
    void recordPostView_anonymous_is204WithTheClientIpAndAgent() throws Exception {
        mvc.perform(post("/api/v1/public/posts/ticks/views")
                        .header("CF-Connecting-IP", "198.51.100.30")
                        .header("User-Agent", AGENT))
                .andExpect(status().isNoContent());

        verify(views).recordPostView("ticks", "198.51.100.30", AGENT);
    }

    @Test
    void recordPostView_withoutAgent_passesNull() throws Exception {
        mvc.perform(post("/api/v1/public/posts/ticks/views").header("CF-Connecting-IP", "198.51.100.31"))
                .andExpect(status().isNoContent());

        verify(views).recordPostView(eq("ticks"), eq("198.51.100.31"), isNull());
    }

    @Test
    void recordPostView_unknownSlug_is404() throws Exception {
        doThrow(new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."))
                .when(views)
                .recordPostView(eq("gone"), anyString(), anyString());

        mvc.perform(post("/api/v1/public/posts/gone/views")
                        .header("CF-Connecting-IP", "198.51.100.32")
                        .header("User-Agent", AGENT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void recordPostView_overTheIpBudget_is429WithRetryAfter() throws Exception {
        for (var i = 0; i < 3; i++) {
            mvc.perform(post("/api/v1/public/posts/ticks/views")
                            .header("CF-Connecting-IP", "198.51.100.33")
                            .header("User-Agent", AGENT))
                    .andExpect(status().isNoContent());
        }

        mvc.perform(post("/api/v1/public/posts/ticks/views")
                        .header("CF-Connecting-IP", "198.51.100.33")
                        .header("User-Agent", AGENT))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
