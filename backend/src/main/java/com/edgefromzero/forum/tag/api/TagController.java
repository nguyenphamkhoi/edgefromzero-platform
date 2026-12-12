package com.edgefromzero.forum.tag.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.category.application.StaffActor;
import com.edgefromzero.forum.tag.application.ManageTags;
import com.edgefromzero.forum.tag.application.TagView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-02: the public Tag list and the Moderators' Tag management. {@code FORUM_MODERATE} is checked on the application
 * methods; the account is read from {@code Authentication}.
 */
@RestController
class TagController {

    private static final String ADMIN = "/api/v1/admin/forum/tags";

    private final ManageTags tags;
    private final ClientIpResolver clientIps;

    TagController(ManageTags tags, ClientIpResolver clientIps) {
        this.tags = tags;
        this.clientIps = clientIps;
    }

    @GetMapping("/api/v1/public/forum/tags")
    List<TagView> listTags() {
        return tags.listTags();
    }

    @PostMapping(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    TagView createTag(
            Authentication authentication, @Valid @RequestBody TagNameRequest request, HttpServletRequest http) {
        return tags.createTag(actor(authentication, http), request.name());
    }

    @PutMapping(ADMIN + "/{id}")
    TagView renameTag(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody TagNameRequest request,
            HttpServletRequest http) {
        return tags.renameTag(actor(authentication, http), id, request.name());
    }

    @DeleteMapping(ADMIN + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTag(Authentication authentication, @PathVariable UUID id, HttpServletRequest http) {
        tags.deleteTag(actor(authentication, http), id);
    }

    private StaffActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new StaffActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
