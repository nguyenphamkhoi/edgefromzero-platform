package com.edgefromzero.common.web;

import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ProblemResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * ADR 0008 point 4: a token with {@code mfa: false} whose {@code roles} hold a staff role reaches only
 * {@code /api/v1/me/**}, {@code /api/v1/auth/**} and {@code /api/v1/public/**}; elsewhere the answer is
 * {@code 403 MFA_REQUIRED}. The roles claim is read here only for this decision; authorisation uses {@code perms}.
 * Not a Spring bean: the security chain adds it, so it is not registered a second time as a servlet filter.
 */
public final class MfaRequiredFilter extends OncePerRequestFilter {

    private static final List<String> STAFF_ROLES = List.of("ADMIN", "MODERATOR", "AUTHOR");
    private static final List<String> OPEN_PREFIXES = List.of("/api/v1/me/", "/api/v1/auth/", "/api/v1/public/");

    private final ProblemResponseWriter problems;

    public MfaRequiredFilter(ProblemResponseWriter problems) {
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (mfaMissing(SecurityContextHolder.getContext().getAuthentication()) && !isOpen(request)) {
            problems.write(response, CommonErrorCode.MFA_REQUIRED, "Set up two-factor authentication to continue.");
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean mfaMissing(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken token)) {
            return false;
        }
        Jwt jwt = token.getToken();
        if (Boolean.TRUE.equals(jwt.getClaimAsBoolean("mfa"))) {
            return false;
        }
        List<String> roles = jwt.getClaimAsStringList("roles");
        return roles != null && roles.stream().anyMatch(STAFF_ROLES::contains);
    }

    private static boolean isOpen(HttpServletRequest request) {
        var path = request.getRequestURI().substring(request.getContextPath().length());
        return OPEN_PREFIXES.stream()
                .anyMatch(prefix -> path.startsWith(prefix) || path.equals(prefix.substring(0, prefix.length() - 1)));
    }
}
