package com.edgefromzero.notification.email.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TemplateCheckTest {

    private static EmailTemplate html(String body) {
        return new EmailTemplate("T", "Subject [[${siteName}]]", body, "Hi [[${name}]]", List.of("name", "link"));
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
}
