package com.edgefromzero.common.web;

import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ProblemResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Counts every request against the client IP's bucket and, for an authenticated request, the account's bucket (the
 * token's {@code sub}). Over the budget: {@code 429 RATE_LIMITED} with {@code Retry-After}. Runs after authentication
 * (see {@code SecurityConfig}); the probes are not counted.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final RequestRateLimiter limiter;
    private final ClientIpResolver clientIps;
    private final ProblemResponseWriter problems;

    public RateLimitFilter(RequestRateLimiter limiter, ClientIpResolver clientIps, ProblemResponseWriter problems) {
        this.limiter = limiter;
        this.clientIps = clientIps;
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        var path = request.getRequestURI();
        return path.equals("/livez") || path.equals("/readyz");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var byIp = limiter.tryAcquire("ip:" + clientIps.resolve(request));
        var account = accountOf(SecurityContextHolder.getContext().getAuthentication());
        var byAccount = account == null ? byIp : limiter.tryAcquire("acct:" + account);
        if (byIp.allowed() && byAccount.allowed()) {
            chain.doFilter(request, response);
            return;
        }
        var wait = Math.max(byIp.retryAfterSeconds(), byAccount.retryAfterSeconds());
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(wait));
        problems.write(response, CommonErrorCode.RATE_LIMITED, "Too many requests. Try again later.");
    }

    private static String accountOf(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return null;
        }
        return authentication.getName();
    }
}
