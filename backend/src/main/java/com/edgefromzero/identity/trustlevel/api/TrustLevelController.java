package com.edgefromzero.identity.trustlevel.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.trustlevel.application.SetTrustLevel;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** IDN-15: an Administrator sets an account's trust level and lock. The permission is checked on the application method. */
@RestController
@RequestMapping("/api/v1/admin/users")
class TrustLevelController {

    private final SetTrustLevel setTrustLevel;
    private final ClientIpResolver clientIps;

    TrustLevelController(SetTrustLevel setTrustLevel, ClientIpResolver clientIps) {
        this.setTrustLevel = setTrustLevel;
        this.clientIps = clientIps;
    }

    @PutMapping("/{id}/trust-level")
    TrustLevelResponse setUserTrustLevel(
            @PathVariable UUID id,
            @Valid @RequestBody TrustLevelRequest request,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest http) {
        var result = setTrustLevel.set(
                UUID.fromString(jwt.getSubject()), id, request.level(), request.locked(), clientIps.resolve(http));
        return new TrustLevelResponse(result.level(), result.locked());
    }
}
