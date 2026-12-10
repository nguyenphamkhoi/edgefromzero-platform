package com.edgefromzero.identity.useradmin.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.useradmin.application.ManageUsers;
import com.edgefromzero.identity.useradmin.application.SearchUsers;
import com.edgefromzero.identity.useradmin.application.UserDetail;
import com.edgefromzero.identity.useradmin.application.UserFilter;
import com.edgefromzero.identity.useradmin.application.UserPage;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * ADM-01: an Administrator searches accounts, opens one and acts on it. Roles live in {@code RoleController} (IDN-10),
 * ban and mute in {@code SanctionController} (IDN-16). The permission is checked on the application methods.
 */
@RestController
@RequestMapping("/api/v1/admin/users")
class UserAdminController {

    private static final int MIN_QUERY_LENGTH = 2;

    private final SearchUsers search;
    private final ManageUsers manage;
    private final ClientIpResolver clientIps;

    UserAdminController(SearchUsers search, ManageUsers manage, ClientIpResolver clientIps) {
        this.search = search;
        this.manage = manage;
        this.clientIps = clientIps;
    }

    @GetMapping
    UserPage searchUsers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String sanction,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var text = q == null ? null : q.trim();
        if (text != null && text.isEmpty()) {
            text = null;
        }
        if (text != null && text.length() < MIN_QUERY_LENGTH) {
            throw invalid("q needs at least 2 characters.");
        }
        var filter = new UserFilter(
                text,
                parse(role, Role::valueOf, "role"),
                parse(status, AccountStatus::valueOf, "status"),
                parse(sanction, UserFilter.ActiveSanction::valueOf, "sanction"));
        return search.search(filter, page, size);
    }

    @GetMapping("/{id}")
    UserDetail userDetail(@PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return search.detail(id);
    }

    @PostMapping("/{id}/verification-email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void resendVerificationEmail(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest http) {
        manage.resendVerification(actor(jwt), id, clientIps.resolve(http));
    }

    @DeleteMapping("/{id}/totp")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetTotp(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest http) {
        manage.resetTotp(actor(jwt), id, clientIps.resolve(http));
    }

    @DeleteMapping("/{id}/sessions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeUserSessions(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest http) {
        manage.revokeSessions(actor(jwt), id, clientIps.resolve(http));
    }

    private static <T> T parse(String value, Function<String, T> parser, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return parser.apply(value.trim());
        } catch (IllegalArgumentException e) {
            throw invalid("Unknown " + name + ".");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
