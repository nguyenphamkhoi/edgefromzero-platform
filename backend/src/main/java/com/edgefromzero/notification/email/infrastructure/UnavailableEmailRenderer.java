package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.notification.email.application.EmailRenderer;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Stands in until NTF-03 adds the template renderer; NTF-03 deletes this class. Nothing enqueues an email before then. */
@Component
class UnavailableEmailRenderer implements EmailRenderer {

    @Override
    public RenderedEmail render(String templateCode, Map<String, Object> variables) {
        throw new IllegalStateException("No email templates yet (NTF-03): " + templateCode);
    }
}
