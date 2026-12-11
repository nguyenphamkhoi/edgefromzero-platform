package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.notification.email.application.EmailRenderer.RenderedEmail;
import com.edgefromzero.notification.email.domain.EmailTemplate;
import com.edgefromzero.notification.email.domain.TemplateCheck;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.StringTemplateResolver;

/**
 * Renders an {@link EmailTemplate} with the Thymeleaf engine alone: string resolvers only (no file, no Spring view),
 * HTML mode for the body, TEXT mode for the text and the subject. The template is checked again before every render,
 * and only its listed variables, {@code siteName} and {@code siteUrl} reach the engine.
 */
final class TemplateRendering {

    private final TemplateEngine html = engine(TemplateMode.HTML);
    private final TemplateEngine text = engine(TemplateMode.TEXT);
    private final String siteName;
    private final String siteUrl;

    TemplateRendering(String siteName, String siteUrl) {
        this.siteName = siteName;
        this.siteUrl = siteUrl;
    }

    RenderedEmail render(EmailTemplate template, Map<String, Object> variables) {
        TemplateCheck.check(template);
        var values = new HashMap<String, Object>();
        values.put("siteName", siteName);
        values.put("siteUrl", siteUrl);
        for (var name : template.variables()) {
            var value = variables.get(name);
            if (value == null) {
                throw new IllegalArgumentException("Template " + template.code() + " needs the variable " + name);
            }
            values.put(name, name.equals(TemplateCheck.LIST_VARIABLE) ? items(template, value) : value.toString());
        }
        var context = new Context(Locale.ENGLISH, values);
        var subject = text.process(template.subject(), context)
                .replaceAll("\\s+", " ")
                .strip();
        return new RenderedEmail(
                subject, html.process(template.bodyHtml(), context), text.process(template.bodyText(), context));
    }

    /**
     * NTF-05: the list {@code items} reaches the engine as plain maps of two strings, {@code title} and {@code link}, so
     * the loop can read nothing else (a delivery's variables come back from JSON as lists and maps).
     */
    private static List<Map<String, String>> items(EmailTemplate template, Object value) {
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException("Template " + template.code() + " needs items as a list");
        }
        var items = new ArrayList<Map<String, String>>();
        for (var element : list) {
            if (!(element instanceof Map<?, ?> item) || item.get("title") == null || item.get("link") == null) {
                throw new IllegalArgumentException("Template " + template.code() + " needs a title and link per item");
            }
            items.add(Map.of(
                    "title",
                    item.get("title").toString(),
                    "link",
                    item.get("link").toString()));
        }
        return items;
    }

    private static TemplateEngine engine(TemplateMode mode) {
        var resolver = new StringTemplateResolver();
        resolver.setTemplateMode(mode);
        resolver.setCacheable(false);
        var engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }
}
