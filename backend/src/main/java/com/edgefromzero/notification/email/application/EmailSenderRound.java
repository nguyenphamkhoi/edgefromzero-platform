package com.edgefromzero.notification.email.application;

import com.edgefromzero.notification.email.domain.DailyCap;
import com.edgefromzero.notification.email.domain.EmailPriority;
import com.edgefromzero.notification.email.domain.RetrySchedule;
import com.edgefromzero.notification.preference.application.UnsubscribeTokens;
import com.edgefromzero.notification.preference.domain.UnsubscribeScope;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One round of the {@code notification.email-sender} job: claim due rows in a short transaction, send them outside any
 * transaction, record each outcome in another (ADR 0011). A row with an unsubscribe scope first gets a fresh token in
 * its own short transaction, and its email the {@code List-Unsubscribe} headers and the body link (NTF-04).
 */
@Component
public class EmailSenderRound {

    static final int BATCH_SIZE = 20;
    static final Duration CLAIM_LEASE = Duration.ofMinutes(5);
    private static final int MAX_ERROR_LENGTH = 255;

    private static final Logger LOG = LoggerFactory.getLogger(EmailSenderRound.class);

    private final EmailDeliveries deliveries;
    private final EmailRenderer renderer;
    private final EmailSender sender;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final UnsubscribeTokens unsubscribeTokens;
    private final int dailyLimit;
    private final String publicUrl;

    EmailSenderRound(
            EmailDeliveries deliveries,
            EmailRenderer renderer,
            EmailSender sender,
            PlatformTransactionManager transactionManager,
            Clock clock,
            UnsubscribeTokens unsubscribeTokens,
            @Value("${platform.mail.daily-limit:90}") int dailyLimit,
            @Value("${platform.public-url}") String publicUrl) {
        this.deliveries = deliveries;
        this.renderer = renderer;
        this.sender = sender;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.unsubscribeTokens = unsubscribeTokens;
        this.dailyLimit = dailyLimit;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Runs one round; returns the number of emails sent. */
    public int runRound() {
        var due = transactions.execute(status -> {
            // Account emails first; each one also uses up a slot of the cap for the other priorities.
            var account = deliveries.claimAccount(BATCH_SIZE, CLAIM_LEASE);
            var slots = DailyCap.remaining(deliveries.sentToday() + account.size(), dailyLimit);
            var claimed = new ArrayList<>(account);
            claimed.addAll(deliveries.claimOthers(Math.min(slots, BATCH_SIZE), CLAIM_LEASE));
            return claimed;
        });
        var sent = 0;
        for (var row : due) {
            if (deliver(row)) {
                sent++;
            }
        }
        return sent;
    }

    private boolean deliver(EmailDeliveries.Due row) {
        try {
            var variables = row.variables();
            Map<String, String> headers = Map.of();
            if (row.unsubscribeType() != null && row.priority() != EmailPriority.ACCOUNT) {
                // A fresh token per email, committed before the SMTP call; a retry issues another (ADR 0030 as
                // amended).
                var token = unsubscribeTokens.issue(UnsubscribeScope.ofDelivery(
                        row.userId(), row.unsubscribeType(), row.unsubscribeSubscriberId()));
                var withLink = new HashMap<>(variables);
                withLink.put("unsubscribeUrl", publicUrl + "/unsubscribe#token=" + token);
                variables = withLink;
                headers = Map.of(
                        "List-Unsubscribe",
                        "<" + publicUrl + "/api/v1/public/unsubscribe/" + token + ">",
                        "List-Unsubscribe-Post",
                        "List-Unsubscribe=One-Click");
            }
            var rendered = renderer.render(row.templateCode(), variables);
            sender.send(new OutgoingEmail(row.to(), rendered.subject(), rendered.html(), rendered.text(), headers));
        } catch (RuntimeException e) {
            recordFailure(row, e);
            return false;
        }
        transactions.executeWithoutResult(status -> {
            deliveries.markSent(row.id());
            deliveries.countSend();
        });
        return true;
    }

    private void recordFailure(EmailDeliveries.Due row, RuntimeException e) {
        var failedAttempts = row.attempts() + 1;
        var error = describe(e);
        var delay = RetrySchedule.delayAfter(failedAttempts);
        // Class name only: an exception message may hold the address.
        LOG.warn(
                "Email delivery {} failed (attempt {}): {}",
                row.id(),
                failedAttempts,
                e.getClass().getName());
        transactions.executeWithoutResult(status -> {
            if (delay.isPresent()) {
                deliveries.markRetry(row.id(), clock.instant().plus(delay.get()), error);
            } else {
                deliveries.markFailed(row.id(), error);
            }
        });
    }

    private static String describe(RuntimeException e) {
        var text =
                e instanceof EmailSendException ? e.getMessage() : e.getClass().getName();
        return text.length() > MAX_ERROR_LENGTH ? text.substring(0, MAX_ERROR_LENGTH) : text;
    }
}
