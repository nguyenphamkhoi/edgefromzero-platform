package com.edgefromzero.identity.profile.api;

import com.edgefromzero.identity.profile.application.PublicProfile;
import com.edgefromzero.identity.profile.application.PublicProfiles;
import com.edgefromzero.identity.sanction.application.ViewSanctions;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * IDN-11: the public profile of a member; only the public fields. IDN-16: a staff token holding
 * {@code SANCTION_VIEW} (the optional bearer token of a public route) adds the active sanctions.
 */
@RestController
@RequestMapping("/api/v1/public/members")
class PublicMemberController {

    private static final String SANCTION_VIEW = "SANCTION_VIEW";

    private final PublicProfiles profiles;
    private final ViewSanctions sanctions;

    PublicMemberController(PublicProfiles profiles, ViewSanctions sanctions) {
        this.profiles = profiles;
        this.sanctions = sanctions;
    }

    @GetMapping("/{handle}")
    PublicProfile getPublicProfile(@PathVariable String handle, Authentication authentication) {
        var profile = profiles.byHandle(handle);
        if (canSeeSanctions(authentication)) {
            return profile.withSanctions(sanctions.activeByHandle(handle));
        }
        return profile;
    }

    /** Only chooses what to fetch; {@link ViewSanctions} checks the permission itself. */
    private static boolean canSeeSanctions(Authentication authentication) {
        return authentication != null
                && authentication.getAuthorities().stream().anyMatch(a -> SANCTION_VIEW.equals(a.getAuthority()));
    }
}
