package com.edgefromzero.content.discussion.api;

import com.edgefromzero.content.discussion.application.PostDiscussionView;
import com.edgefromzero.content.discussion.application.ReadPostDiscussion;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** CMS-08: the Discussion thread under a Published Post, for every visitor; no redirect for an old Slug. */
@RestController
class PostDiscussionController {

    private static final String CACHE = "public, max-age=60";

    private final ReadPostDiscussion discussions;

    PostDiscussionController(ReadPostDiscussion discussions) {
        this.discussions = discussions;
    }

    @GetMapping("/api/v1/public/posts/{slug}/discussion")
    ResponseEntity<PostDiscussionView> viewPostDiscussion(@PathVariable String slug) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, CACHE).body(discussions.viewPostDiscussion(slug));
    }
}
