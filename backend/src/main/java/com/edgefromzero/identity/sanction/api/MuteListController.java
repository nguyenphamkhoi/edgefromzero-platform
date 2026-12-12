package com.edgefromzero.identity.sanction.api;

import com.edgefromzero.identity.sanction.application.ActiveMutePage;
import com.edgefromzero.identity.sanction.application.ListActiveMutes;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * ADM-04: the active Mutes in the moderation workspace; lifting one is IDN-16's {@code DELETE
 * /api/v1/admin/users/{id}/mute}. The permission is checked on the application method.
 */
@RestController
@RequestMapping("/api/v1/admin/sanctions")
class MuteListController {

    private final ListActiveMutes mutes;

    MuteListController(ListActiveMutes mutes) {
        this.mutes = mutes;
    }

    @GetMapping("/mutes")
    ActiveMutePage listActiveMutes(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return mutes.list(q, page, size);
    }
}
