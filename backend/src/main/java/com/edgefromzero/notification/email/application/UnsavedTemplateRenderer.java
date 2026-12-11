package com.edgefromzero.notification.email.application;

import com.edgefromzero.notification.email.application.EmailRenderer.RenderedEmail;
import com.edgefromzero.notification.email.domain.EmailTemplate;
import java.util.Map;

/**
 * Renders a template that is not stored, with the same engine and allowlist check as {@link EmailRenderer} (the template
 * editor's preview, NTF-08). Sends nothing.
 */
public interface UnsavedTemplateRenderer {

    RenderedEmail renderUnsaved(EmailTemplate template, Map<String, Object> variables);
}
