package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.notification.email.domain.EmailTemplate;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import com.edgefromzero.notification.email.domain.TemplateInvalidException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TemplateRenderingTest {

    private final TemplateRendering rendering = new TemplateRendering("EdgeFromZero", "https://example.test");

    @Test
    void render_verifyEmail_fillsSubjectHtmlAndText() {
        var rendered = rendering.render(
                SeedTemplates.load("ACCOUNT_VERIFY_EMAIL"),
                Map.of("displayName", "Ada", "link", "https://example.test/verify?t=abc", "expiresInHours", 24));

        assertThat(rendered.subject()).isEqualTo("Verify your email for EdgeFromZero");
        assertThat(rendered.html())
                .contains("Hi Ada,")
                .contains("href=\"https://example.test/verify?t=abc\"")
                .contains("24 hours");
        assertThat(rendered.text()).contains("Verify my email: https://example.test/verify?t=abc");
    }

    @Test
    void render_variableWithHtml_isEscapedInTheHtmlBody() {
        var rendered = rendering.render(
                SeedTemplates.load("ACCOUNT_EMAIL_CHANGE_NOTICE"),
                Map.of("displayName", "<script>alert(1)</script>", "newEmailMasked", "a***@x.test"));

        assertThat(rendered.html()).doesNotContain("<script>").contains("&lt;script&gt;");
    }

    @Test
    void render_subjectWithLineBreak_isOneLine() {
        var template = new EmailTemplate("T", "Hi [[${displayName}]]", "<p>x</p>", "t", List.of("displayName"));

        var rendered = rendering.render(template, Map.of("displayName", "Ada\r\nBcc: x@y.test"));

        assertThat(rendered.subject()).doesNotContain("\n").doesNotContain("\r");
    }

    @Test
    void render_missingVariable_fails() {
        var template = SeedTemplates.load("ACCOUNT_RESET_PASSWORD");
        var variables = Map.<String, Object>of("displayName", "Ada", "expiresInMinutes", 30);

        assertThatThrownBy(() -> rendering.render(template, variables))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("link");
    }

    @Test
    void render_extraVariable_isIgnored() {
        var template = new EmailTemplate("T", "s", "<p>[[${siteName}]]</p>", "[[${siteUrl}]]", List.of());

        var rendered = rendering.render(template, Map.of("siteName", "Evil", "other", "x"));

        assertThat(rendered.html()).contains("EdgeFromZero");
        assertThat(rendered.text()).isEqualTo("https://example.test");
    }

    @Test
    void render_templateBreakingTheAllowlist_isRefusedBeforeRendering() {
        var template = new EmailTemplate("T", "s", "<p th:utext=\"${a}\">x</p>", "t", List.of("a"));

        assertThatThrownBy(() -> rendering.render(template, Map.of("a", "b")))
                .isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void render_everySeed_rendersWithItsVariables() {
        for (var template : SeedTemplates.loadAll()) {
            var variables = new java.util.HashMap<String, Object>();
            template.variables().forEach(name -> variables.put(name, "v-" + name));

            var rendered = rendering.render(template, variables);

            assertThat(rendered.subject()).isNotBlank();
            assertThat(rendered.html()).doesNotContain("[[").doesNotContain("th:");
            assertThat(rendered.text()).doesNotContain("[[");
        }
    }
}
