package com.edgefromzero.forum.antispam.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.antispam.application.ForumImageView;
import com.edgefromzero.forum.antispam.application.ForumImages;
import com.edgefromzero.forum.thread.application.ForumActor;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * FRM-14: a Member uploads an image for a Thread or Reply under {@code /api/v1/forum/images}; {@code FORUM_PARTICIPATE},
 * the Mute, the trust level, the hourly limit and the quota are checked on the application method.
 */
@RestController
class ForumImageController {

    private static final String MODERATE = "FORUM_MODERATE";

    private final ForumImages images;
    private final ClientIpResolver clientIps;

    ForumImageController(ForumImages images, ClientIpResolver clientIps) {
        this.images = images;
        this.clientIps = clientIps;
    }

    @PostMapping(value = "/api/v1/forum/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ForumImageView uploadForumImage(
            Authentication authentication, @RequestPart("file") MultipartFile file, HttpServletRequest http) {
        var actor = actor(authentication, http);
        try (var content = file.getInputStream()) {
            return images.uploadForumImage(actor, content);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
    }

    private ForumActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            var moderator = authentication.getAuthorities().stream()
                    .anyMatch(authority -> MODERATE.equals(authority.getAuthority()));
            return new ForumActor(UUID.fromString(authentication.getName()), moderator, clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
