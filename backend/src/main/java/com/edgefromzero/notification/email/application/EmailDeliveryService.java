package com.edgefromzero.notification.email.application;

import com.edgefromzero.notification.email.domain.DeliveryScope;
import com.edgefromzero.notification.email.domain.EmailPriority;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** The entry points of the email delivery for the rest of the notification module (NTF-02). */
@Service
public class EmailDeliveryService {

    private final EmailDeliveries deliveries;
    private final EmailRenderer renderer;
    private final EmailSender sender;
    private final TransactionTemplate transactions;

    EmailDeliveryService(
            EmailDeliveries deliveries,
            EmailRenderer renderer,
            EmailSender sender,
            PlatformTransactionManager transactionManager) {
        this.deliveries = deliveries;
        this.renderer = renderer;
        this.sender = sender;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Writes a {@code PENDING} row in the caller's transaction; the {@code email-sender} job sends it later. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(
            String to, UUID userId, String templateCode, Map<String, Object> variables, EmailPriority priority) {
        deliveries.insertPending(to, userId, templateCode, variables, priority, null);
    }

    /**
     * Writes a {@code PENDING} row with an unsubscribe scope in the caller's transaction (NTF-04): the sender issues a
     * fresh unsubscribe token for it when it sends, adds the {@code List-Unsubscribe} headers and gives the template the
     * variable {@code unsubscribeUrl} (ADR 0030 as amended); returns the row's id. A scope on an {@code ACCOUNT} email, or a type or digest
     * scope without {@code userId}, is a programming error ({@link IllegalArgumentException}).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID enqueue(
            String to,
            UUID userId,
            String templateCode,
            Map<String, Object> variables,
            EmailPriority priority,
            DeliveryScope scope) {
        if (scope == null || priority == EmailPriority.ACCOUNT) {
            throw new IllegalArgumentException("An unsubscribe scope belongs to a non-account email");
        }
        if (!DeliveryScope.NEWSLETTER.equals(scope.type()) && userId == null) {
            throw new IllegalArgumentException("A type or digest scope needs the delivery's Member");
        }
        return deliveries.insertPending(to, userId, templateCode, variables, priority, scope);
    }

    /**
     * Discards the member's {@code PENDING} deliveries of every priority but {@code ACCOUNT} (subscriber
     * {@code notification.ban-mail-stop}, Phase 2 plan decision 34), in the caller's transaction; returns how many.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int discardPendingOf(UUID userId) {
        return deliveries.discardPendingOf(userId);
    }

    /**
     * For an email with a single-use link: renders, sends at once and records only the outcome (a {@code SENT} row
     * without variables, counted against the daily cap). A failed send throws, so the event relay retries the
     * subscriber. Call it outside a transaction ({@code @EventSubscriber(transactional = false)}).
     */
    public void sendNow(String to, UUID userId, String templateCode, Map<String, Object> variables) {
        var rendered = renderer.render(templateCode, variables);
        sender.send(new OutgoingEmail(to, rendered.subject(), rendered.html(), rendered.text(), Map.of()));
        transactions.executeWithoutResult(status -> {
            deliveries.insertSensitiveSent(to, userId, templateCode);
            deliveries.countSend();
        });
    }
}
