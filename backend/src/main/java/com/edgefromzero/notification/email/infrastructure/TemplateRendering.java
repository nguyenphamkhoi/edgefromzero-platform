package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.notification.email.application.EmailRenderer.RenderedEmail;
import com.edgefromzero.notification.email.domain.EmailTemplate;
import com.edgefromzero.notification.email.domain.TemplateCheck;
import java.util.HashMap;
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
            values.put(name, value.toString());
        }
        var context = new Context(Locale.ENGLISH, values);
        var subject = text.process(template.subject(), context)
                .replaceAll("\\s+", " ")
                .strip();
        return new RenderedEmail(
                subject, html.process(template.bodyHtml(), context), text.process(template.bodyText(), context));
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
