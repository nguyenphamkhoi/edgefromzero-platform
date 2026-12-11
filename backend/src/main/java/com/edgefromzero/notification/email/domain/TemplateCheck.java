package com.edgefromzero.notification.email.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The allowlist of an email template (NTF-03). In the HTML body only {@code th:text}, {@code th:href},
 * {@code th:utext="${bodyHtml}"} (NTF-07, for a template that declares {@code bodyHtml}) and {@code [[${name}]]}
 * inlined text are allowed, in the subject and the text body only {@code [[${name}]]}. Every
 * expression is exactly {@code ${name}} with {@code name} one of the template's variables (or {@code siteName},
 * {@code siteUrl}). NTF-05 adds one loop for a template that declares the list {@code items}:
 * {@code th:each="item : ${items}"} in the HTML body, {@code [# th:each="item : ${items}"]…[/]} in the text body, and
 * inside it {@code ${item.title}} and {@code ${item.link}}; {@code ${items}} itself appears nowhere else. Everything else
 * that Thymeleaf could evaluate is refused, so a template can never reach beans, static methods or files.
 */
public final class TemplateCheck {

    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9]*");
    private static final Pattern TH_ATTRIBUTE =
            Pattern.compile("(?i)(?:\\s|^)((?:data-)?th[:-][A-Za-z0-9:_.-]*)\\s*=\\s*(\"[^\"]*\"|'[^']*')");
    private static final Pattern TH_PREFIX = Pattern.compile("(?i)\\b(?:data-)?th[:-]");
    private static final Pattern EXPRESSION = Pattern.compile("\\$\\{([^}]*)}");
    private static final Pattern INLINE = Pattern.compile("\\[\\[(.*?)]]", Pattern.DOTALL);
    private static final Pattern EXACT = Pattern.compile("\\$\\{([A-Za-z][A-Za-z0-9]*(?:\\.[A-Za-z][A-Za-z0-9]*)?)}");
    private static final String[] FORBIDDEN = {"*{", "#{", "@{", "~{", "__", "[(", "[#", "[/"};
    private static final Pattern DANGEROUS_ELEMENT =
            Pattern.compile("(?i)<\\s*/?\\s*(script|iframe|object|embed|form)\\b");
    private static final Pattern EVENT_ATTRIBUTE = Pattern.compile("(?i)<[^>]*\\s(on[a-z]+)\\s*=");
    private static final Pattern SCRIPT_ADDRESS = Pattern.compile("(?i)javascript\\s*:");
    /** Variables that carry the email's purpose: a template that declares one must use it in both bodies (NTF-08). */
    private static final List<String> REQUIRED_WHEN_DECLARED = List.of("link", "unsubscribeUrl");

    /** The one list variable a template may loop over, with {@link #LOOP} (NTF-05). */
    public static final String LIST_VARIABLE = "items";
    /** The only loop: the value of {@code th:each} in the HTML body (NTF-05). */
    public static final String LOOP = "item : ${items}";
    /** The only loop of the text body, closed by {@link #TEXT_LOOP_END} (NTF-05). */
    public static final String TEXT_LOOP_START = "[# th:each=\"item : ${items}\"]";

    public static final String TEXT_LOOP_END = "[/]";
    /** The two fields of one list item. */
    public static final List<String> ITEM_FIELDS = List.of("item.title", "item.link");

    /** The one variable a template may output unescaped, with {@code th:utext} (NTF-07). */
    public static final String UNESCAPED_VARIABLE = "bodyHtml";

    /** The longest subject a template may have. */
    public static final int MAX_SUBJECT = 200;
    /** The longest HTML or text body a template may have, in characters (100 kB). */
    public static final int MAX_BODY = 100 * 1024;

    private TemplateCheck() {}

    /** Throws {@link TemplateInvalidException} naming the first problem found. */
    public static void check(EmailTemplate template) {
        var allowed = new HashSet<>(template.variables());
        allowed.addAll(EmailTemplate.ALWAYS_AVAILABLE);
        var hasList = allowed.remove(LIST_VARIABLE);
        if (hasList) {
            allowed.addAll(ITEM_FIELDS);
        }
        for (var name : template.variables()) {
            if (!NAME.matcher(name).matches()) {
                throw invalid(template, "variable name " + name + " is not a plain name");
            }
        }
        if (template.subject().length() > MAX_SUBJECT) {
            throw invalid(template, "subject is longer than " + MAX_SUBJECT + " characters");
        }
        if (template.subject().contains("\n") || template.subject().contains("\r")) {
            throw invalid(template, "subject is more than one line");
        }
        if (template.bodyHtml().length() > MAX_BODY || template.bodyText().length() > MAX_BODY) {
            throw invalid(template, "a body is longer than 100 kB");
        }
        checkPart(template, "subject", template.subject(), false, allowed);
        checkPart(template, "text body", withoutTextLoops(template, template.bodyText(), hasList), false, allowed);
        checkPart(template, "HTML body", template.bodyHtml(), true, allowed);
        checkActiveContent(template, "subject", template.subject());
        checkActiveContent(template, "text body", template.bodyText());
        checkActiveContent(template, "HTML body", template.bodyHtml());
        for (var name : REQUIRED_WHEN_DECLARED) {
            if (template.variables().contains(name)) {
                var expression = "${" + name + "}";
                if (!template.bodyHtml().contains(expression)
                        || !template.bodyText().contains(expression)) {
                    throw invalid(template, "the variable " + name + " must be used in both bodies");
                }
            }
        }
    }

    /** Scripts, frames, plug-ins, forms, event handlers and {@code javascript:} addresses never reach an email. */
    private static void checkActiveContent(EmailTemplate template, String part, String source) {
        var element = DANGEROUS_ELEMENT.matcher(source);
        if (element.find()) {
            throw invalid(
                    template, part + " uses the element <" + element.group(1).toLowerCase(Locale.ROOT) + ">");
        }
        var handler = EVENT_ATTRIBUTE.matcher(source);
        if (handler.find()) {
            throw invalid(
                    template, part + " uses the attribute " + handler.group(1).toLowerCase(Locale.ROOT));
        }
        if (SCRIPT_ADDRESS.matcher(source).find()) {
            throw invalid(template, part + " uses a javascript: address");
        }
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
                var value = attributes.group(2);
                var exact = EXACT.matcher(value.substring(1, value.length() - 1));
                if (name.equals("th:each")) {
                    // NTF-05 (plan decision 52): one loop, over the declared list only.
                    if (!value.substring(1, value.length() - 1).equals(LOOP)
                            || !template.variables().contains(LIST_VARIABLE)) {
                        throw invalid(template, part + " uses th:each on " + value + "; only " + LOOP + " may be");
                    }
                    continue;
                }
                if (name.equals("th:utext")) {
                    // NTF-07 (plan decision 52): unescaped output only for the declared bodyHtml, which the application
                    // guarantees sanitized.
                    if (!exact.matches()
                            || !exact.group(1).equals(UNESCAPED_VARIABLE)
                            || !template.variables().contains(UNESCAPED_VARIABLE)) {
                        throw invalid(template, part + " uses th:utext on " + value + "; only ${bodyHtml} may be");
                    }
                    continue;
                }
                if (!name.equals("th:text") && !name.equals("th:href")) {
                    throw invalid(template, part + " uses the attribute " + name);
                }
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
            // ${items} is counted here only for th:each, the one place it may appear (the counts below hold that).
            var loopList =
                    html && name.equals(LIST_VARIABLE) && template.variables().contains(LIST_VARIABLE);
            if (!loopList
                    && (!(NAME.matcher(name).matches() || ITEM_FIELDS.contains(name)) || !allowed.contains(name))) {
                throw invalid(template, part + " uses the expression ${" + name + "}");
            }
        }
        if (total != places) {
            throw invalid(template, part + " uses an expression outside th:text, th:href and [[...]]");
        }
    }

    /**
     * The text body with its loops taken out, so the rest is checked as before; a loop in a template without the list,
     * or a start without its end, is refused.
     */
    private static String withoutTextLoops(EmailTemplate template, String source, boolean hasList) {
        if (!source.contains(TEXT_LOOP_START)) {
            return source;
        }
        if (!hasList) {
            throw invalid(template, "text body loops over items, which the template does not declare");
        }
        var starts = source.split(Pattern.quote(TEXT_LOOP_START), -1).length - 1;
        var ends = source.split(Pattern.quote(TEXT_LOOP_END), -1).length - 1;
        if (starts != ends) {
            throw invalid(template, "text body has a loop without its end " + TEXT_LOOP_END);
        }
        return source.replace(TEXT_LOOP_START, "").replace(TEXT_LOOP_END, "");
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
