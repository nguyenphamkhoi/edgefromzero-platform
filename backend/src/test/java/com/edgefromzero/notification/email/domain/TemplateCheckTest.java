package com.edgefromzero.notification.email.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TemplateCheckTest {

    private static EmailTemplate html(String body) {
        return new EmailTemplate(
                "T", "Subject [[${siteName}]]", body, "Hi [[${name}]] [[${link}]]", List.of("name", "link"));
    }

    @Test
    void check_allowedExpressions_passes() {
        assertThatCode(() -> TemplateCheck.check(
                        html("<p th:text=\"${name}\">x</p><a th:href=\"${link}\">go</a> [[${name}]] [[${siteUrl}]]")))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "<p th:utext=\"${name}\">x</p>",
                "<p th:attr=\"title=${name}\">x</p>",
                "<p th:with=\"a=${name}\">x</p>",
                "<p th:text=\"*{name}\">x</p>",
                "<p th:text=\"#{msg}\">x</p>",
                "<a th:href=\"@{/x}\">x</a>",
                "<div th:replace=\"~{frag}\">x</div>",
                "<p th:text=\"${__${name}__}\">x</p>",
                "<p th:text=\"${name.length()}\">x</p>",
                "<p th:text=\"${T(java.lang.Runtime).getRuntime()}\">x</p>",
                "<p th:text=\"${other}\">x</p>",
                "<p th:text=\"'a' + ${name}\">x</p>",
                "<p data-th-text=\"${name}\" data-th-inline=\"javascript\">x</p>",
                "[(${name})]",
                "[# th:each=\"a : ${name}\"]x[/]",
                "[[${name.toUpperCase()}]]",
                "[[${missing}]]",
                "<p>${name}</p>"
            })
    void check_forbiddenConstruct_isRefused(String body) {
        assertThatThrownBy(() -> TemplateCheck.check(html(body))).isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_thAttributeInTextBody_isRefused() {
        var template = new EmailTemplate("T", "s", "<p>x</p>", "<a th:text=\"${name}\">", List.of("name"));
        assertThatThrownBy(() -> TemplateCheck.check(template)).isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_expressionInSubjectOutsideInline_isRefused() {
        var template = new EmailTemplate("T", "Hi ${name}", "<p>x</p>", "t", List.of("name"));
        assertThatThrownBy(() -> TemplateCheck.check(template)).isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_variableNameThatIsNotPlain_isRefused() {
        var template = new EmailTemplate("T", "s", "<p>x</p>", "t", List.of("a.b"));
        assertThatThrownBy(() -> TemplateCheck.check(template)).isInstanceOf(TemplateInvalidException.class);
    }

    /** NTF-08's attack table: every construct an edited template could use to reach the engine or the reader. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "<a th:href=\"${link}\">x</a><p th:utext=\"${link}\">x</p>",
                "<a th:href=\"${link}\">x</a><p th:attr=\"href=${link}\">x</p>",
                "<a th:href=\"${link}\">x</a><p th:with=\"x=${link}\">x</p>",
                "<a th:href=\"${link}\">x</a><div th:replace=\"x\">x</div>",
                "<a th:href=\"${link}\">x</a><div th:insert=\"x\">x</div>",
                "<a th:href=\"${link}\">x</a><div th:inline=\"text\">x</div>",
                "<a th:href=\"${link}\">x</a>[(${name})]",
                "<a th:href=\"${link}\">x</a><p th:text=\"*{name}\">x</p>",
                "<a th:href=\"${link}\">x</a><p th:text=\"#{name}\">x</p>",
                "<a th:href=\"@{/x}\">x</a> [[${link}]]",
                "<a th:href=\"${link}\">x</a><p th:text=\"~{x}\">x</p>",
                "<a th:href=\"${link}\">x</a><p th:text=\"${__${name}__}\">x</p>",
                "<a th:href=\"${link}\">x</a><p th:text=\"${#ctx}\">x</p>",
                "<a th:href=\"${link}\">x</a>[[${T(java.lang.Runtime).getRuntime().exec('id')}]]",
                "<a th:href=\"${link}\">x</a>[[${link.getClass()}]]",
                "<a th:href=\"${link}\">x</a>[[${undeclared}]]",
                "<a th:href=\"${link}\">x</a><script>alert(1)</script>",
                "<a th:href=\"${link}\">x</a><iframe src=\"https://x.test\"></iframe>",
                "<a th:href=\"${link}\">x</a><object data=\"x\"></object>",
                "<a th:href=\"${link}\">x</a><embed src=\"x\">",
                "<a th:href=\"${link}\">x</a><form action=\"x\"></form>",
                "<a th:href=\"${link}\">x</a><img src=\"x\" onerror=\"alert(1)\">",
                "<a th:href=\"${link}\">x</a><a href=\"javascript:alert(1)\">x</a>",
                "<a th:href=\"${link}\">x</a><a href=\"JavaScript :alert(1)\">x</a>"
            })
    void check_attackTable_isRefused(String body) {
        assertThatThrownBy(() -> TemplateCheck.check(html(body))).isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_declaredLinkMissingFromABody_isRefused() {
        var noTextLink = new EmailTemplate("T", "s", "<a th:href=\"${link}\">go</a>", "no link", List.of("link"));
        var noHtmlLink = new EmailTemplate("T", "s", "<p>no link</p>", "[[${link}]]", List.of("link"));
        var noUnsubscribe = new EmailTemplate(
                "T", "s", "<a th:href=\"${unsubscribeUrl}\">x</a>", "none", List.of("unsubscribeUrl"));

        assertThatThrownBy(() -> TemplateCheck.check(noTextLink))
                .isInstanceOf(TemplateInvalidException.class)
                .hasMessageContaining("link must be used in both bodies");
        assertThatThrownBy(() -> TemplateCheck.check(noHtmlLink)).isInstanceOf(TemplateInvalidException.class);
        assertThatThrownBy(() -> TemplateCheck.check(noUnsubscribe)).isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_sizeAndLines_areLimited() {
        var twoLines = new EmailTemplate("T", "one\ntwo", "<p>x</p>", "t", List.of());
        var longSubject = new EmailTemplate("T", "s".repeat(201), "<p>x</p>", "t", List.of());
        var longHtml = new EmailTemplate("T", "s", "x".repeat(TemplateCheck.MAX_BODY + 1), "t", List.of());
        var longText = new EmailTemplate("T", "s", "<p>x</p>", "x".repeat(TemplateCheck.MAX_BODY + 1), List.of());
        var longest = new EmailTemplate(
                "T",
                "s".repeat(200),
                "x".repeat(TemplateCheck.MAX_BODY),
                "x".repeat(TemplateCheck.MAX_BODY),
                List.of());

        assertThatThrownBy(() -> TemplateCheck.check(twoLines)).hasMessageContaining("more than one line");
        assertThatThrownBy(() -> TemplateCheck.check(longSubject)).isInstanceOf(TemplateInvalidException.class);
        assertThatThrownBy(() -> TemplateCheck.check(longHtml)).hasMessageContaining("100 kB");
        assertThatThrownBy(() -> TemplateCheck.check(longText)).hasMessageContaining("100 kB");
        assertThatCode(() -> TemplateCheck.check(longest)).doesNotThrowAnyException();
    }

    @Test
    void check_refusal_namesTheConstructNotAClass() {
        assertThatThrownBy(
                        () -> TemplateCheck.check(html("<a th:href=\"${link}\">x</a><p th:attr=\"a=${link}\">x</p>")))
                .hasMessageContaining("th:attr")
                .hasMessageNotContaining("Exception")
                .hasMessageNotContaining("com.edgefromzero");
    }

    private static EmailTemplate issue(String body) {
        return new EmailTemplate(
                "NEWSLETTER_ISSUE",
                "[[${subject}]]",
                body,
                "[[${bodyText}]] [[${unsubscribeUrl}]]",
                List.of("subject", "bodyHtml", "bodyText", "unsubscribeUrl"));
    }

    @Test
    void check_utextOfBodyHtmlDeclared_passes() {
        assertThatCode(() -> TemplateCheck.check(
                        issue("<div th:utext=\"${bodyHtml}\">x</div><a th:href=\"${unsubscribeUrl}\">Unsubscribe</a>")))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "<div th:utext=\"${subject}\">x</div>",
                "<div th:utext=\"${bodyHtml} + 'x'\">x</div>",
                "<div th:utext=\"${bodyHtml.trim()}\">x</div>",
                "<div data-th-utext=\"${subject}\">x</div>",
                "[(${bodyHtml})]"
            })
    void check_utextOfAnythingButBodyHtml_isRefused(String body) {
        assertThatThrownBy(() -> TemplateCheck.check(issue(body + "<a th:href=\"${unsubscribeUrl}\">Unsubscribe</a>")))
                .isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_utextOfBodyHtmlNotDeclared_isRefused() {
        var template = new EmailTemplate("T", "s", "<div th:utext=\"${bodyHtml}\">x</div>", "t", List.of("name"));
        assertThatThrownBy(() -> TemplateCheck.check(template)).isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_seededNewsletterIssue_passes() {
        assertThatCode(() -> TemplateCheck.check(SeedTemplates.load(SeedTemplates.NEWSLETTER_ISSUE)))
                .doesNotThrowAnyException();
    }

    private static EmailTemplate digest(String body, String text) {
        return new EmailTemplate(
                "NOTIFY_DIGEST", "Your [[${periodLabel}]] digest", body, text, List.of("periodLabel", "items"));
    }

    private static final String TEXT_LOOP = "[# th:each=\"item : ${items}\"][[${item.title}]] [[${item.link}]][/]";

    @Test
    void check_loopOverDeclaredItems_passes() {
        assertThatCode(() -> TemplateCheck.check(digest(
                        "<li th:each=\"item : ${items}\"><a th:href=\"${item.link}\" th:text=\"${item.title}\">t</a>"
                                + " [[${item.title}]]</li>",
                        TEXT_LOOP)))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "<li th:each=\"x : ${items}\">a</li>",
                "<li th:each=\"item : ${T(java.lang.Runtime).getRuntime()}\">a</li>",
                "<li th:each=\"item : ${items}, i : ${items}\">a</li>",
                "<li th:each=\"item : ${periodLabel}\">a</li>",
                "<li th:each=\"item : ${items}\" th:text=\"${item.class}\">a</li>",
                "<li th:each=\"item : ${items}\" th:text=\"${item.title.class}\">a</li>",
                "<li th:each=\"item : ${items}\" th:text=\"${items}\">a</li>",
                "<li th:each=\"item : ${items}\">[[${item.getClass()}]]</li>",
                "<li th:each=\"item : ${items}\" data-x=\"${items}\">a</li>",
                "<li th:each=\"item : ${items}\" th:utext=\"${item.title}\">a</li>",
                "<li data-th-each=\"item : ${items}\">[[${items}]]</li>"
            })
    void check_loopAttack_isRefused(String body) {
        assertThatThrownBy(() -> TemplateCheck.check(digest(body, TEXT_LOOP)))
                .isInstanceOf(TemplateInvalidException.class);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[# th:each=\"item : ${items}\"][[${item.title}]]",
                "[# th:each=\"x : ${items}\"][[${x}]][/]",
                "[# th:each=\"item : ${items}\"][(${item.title})][/]",
                "[# th:text=\"${items}\"][/]",
                "[[${items}]]",
                "[# th:each=\"item : ${items}\"][[${item.title.bytes}]][/]"
            })
    void check_textLoopAttack_isRefused(String text) {
        assertThatThrownBy(() -> TemplateCheck.check(digest("<p th:text=\"${periodLabel}\">p</p>", text)))
                .isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_loopWithoutDeclaredItems_isRefused() {
        var html = new EmailTemplate(
                "T", "s", "<li th:each=\"item : ${items}\" th:text=\"${item.title}\">a</li>", "t", List.of("name"));
        var text = new EmailTemplate("T", "s", "<p>x</p>", TEXT_LOOP, List.of("name"));

        assertThatThrownBy(() -> TemplateCheck.check(html)).isInstanceOf(TemplateInvalidException.class);
        assertThatThrownBy(() -> TemplateCheck.check(text)).isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void check_seededDigest_passes() {
        assertThatCode(() -> TemplateCheck.check(SeedTemplates.load(SeedTemplates.NOTIFY_DIGEST)))
                .doesNotThrowAnyException();
    }
}
