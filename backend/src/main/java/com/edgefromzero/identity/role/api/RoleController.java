package com.edgefromzero.identity.role.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.role.application.ChangeRoles;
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

/** IDN-10: an Administrator sets an account's roles. */
@RestController
@RequestMapping("/api/v1/admin/users")
class RoleController {

    private final ChangeRoles changeRoles;
    private final ClientIpResolver clientIps;

    RoleController(ChangeRoles changeRoles, ClientIpResolver clientIps) {
        this.changeRoles = changeRoles;
        this.clientIps = clientIps;
    }

    @PutMapping("/{id}/roles")
    RolesResponse setRoles(
            @PathVariable UUID id,
            @Valid @RequestBody RolesRequest request,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest http) {
        var result =
                changeRoles.change(UUID.fromString(jwt.getSubject()), id, request.roles(), clientIps.resolve(http));
        return new RolesResponse(result.userId(), result.roles());
    }
}
