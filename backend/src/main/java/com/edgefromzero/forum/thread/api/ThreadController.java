package com.edgefromzero.forum.thread.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.antispam.application.PostSignals;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.forum.thread.application.ManageThreads;
import com.edgefromzero.forum.thread.application.ReadThreads;
import com.edgefromzero.forum.thread.application.StartedThread;
import com.edgefromzero.forum.thread.application.ThreadPage;
import com.edgefromzero.forum.thread.application.ThreadView;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-03: Members start and edit Threads under {@code /api/v1/forum/threads}; every visitor reads them and pings a view
 * under {@code /api/v1/public/forum/threads}. {@code FORUM_PARTICIPATE}, the Mute and the edit rights are checked on the
 * application methods. FRM-02 adds the optional {@code tagIds} of a start or an edit and the {@code tag} filter.
 */
@RestController
class ThreadController {

    private static final String MEMBER = "/api/v1/forum/threads";
    private static final String PUBLIC = "/api/v1/public/forum/threads";
    private static final String MODERATE = "FORUM_MODERATE";

    private final ManageThreads manage;
    private final ReadThreads read;
    private final ClientIpResolver clientIps;

    ThreadController(ManageThreads manage, ReadThreads read, ClientIpResolver clientIps) {
        this.manage = manage;
        this.read = read;
        this.clientIps = clientIps;
    }

    @PostMapping(MEMBER)
    @ResponseStatus(HttpStatus.CREATED)
    StartedThread startThread(
            Authentication authentication, @Valid @RequestBody StartThreadRequest request, HttpServletRequest http) {
        return manage.startThread(
                actor(authentication, http),
                request.categoryId(),
                request.title(),
                request.bodyHtml(),
                request.tagIds(),
                new PostSignals(request.website(), request.captchaToken()));
    }

    @PutMapping(MEMBER + "/{number}")
    ThreadView editThread(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody EditThreadRequest request,
            HttpServletRequest http) {
        return manage.editThread(
                actor(authentication, http),
                number,
                request.version(),
                request.title(),
                request.bodyHtml(),
                request.tagIds());
    }

    @GetMapping(PUBLIC)
    ThreadPage listThreads(
            @Nullable Authentication authentication,
            @RequestParam(required = false) @Nullable String category,
            @RequestParam(required = false) @Nullable String tag,
            @Parameter(schema = @Schema(allowableValues = {"latest", "unanswered", "top"}))
                    @RequestParam(defaultValue = "latest")
                    String sort,
            @Parameter(schema = @Schema(allowableValues = {"week", "month", "year", "all"}))
                    @RequestParam(defaultValue = "week")
                    String period,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return read.listThreads(category, tag, sort, period, page, size, viewerId(authentication));
    }

    /**
     * A caller with {@code FORUM_MODERATE} also reads a hidden Thread (FRM-08); the author also reads their Thread that
     * waits for approval (FRM-14).
     */
    @GetMapping(PUBLIC + "/{number}")
    ThreadView getThread(@Nullable Authentication authentication, @PathVariable long number) {
        return read.getThread(number, viewerId(authentication), holdsModerate(authentication));
    }

    @PostMapping(PUBLIC + "/{number}/views")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void pingThreadView(
            @PathVariable long number,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) @Nullable String agent) {
        read.pingThreadView(number, agent);
    }

    /**
     * The signed-in caller's id, or null for a visitor: it fills the Reactions' {@code mine} (FRM-06) and the Read state
     * (FRM-15), and lets an author read their pending Thread (FRM-14).
     */
    @Nullable
    private static UUID viewerId(@Nullable Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean holdsModerate(@Nullable Authentication authentication) {
        return authentication != null
                && authentication.getAuthorities().stream()
                        .anyMatch(authority -> MODERATE.equals(authority.getAuthority()));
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
