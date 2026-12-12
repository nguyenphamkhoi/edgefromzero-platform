package com.edgefromzero.identity.profile.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.profile.application.ManageProfile;
import com.edgefromzero.identity.profile.application.ProfileChanges;
import com.edgefromzero.identity.profile.application.ProfileView;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** IDN-11: the signed-in member's own profile. The account is always the token's subject, never a path id. */
@RestController
@RequestMapping("/api/v1/me")
class ProfileController {

    private final ManageProfile profile;

    ProfileController(ManageProfile profile) {
        this.profile = profile;
    }

    @GetMapping
    ProfileView getMyProfile(@AuthenticationPrincipal Jwt jwt) {
        return profile.get(subject(jwt));
    }

    @PatchMapping
    ProfileView update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateProfileRequest request) {
        return profile.update(
                subject(jwt),
                new ProfileChanges(
                        request.displayName(),
                        request.handle(),
                        request.bio(),
                        request.websiteUrl(),
                        request.timeZone()));
    }

    @PutMapping(path = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    AvatarResponse replaceAvatar(@AuthenticationPrincipal Jwt jwt, @RequestPart("file") MultipartFile file) {
        try (var content = file.getInputStream()) {
            return new AvatarResponse(profile.replaceAvatar(subject(jwt), content));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
    }

    @DeleteMapping("/avatar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeAvatar(@AuthenticationPrincipal Jwt jwt) {
        profile.removeAvatar(subject(jwt));
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
