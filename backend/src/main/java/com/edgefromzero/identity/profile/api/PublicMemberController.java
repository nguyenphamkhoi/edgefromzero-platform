package com.edgefromzero.identity.profile.api;

import com.edgefromzero.identity.profile.application.PublicProfile;
import com.edgefromzero.identity.profile.application.PublicProfiles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** IDN-11: the public profile of a member; only the public fields. */
@RestController
@RequestMapping("/api/v1/public/members")
class PublicMemberController {

    private final PublicProfiles profiles;

    PublicMemberController(PublicProfiles profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/{handle}")
    PublicProfile get(@PathVariable String handle) {
        return profiles.byHandle(handle);
    }
}
