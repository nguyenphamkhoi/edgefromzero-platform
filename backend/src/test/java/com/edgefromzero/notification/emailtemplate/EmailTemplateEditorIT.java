package com.edgefromzero.notification.emailtemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.email.application.EmailRenderer;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * NTF-08 against PostgreSQL (skipped without Docker): list, read, save with optimistic locking and the audit entry,
 * preview with sample values, and the allowlist on save and preview. The edited template is put back to its seed after
 * each test, because other test classes render it.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class EmailTemplateEditorIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/admin/email-templates";
    private static final String CODE = "NOTIFY_MODERATION_QUEUE";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private EmailRenderer renderer;

    @Autowired
    private ObjectMapper json;

    private TestTokens tokens;
    private UUID admin;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        admin = UUID.randomUUID();
        restoreSeed();
    }

    @AfterEach
    void restoreSeed() {
        var seed = SeedTemplates.load(CODE);
        jdbc.update(
                "UPDATE notification.email_templates SET subject = ?, body_html = ?, body_text = ? WHERE code = ?",
                seed.subject(),
                seed.bodyHtml(),
                seed.bodyText(),
                CODE);
    }

    private String adminToken() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mvc.perform(request.header("Authorization", token));
    }

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return call(request, adminToken());
    }

    private long version() {
        return jdbc.queryForObject("SELECT version FROM notification.email_templates WHERE code = ?", Long.class, CODE);
    }

    private String body(String subject, String html, String text, Long version) throws Exception {
        var map = new LinkedHashMap<String, Object>();
        map.put("subject", subject);
        map.put("bodyHtml", html);
        map.put("bodyText", text);
        if (version != null) {
            map.put("version", version);
        }
        return json.writeValueAsString(map);
    }

    private static final String HTML = "<p>Queue</p><p><a th:href=\"${link}\">[[${title}]]</a></p>"
            + "<p><a th:href=\"${preferencesUrl}\">Settings</a> <a th:href=\"${unsubscribeUrl}\">Stop</a></p>";
    private static final String TEXT = "Queue [[${title}]] [[${link}]] [[${preferencesUrl}]] [[${unsubscribeUrl}]]";

    private List<String> auditPayloads() {
        return jdbc.queryForList(
                "SELECT payload::text FROM notification.outbox_events WHERE payload->>'targetId' = ?"
                        + " AND payload->>'action' = 'email-template.updated' AND payload->>'actorId' = ?",
                String.class,
                CODE,
                admin.toString());
    }

    @Test
    void listEmailTemplates_everySeed_inCodesOrderWithEditedFlag() throws Exception {
        var result = call(get(BASE)).andExpect(status().isOk());
        for (int i = 0; i < SeedTemplates.CODES.size(); i++) {
            result.andExpect(jsonPath("$[" + i + "].code").value(SeedTemplates.CODES.get(i)));
        }
        result.andExpect(jsonPath("$.length()").value(SeedTemplates.CODES.size()));
        var index = SeedTemplates.CODES.indexOf(CODE);
        result.andExpect(jsonPath("$[" + index + "].edited").value(false))
                .andExpect(jsonPath("$[" + index + "].variables[0]").value("title"));

        jdbc.update("UPDATE notification.email_templates SET subject = 'Changed' WHERE code = ?", CODE);

        call(get(BASE)).andExpect(jsonPath("$[" + index + "].edited").value(true));
    }

    @Test
    void getEmailTemplate_known_returnsTextVariablesAndVersion() throws Exception {
        var seed = SeedTemplates.load(CODE);
        call(get(BASE + "/" + CODE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(CODE))
                .andExpect(jsonPath("$.subject").value(seed.subject()))
                .andExpect(jsonPath("$.bodyHtml").value(seed.bodyHtml()))
                .andExpect(jsonPath("$.bodyText").value(seed.bodyText()))
                .andExpect(
                        jsonPath("$.variables.length()").value(seed.variables().size()))
                .andExpect(jsonPath("$.version").value(version()));
    }

    @Test
    void getEmailTemplate_unknown_isNotFound() throws Exception {
        call(get(BASE + "/NO_SUCH"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        call(put(BASE + "/NO_SUCH").contentType(MediaType.APPLICATION_JSON).content(body("s", HTML, TEXT, 0L)))
                .andExpect(status().isNotFound());
    }

    @Test
    void endpoints_withoutTemplateEdit_areForbidden() throws Exception {
        var member = "Bearer " + tokens.of(UUID.randomUUID(), true, false, Role.MEMBER);
        var adminWithoutMfa = "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN);

        call(get(BASE), member).andExpect(status().isForbidden());
        call(get(BASE + "/" + CODE), adminWithoutMfa).andExpect(status().isForbidden());
        call(
                        put(BASE + "/" + CODE)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("New", HTML, TEXT, version())),
                        member)
                .andExpect(status().isForbidden());
        call(
                        post(BASE + "/" + CODE + "/preview")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("New", HTML, TEXT, null)),
                        member)
                .andExpect(status().isForbidden());
    }

    @Test
    void updateEmailTemplate_valid_savesRaisesVersionAuditsAndRendersAtOnce() throws Exception {
        var before = version();

        call(put(BASE + "/" + CODE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("New queue item: [[${title}]]", HTML, TEXT, before)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("New queue item: [[${title}]]"))
                .andExpect(jsonPath("$.version").value(before + 1));

        assertThat(version()).isEqualTo(before + 1);
        var rendered = renderer.render(
                CODE,
                Map.of(
                        "title", "Spam",
                        "link", "https://x.test/l",
                        "preferencesUrl", "https://x.test/p",
                        "unsubscribeUrl", "https://x.test/u"));
        assertThat(rendered.subject()).isEqualTo("New queue item: Spam");
        assertThat(rendered.html()).contains("<p>Queue</p>");
        var audits = auditPayloads();
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0))
                .contains("\"subject\": \"New queue item: [[${title}]]\"")
                .contains("\"changed\": [\"subject\", \"bodyHtml\", \"bodyText\"]")
                .doesNotContain("<p>Queue</p>");
    }

    @Test
    void updateEmailTemplate_staleVersion_isConflictAndKeepsText() throws Exception {
        var current = version();
        call(put(BASE + "/" + CODE).contentType(MediaType.APPLICATION_JSON).content(body("First", HTML, TEXT, current)))
                .andExpect(status().isOk());

        call(put(BASE + "/" + CODE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Second", HTML, TEXT, current)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEMPLATE_VERSION_CONFLICT"));

        assertThat(jdbc.queryForObject(
                        "SELECT subject FROM notification.email_templates WHERE code = ?", String.class, CODE))
                .isEqualTo("First");
    }

    @Test
    void updateEmailTemplate_invalidText_isTemplateInvalidAndLeavesTheOldText() throws Exception {
        var seed = SeedTemplates.load(CODE);
        var current = version();

        call(put(BASE + "/" + CODE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("x", HTML + "<p th:utext=\"${title}\">x</p>", TEXT, current)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEMPLATE_INVALID"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("th:utext")));
        call(put(BASE + "/" + CODE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("x", "<p>no link</p>", TEXT, current)))
                .andExpect(jsonPath("$.code").value("TEMPLATE_INVALID"));

        assertThat(version()).isEqualTo(current);
        assertThat(jdbc.queryForObject(
                        "SELECT body_html FROM notification.email_templates WHERE code = ?", String.class, CODE))
                .isEqualTo(seed.bodyHtml());
        assertThat(auditPayloads()).isEmpty();
    }

    @Test
    void updateEmailTemplate_missingFields_isValidationFailed() throws Exception {
        call(put(BASE + "/" + CODE).contentType(MediaType.APPLICATION_JSON).content(body("x", HTML, TEXT, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        call(put(BASE + "/" + CODE).contentType(MediaType.APPLICATION_JSON).content(body(" ", HTML, TEXT, 0L)))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void previewEmailTemplate_unsavedText_rendersSampleValuesAndSendsNothing() throws Exception {
        var deliveries = jdbc.queryForObject("SELECT count(*) FROM notification.email_deliveries", Long.class);

        call(post(BASE + "/" + CODE + "/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Preview [[${title}]]", HTML, TEXT, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("Preview sample title"))
                .andExpect(jsonPath("$.html").value(org.hamcrest.Matchers.containsString("/example")))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("sample title")));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.email_deliveries", Long.class))
                .isEqualTo(deliveries);
        assertThat(jdbc.queryForObject(
                        "SELECT subject FROM notification.email_templates WHERE code = ?", String.class, CODE))
                .isEqualTo(SeedTemplates.load(CODE).subject());
    }

    @Test
    void previewEmailTemplate_invalidText_isTemplateInvalid() throws Exception {
        call(post(BASE + "/" + CODE + "/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("x", HTML + "<script>x</script>", TEXT, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEMPLATE_INVALID"));
        call(post(BASE + "/NO_SUCH/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("x", HTML, TEXT, null)))
                .andExpect(status().isNotFound());
    }
}
