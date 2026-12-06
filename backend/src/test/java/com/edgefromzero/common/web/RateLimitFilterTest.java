package com.edgefromzero.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.error.ProblemResponseWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

class RateLimitFilterTest {

    private final Clock fixed = Clock.fixed(java.time.Instant.parse("2026-01-01T00:00:00Z"), java.time.ZoneOffset.UTC);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private RateLimitFilter filter(int burst, String trustedHeader) {
        return new RateLimitFilter(
                new RequestRateLimiter(fixed, 20, burst, Duration.ofMinutes(10)),
                new ClientIpResolver(trustedHeader),
                new ProblemResponseWriter(new ObjectMapper()));
    }

    private int call(RateLimitFilter filter, MockHttpServletRequest request, MockHttpServletResponse response)
            throws Exception {
        var chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return chain.getRequest() == null ? response.getStatus() : 200;
    }

    private MockHttpServletRequest from(String ip, String path) {
        var request = new MockHttpServletRequest("GET", path);
        request.setRequestURI(path);
        request.setRemoteAddr(ip);
        return request;
    }

    @Test
    void doFilter_overIpBudget_answers429WithRetryAfterAndProblemCode() throws Exception {
        var filter = filter(2, "");
        call(filter, from("10.0.0.1", "/api/v1/public/x"), new MockHttpServletResponse());
        call(filter, from("10.0.0.1", "/api/v1/public/x"), new MockHttpServletResponse());
        var response = new MockHttpServletResponse();

        var status = call(filter, from("10.0.0.1", "/api/v1/public/x"), response);

        assertThat(status).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("1");
        assertThat(response.getContentType()).startsWith("application/problem+json");
        assertThat(response.getContentAsString()).contains("\"code\":\"RATE_LIMITED\"");
    }

    @Test
    void doFilter_spoofedHeaderWithoutTrustedHeader_doesNotEscapeTheLimit() throws Exception {
        var filter = filter(1, "");
        var first = from("10.0.0.1", "/api/v1/public/x");
        first.addHeader("CF-Connecting-IP", "203.0.113.1");
        call(filter, first, new MockHttpServletResponse());
        var second = from("10.0.0.1", "/api/v1/public/x");
        second.addHeader("CF-Connecting-IP", "203.0.113.2");

        assertThat(call(filter, second, new MockHttpServletResponse())).isEqualTo(429);
    }

    @Test
    void doFilter_trustedHeader_separatesClientsBehindTheProxy() throws Exception {
        var filter = filter(1, "CF-Connecting-IP");
        var first = from("10.0.0.1", "/api/v1/public/x");
        first.addHeader("CF-Connecting-IP", "203.0.113.1");
        var second = from("10.0.0.1", "/api/v1/public/x");
        second.addHeader("CF-Connecting-IP", "203.0.113.2");

        assertThat(call(filter, first, new MockHttpServletResponse())).isEqualTo(200);
        assertThat(call(filter, second, new MockHttpServletResponse())).isEqualTo(200);
    }

    @Test
    void doFilter_authenticated_countsTheAccountBucketAcrossIps() throws Exception {
        var filter = filter(2, "");
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated("member-1", null, List.of()));

        assertThat(call(filter, from("10.0.0.1", "/api/v1/me"), new MockHttpServletResponse()))
                .isEqualTo(200);
        assertThat(call(filter, from("10.0.0.2", "/api/v1/me"), new MockHttpServletResponse()))
                .isEqualTo(200);
        assertThat(call(filter, from("10.0.0.3", "/api/v1/me"), new MockHttpServletResponse()))
                .isEqualTo(429);
    }

    @Test
    void doFilter_anonymousToken_usesTheIpBucketOnly() throws Exception {
        var filter = filter(1, "");
        SecurityContextHolder.getContext()
                .setAuthentication(new AnonymousAuthenticationToken(
                        "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertThat(call(filter, from("10.0.0.1", "/api/v1/public/x"), new MockHttpServletResponse()))
                .isEqualTo(200);
        assertThat(call(filter, from("10.0.0.2", "/api/v1/public/x"), new MockHttpServletResponse()))
                .isEqualTo(200);
    }

    @Test
    void doFilter_probes_areNotCounted() throws Exception {
        var filter = filter(1, "");

        for (var i = 0; i < 5; i++) {
            assertThat(call(filter, from("10.0.0.1", "/livez"), new MockHttpServletResponse()))
                    .isEqualTo(200);
            assertThat(call(filter, from("10.0.0.1", "/readyz"), new MockHttpServletResponse()))
                    .isEqualTo(200);
        }
        assertThat(call(filter, from("10.0.0.1", "/api/v1/public/x"), new MockHttpServletResponse()))
                .isEqualTo(200);
    }
}
