package com.edgefromzero.identity.oauth.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.oauth.application.OAuthLinks;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-08: the signed-in member's own linked logins. The account is always the token's subject. */
@RestController
@RequestMapping("/api/v1/me/oauth-links")
class OAuthLinksController {

    private final OAuthLinks links;
    private final ClientIpResolver clientIps;

    OAuthLinksController(OAuthLinks links, ClientIpResolver clientIps) {
        this.links = links;
        this.clientIps = clientIps;
    }

    @GetMapping
    List<LinkedLoginResponse> listLinks(@AuthenticationPrincipal Jwt jwt) {
        return links.list(UUID.fromString(jwt.getSubject())).stream()
                .map(link -> new LinkedLoginResponse(link.provider().id(), link.linkedAt()))
                .toList();
    }

    @DeleteMapping("/{provider}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlink(@AuthenticationPrincipal Jwt jwt, @PathVariable String provider, HttpServletRequest http) {
        links.unlink(UUID.fromString(jwt.getSubject()), provider, clientIps.resolve(http));
    }
}
