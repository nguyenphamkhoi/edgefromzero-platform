package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.content.post.application.PostWorkflow;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code content.publish-scheduled} (ARCHITECTURE 11), every minute: publishes up to 100 due Scheduled Posts, each in
 * its own transaction. The cron comes from {@code platform.content.publish-scheduled-cron}; {@code -} switches it off
 * (tests).
 */
@Component
public class PublishScheduledJob {

    private static final Logger LOG = LoggerFactory.getLogger(PublishScheduledJob.class);

    private final PostWorkflow workflow;

    public PublishScheduledJob(PostWorkflow workflow) {
        this.workflow = workflow;
    }

    @Scheduled(cron = "${platform.content.publish-scheduled-cron:0 * * * * *}", zone = "UTC")
    @SchedulerLock(name = "content.publish-scheduled", lockAtMostFor = "PT5M", lockAtLeastFor = "PT10S")
    public void publishDue() {
        var published = 0;
        for (var id : workflow.dueScheduledPosts()) {
            try {
                if (workflow.publishScheduledPost(id)) {
                    published++;
                }
            } catch (RuntimeException failed) {
                // One Post's failure (rolled back) must not hold back the others; the next run tries it again.
                LOG.error("Publishing scheduled post {} failed", id, failed);
            }
        }
        if (published > 0) {
            LOG.info("Published {} scheduled posts", published);
        }
    }
}
