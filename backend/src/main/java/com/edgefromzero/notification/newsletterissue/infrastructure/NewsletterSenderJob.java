package com.edgefromzero.notification.newsletterissue.infrastructure;

import com.edgefromzero.notification.newsletterissue.application.NewsletterSender;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code notification.newsletter-sender} (ARCHITECTURE 11, NTF-07), every minute; the cron comes from
 * {@code platform.notification.newsletter-sender-cron}, the value {@code -} switches it off (tests).
 */
@Component
public class NewsletterSenderJob {

    private static final Logger LOG = LoggerFactory.getLogger(NewsletterSenderJob.class);

    private final NewsletterSender sender;

    public NewsletterSenderJob(NewsletterSender sender) {
        this.sender = sender;
    }

    @Scheduled(cron = "${platform.notification.newsletter-sender-cron:0 * * * * *}", zone = "UTC")
    @SchedulerLock(name = "notification.newsletter-sender", lockAtMostFor = "PT10M", lockAtLeastFor = "PT10S")
    public void queue() {
        var queued = sender.queueRound();
        if (queued > 0) {
            LOG.info("Queued {} newsletter deliveries", queued);
        }
    }
}
