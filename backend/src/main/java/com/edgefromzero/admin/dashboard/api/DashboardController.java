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

    private final ReadDashboard dashboard;

    DashboardController(ReadDashboard dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/api/v1/admin/dashboard")
    DashboardView readDashboard(Authentication authentication) {
        var emailHealth = authentication.getAuthorities().stream().anyMatch(a -> EMAIL_HEALTH.equals(a.getAuthority()));
        return dashboard.readDashboard(emailHealth);
    }
}
