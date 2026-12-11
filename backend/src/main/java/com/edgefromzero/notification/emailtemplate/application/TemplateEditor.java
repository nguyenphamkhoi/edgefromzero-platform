package com.edgefromzero.notification.emailtemplate.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/** The Administrator saving a template, and the request's address for the audit entry (null when there is none). */
public record TemplateEditor(UUID id, @Nullable String ip) {}
