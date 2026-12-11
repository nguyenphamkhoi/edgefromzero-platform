package com.edgefromzero.identity.sanction.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.sanction.application.ManageSanctions;
import com.edgefromzero.identity.sanction.application.SanctionView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-16: staff ban, mute and lift; the permission is checked on the application methods. */
@RestController
@RequestMapping("/api/v1/admin/users/{id}")
class SanctionController {

    private final ManageSanctions sanctions;
    private final ClientIpResolver clientIps;

    SanctionController(ManageSanctions sanctions, ClientIpResolver clientIps) {
        this.sanctions = sanctions;
        this.clientIps = clientIps;
    }

    @PostMapping("/ban")
    SanctionView ban(
            @PathVariable UUID id,
            @Valid @RequestBody SanctionRequest request,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest http) {
        return sanctions.ban(actor(jwt), id, request.reason(), request.until(), clientIps.resolve(http));
    }

    @DeleteMapping("/ban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unban(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest http) {
        sanctions.unban(actor(jwt), id, clientIps.resolve(http));
    }

    @PostMapping("/mute")
    SanctionView mute(
            @PathVariable UUID id,
            @Valid @RequestBody SanctionRequest request,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest http) {
        return sanctions.mute(actor(jwt), id, request.reason(), request.until(), clientIps.resolve(http));
    }

    @DeleteMapping("/mute")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unmute(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest http) {
        sanctions.unmute(actor(jwt), id, clientIps.resolve(http));
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
