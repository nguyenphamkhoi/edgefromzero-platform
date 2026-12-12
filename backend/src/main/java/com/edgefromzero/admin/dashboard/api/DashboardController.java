package com.edgefromzero.admin.dashboard.api;

import com.edgefromzero.admin.dashboard.application.DashboardView;
import com.edgefromzero.admin.dashboard.application.ReadDashboard;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** ADM-03: the staff dashboard. {@code DASHBOARD_VIEW} is checked on the application method. */
@RestController
class DashboardController {

    private static final String EMAIL_HEALTH = "EMAIL_HEALTH";
    private static final String MODERATION_QUEUE = "MODERATION_QUEUE";

    private final ReadDashboard dashboard;

    DashboardController(ReadDashboard dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/api/v1/admin/dashboard")
    DashboardView readDashboard(Authentication authentication) {
        return dashboard.readDashboard(holds(authentication, EMAIL_HEALTH), holds(authentication, MODERATION_QUEUE));
    }

    private static boolean holds(Authentication authentication, String permission) {
        return authentication.getAuthorities().stream().anyMatch(a -> permission.equals(a.getAuthority()));
    }
}
