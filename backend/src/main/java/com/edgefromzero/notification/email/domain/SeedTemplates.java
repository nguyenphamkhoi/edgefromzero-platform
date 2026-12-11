package com.edgefromzero.notification.email.domain;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The seed source of {@code notification.email_templates}: {@code email-templates/<CODE>.subject.txt}, {@code .html},
 * {@code .txt} and {@code .json} (the variable list) on the classpath. Used by the Flyway seed migration and by
 * {@code SeededTemplatesTest}, so a seed that fails {@link TemplateCheck} fails the build.
 */
public final class SeedTemplates {

    /** The notification emails of NTF-04, one per type that can have the email channel. */
    public static final List<String> NOTIFY_CODES = List.of(
            "NOTIFY_REPLY_IN_WATCHED",
            "NOTIFY_MENTION",
            "NOTIFY_ANSWER_ACCEPTED",
            "NOTIFY_REPORT_OUTCOME",
            "NOTIFY_MODERATION_QUEUE");

    /** The double opt-in email of NTF-06 (Phase 2 plan decision 29). */
    public static final String NEWSLETTER_CONFIRM = "NEWSLETTER_CONFIRM";

    /** The newsletter issue email of NTF-07 (variables {@code subject}, {@code bodyHtml}, {@code bodyText}). */
    public static final String NEWSLETTER_ISSUE = "NEWSLETTER_ISSUE";

    /** The digest email of NTF-05 (variables {@code displayName}, {@code periodLabel}, the list {@code items}). */
    public static final String NOTIFY_DIGEST = "NOTIFY_DIGEST";

    /**
     * Every seeded template: the account emails in the order of the spec, then each later feature's codes appended
     * (Phase 2 plan decision 30).
     */
    public static final List<String> CODES = List.of(
            "ACCOUNT_VERIFY_EMAIL",
            "ACCOUNT_RESET_PASSWORD",
            "ACCOUNT_ALREADY_REGISTERED",
            "ACCOUNT_EMAIL_CHANGE_CONFIRM",
            "ACCOUNT_EMAIL_CHANGE_NOTICE",
            "ACCOUNT_EXPORT_READY",
            "ACCOUNT_DELETION_SCHEDULED",
            "ACCOUNT_INVITATION",
            "NOTIFY_REPLY_IN_WATCHED",
            "NOTIFY_MENTION",
            "NOTIFY_ANSWER_ACCEPTED",
            "NOTIFY_REPORT_OUTCOME",
            "NOTIFY_MODERATION_QUEUE",
            NEWSLETTER_CONFIRM,
            NEWSLETTER_ISSUE,
            NOTIFY_DIGEST);

    private static final TypeReference<List<String>> NAMES = new TypeReference<>() {};

    private SeedTemplates() {}

    /** Reads and checks every seed; throws {@link TemplateInvalidException} for the first that fails. */
    public static List<EmailTemplate> loadAll() {
        return CODES.stream().map(SeedTemplates::load).toList();
    }

    public static EmailTemplate load(String code) {
        try {
            var template = new EmailTemplate(
                    code,
                    read(code + ".subject.txt").strip(),
                    read(code + ".html"),
                    read(code + ".txt"),
                    new ObjectMapper().readValue(read(code + ".json"), NAMES));
            TemplateCheck.check(template);
            return template;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the seed of " + code, e);
        }
    }

    private static String read(String file) throws IOException {
        try (var in = SeedTemplates.class.getResourceAsStream("/email-templates/" + file)) {
            if (in == null) {
                throw new IOException("Missing seed file email-templates/" + file);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
