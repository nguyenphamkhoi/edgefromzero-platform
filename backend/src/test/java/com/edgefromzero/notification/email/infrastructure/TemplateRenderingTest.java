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
            if (template.variables().contains("items")) {
                variables.put("items", List.of(Map.of("title", "v-title", "link", "https://example.test/x")));
            }

            var rendered = rendering.render(template, variables);

            assertThat(rendered.subject()).isNotBlank();
            assertThat(rendered.html()).doesNotContain("[[").doesNotContain("th:");
            assertThat(rendered.text()).doesNotContain("[[");
        }
    }

    @Test
    void render_digest_listsEveryItemEscapedInBothBodies() {
        var rendered = rendering.render(
                SeedTemplates.load(SeedTemplates.NOTIFY_DIGEST),
                Map.of(
                        "displayName", "Ada",
                        "periodLabel", "daily",
                        "unsubscribeUrl", "https://example.test/unsubscribe#token=t",
                        "items",
                                List.of(
                                        Map.of(
                                                "title",
                                                "<b>Stops</b> & targets",
                                                "link",
                                                "https://example.test/forum/t/1/s"),
                                        Map.of(
                                                "title",
                                                "New post: Risk",
                                                "link",
                                                "https://example.test/posts/risk/"))));

        assertThat(rendered.subject()).isEqualTo("Your daily digest from EdgeFromZero");
        assertThat(rendered.html())
                .doesNotContain("<b>Stops</b>")
                .contains("&lt;b&gt;Stops&lt;/b&gt; &amp; targets")
                .contains("href=\"https://example.test/forum/t/1/s\"")
                .contains("href=\"https://example.test/posts/risk/\"")
                .contains("href=\"https://example.test/unsubscribe#token=t\"")
                .doesNotContain("th:");
        assertThat(rendered.text())
                .contains("- &lt;b&gt;Stops&lt;/b&gt; &amp; targets\n  https://example.test/forum/t/1/s")
                .contains("- New post: Risk\n  https://example.test/posts/risk/")
                .doesNotContain("[#")
                .doesNotContain("[/]");
    }

    @Test
    void render_digestItemsNotAList_fails() {
        var template = SeedTemplates.load(SeedTemplates.NOTIFY_DIGEST);
        var variables = Map.<String, Object>of(
                "displayName", "Ada", "periodLabel", "daily", "unsubscribeUrl", "u", "items", "not a list");

        assertThatThrownBy(() -> rendering.render(template, variables)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void render_digestItemWithoutALink_fails() {
        var template = SeedTemplates.load(SeedTemplates.NOTIFY_DIGEST);
        var variables = Map.<String, Object>of(
                "displayName", "Ada",
                "periodLabel", "daily",
                "unsubscribeUrl", "u",
                "items", List.of(Map.of("title", "x")));

        assertThatThrownBy(() -> rendering.render(template, variables)).isInstanceOf(IllegalArgumentException.class);
    }
}
