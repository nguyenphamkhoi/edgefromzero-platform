package com.edgefromzero.notification.email.application;

import java.util.Map;

/** Turns a template code and its variables into subject, HTML and text. NTF-03 provides the real implementation. */
public interface EmailRenderer {

    RenderedEmail render(String templateCode, Map<String, Object> variables);

    record RenderedEmail(String subject, String html, String text) {}
}
