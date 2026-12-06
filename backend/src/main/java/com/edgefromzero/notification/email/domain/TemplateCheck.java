package com.edgefromzero.notification.email.domain;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The allowlist of an email template (NTF-03). In the HTML body only {@code th:text}, {@code th:href} and
 * {@code [[${name}]]} inlined text are allowed, in the subject and the text body only {@code [[${name}]]}. Every
 * expression is exactly {@code ${name}} with {@code name} one of the template's variables (or {@code siteName},
 * {@code siteUrl}). Everything else that Thymeleaf could evaluate is refused, so a template can never reach beans,
 * static methods or files.
 */
public final class TemplateCheck {

    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9]*");
    private static final Pattern TH_ATTRIBUTE =
            Pattern.compile("(?i)(?:\\s|^)((?:data-)?th[:-][A-Za-z0-9:_.-]*)\\s*=\\s*(\"[^\"]*\"|'[^']*')");
    private static final Pattern TH_PREFIX = Pattern.compile("(?i)\\b(?:data-)?th[:-]");
    private static final Pattern EXPRESSION = Pattern.compile("\\$\\{([^}]*)}");
    private static final Pattern INLINE = Pattern.compile("\\[\\[(.*?)]]", Pattern.DOTALL);
    private static final Pattern EXACT = Pattern.compile("\\$\\{([A-Za-z][A-Za-z0-9]*)}");
    private static final String[] FORBIDDEN = {"*{", "#{", "@{", "~{", "__", "[(", "[#", "[/"};

    private TemplateCheck() {}

    /** Throws {@link TemplateInvalidException} naming the first problem found. */
    public static void check(EmailTemplate template) {
        var allowed = new HashSet<>(template.variables());
        allowed.addAll(EmailTemplate.ALWAYS_AVAILABLE);
        for (var name : template.variables()) {
            if (!NAME.matcher(name).matches()) {
                throw invalid(template, "variable name " + name + " is not a plain name");
            }
        }
        if (template.subject().length() > 200) {
            throw invalid(template, "subject is longer than 200 characters");
        }
        checkPart(template, "subject", template.subject(), false, allowed);
        checkPart(template, "text body", template.bodyText(), false, allowed);
        checkPart(template, "HTML body", template.bodyHtml(), true, allowed);
    }

    private static void checkPart(
            EmailTemplate template, String part, String source, boolean html, Set<String> allowed) {
        for (var token : FORBIDDEN) {
            if (source.contains(token)) {
                throw invalid(template, part + " uses " + token);
            }
        }
        int places = 0;
        if (html) {
            var attributes = TH_ATTRIBUTE.matcher(source);
            while (attributes.find()) {
                places++;
                var name = attributes.group(1).toLowerCase(Locale.ROOT);
                if (!name.equals("th:text") && !name.equals("th:href")) {
                    throw invalid(template, part + " uses the attribute " + name);
                }
                var value = attributes.group(2);
                var exact = EXACT.matcher(value.substring(1, value.length() - 1));
                if (!exact.matches() || !allowed.contains(exact.group(1))) {
                    throw invalid(template, part + " has the expression " + value + " in " + name);
                }
            }
            if (count(TH_PREFIX.matcher(source)) != places) {
                throw invalid(template, part + " has a th: attribute that is not name=\"...\"");
            }
        } else if (TH_PREFIX.matcher(source).find()) {
            throw invalid(template, part + " uses a th: attribute");
        }
        var inlines = INLINE.matcher(source);
        while (inlines.find()) {
            places++;
            var exact = EXACT.matcher(inlines.group(1));
            if (!exact.matches() || !allowed.contains(exact.group(1))) {
                throw invalid(template, part + " has the inlined expression [[" + inlines.group(1) + "]]");
            }
        }
        var expressions = EXPRESSION.matcher(source);
        int total = 0;
        while (expressions.find()) {
            total++;
            var name = expressions.group(1);
            if (!NAME.matcher(name).matches() || !allowed.contains(name)) {
                throw invalid(template, part + " uses the expression ${" + name + "}");
            }
        }
        if (total != places) {
            throw invalid(template, part + " uses an expression outside th:text, th:href and [[...]]");
        }
    }

    private static int count(Matcher matcher) {
        int n = 0;
        while (matcher.find()) {
            n++;
        }
        return n;
    }

    private static TemplateInvalidException invalid(EmailTemplate template, String message) {
        return new TemplateInvalidException("Template " + template.code() + ": " + message);
    }
}
