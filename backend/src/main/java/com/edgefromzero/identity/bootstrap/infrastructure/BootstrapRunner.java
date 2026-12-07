package com.edgefromzero.identity.bootstrap.infrastructure;

import com.edgefromzero.identity.bootstrap.application.BootstrapAdministrator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Starts {@link BootstrapAdministrator} once the application is ready, when {@code BOOTSTRAP_ADMIN_EMAIL} is set. A
 * failure is logged (without the address) and never stops the start: the site must come up, and the next start retries.
 */
@Component
class BootstrapRunner {

    private static final Logger LOG = LoggerFactory.getLogger(BootstrapRunner.class);

    private final BootstrapAdministrator bootstrap;
    private final String email;

    BootstrapRunner(
            BootstrapAdministrator bootstrap, @Value("${platform.identity.bootstrap-admin-email:}") String email) {
        this.bootstrap = bootstrap;
        this.email = email;
    }

    @EventListener(ApplicationReadyEvent.class)
    void onReady() {
        if (email == null || email.isBlank()) {
            return;
        }
        try {
            if (bootstrap.run(email)) {
                LOG.info("The bootstrap Administrator was prepared; the invitation email goes out through the outbox");
            }
        } catch (RuntimeException failure) {
            LOG.error(
                    "The bootstrap Administrator could not be prepared: {}",
                    failure.getClass().getSimpleName());
        }
    }
}
