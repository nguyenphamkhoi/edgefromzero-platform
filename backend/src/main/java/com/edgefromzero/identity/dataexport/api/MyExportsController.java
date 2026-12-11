package com.edgefromzero.identity.dataexport.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.dataexport.application.RequestExport;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-12: the signed-in member's data exports. The account is always the token's subject, never a path id. */
@RestController
@RequestMapping("/api/v1/me/exports")
class MyExportsController {

    private final RequestExport exports;

    MyExportsController(RequestExport exports) {
        this.exports = exports;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    ExportRequestedResponse requestMyExport(@AuthenticationPrincipal Jwt jwt) {
        var requested = exports.request(subject(jwt));
        return new ExportRequestedResponse(requested.id(), requested.status());
    }

    @GetMapping
    List<ExportResponse> listMyExports(@AuthenticationPrincipal Jwt jwt) {
        return exports.mine(subject(jwt)).stream().map(ExportResponse::of).toList();
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
