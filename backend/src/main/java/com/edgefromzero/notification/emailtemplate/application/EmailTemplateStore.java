package com.edgefromzero.notification.emailtemplate.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** SQL of {@code notification.email_templates} for the template editor (NTF-08); runs in the caller's transaction. */
public interface EmailTemplateStore {

    List<StoredTemplate> findAll();

    Optional<StoredTemplate> find(String code);

    /**
     * Writes the subject and both bodies when {@code version} is the stored one and raises the version by one; false when
     * another save came first.
     */
    boolean update(
            String code, String subject, String bodyHtml, String bodyText, long version, String actor, Instant now);
}
