package com.edgefromzero.content.view.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.content.view.application.RecordPostView;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** CMS-13: the view ping of the Post page; {@code 204} for every Published Post, counted or not. */
@RestController
class PostViewController {

    private final RecordPostView views;
    private final ClientIpResolver clientIps;

    PostViewController(RecordPostView views, ClientIpResolver clientIps) {
        this.views = views;
        this.clientIps = clientIps;
    }

    @PostMapping("/api/v1/public/posts/{slug}/views")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recordPostView(
            @PathVariable String slug,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) @Nullable String agent,
            HttpServletRequest request) {
        views.recordPostView(slug, clientIps.resolve(request), agent);
    }
}
