package com.edgefromzero.forum.activity.api;

import com.edgefromzero.forum.activity.application.ActivityPage;
import com.edgefromzero.forum.activity.application.MemberForumSummary;
import com.edgefromzero.forum.activity.application.ReadMemberActivity;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-13: a Member's public Forum activity under {@code /api/v1/public/forum/members/{handle}}: the summary of counts
 * and the paged lists. Visit data and Reports are never here; they reach identity through {@code ForumActivity}.
 */
@RestController
class MemberActivityController {

    private static final String PUBLIC = "/api/v1/public/forum/members/{handle}";

    private final ReadMemberActivity read;

    MemberActivityController(ReadMemberActivity read) {
        this.read = read;
    }

    @GetMapping(PUBLIC + "/summary")
    MemberForumSummary getMemberForumSummary(@PathVariable String handle) {
        return read.getMemberForumSummary(handle);
    }

    @GetMapping(PUBLIC + "/activity")
    ActivityPage listMemberForumActivity(
            @PathVariable String handle,
            @Parameter(schema = @Schema(allowableValues = {"THREADS", "REPLIES", "ACCEPTED", "REACTED"}))
                    @RequestParam(defaultValue = "THREADS")
                    String kind,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return read.listMemberForumActivity(handle, kind, page, size);
    }
}
