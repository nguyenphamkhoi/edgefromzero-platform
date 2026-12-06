package com.edgefromzero.notification.email.application;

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
        deliveries.insertPending(to, userId, templateCode, variables, priority);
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
