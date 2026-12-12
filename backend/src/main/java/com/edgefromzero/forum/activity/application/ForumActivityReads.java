package com.edgefromzero.forum.activity.application;

import com.edgefromzero.forum.facade.ForumActivity;
import com.edgefromzero.forum.readtracking.application.MemberActivityStore;
import com.edgefromzero.forum.report.application.ReportStore;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link ForumActivity} (FRM-13): the post counts of {@link ActivityStore}, the upheld Reports of FRM-12's
 * {@link ReportStore#upheldAgainst} and the Visit data of FRM-15's {@link MemberActivityStore}; six queries per call
 * whatever the number of Members.
 */
@Service
class ForumActivityReads implements ForumActivity {

    private final ActivityStore posts;
    private final ReportStore reports;
    private final MemberActivityStore visits;

    ForumActivityReads(ActivityStore posts, ReportStore reports, MemberActivityStore visits) {
        this.posts = posts;
        this.reports = reports;
        this.visits = visits;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, MemberActivity> activityOf(Set<UUID> memberIds) {
        if (memberIds.size() > MAX_IDS) {
            throw new IllegalArgumentException("At most " + MAX_IDS + " member ids per call.");
        }
        var result = new HashMap<UUID, MemberActivity>();
        if (memberIds.isEmpty()) {
            return result;
        }
        var counts = posts.countsOf(memberIds);
        var upheld = reports.upheldAgainst(memberIds);
        var visited = visits.visitsOf(memberIds);
        for (var id : memberIds) {
            var count = counts.getOrDefault(id, ActivityStore.PostCounts.NONE);
            var visit = visited.get(id);
            result.put(
                    id,
                    new MemberActivity(
                            count.threads(),
                            count.replies(),
                            count.reactionsReceived(),
                            count.acceptedAnswers(),
                            upheld.getOrDefault(id, 0L),
                            visit == null ? 0 : visit.daysVisited(),
                            visit == null ? 0 : visit.readMinutes(),
                            visit == null ? null : visit.lastSeenOn()));
        }
        return result;
    }
}
