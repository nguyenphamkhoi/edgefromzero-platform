package com.edgefromzero.common.html;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

/**
 * The only way rich text reaches a {@code *_html} column (ADR 0009, Phase 2 decision 4). A jsoup allowlist keeps
 * {@code p h2 h3 h4 strong em u s ul ol li blockquote code pre br hr table thead tbody tr th td a img div}; then:
 *
 * <ul>
 *   <li>{@code a[href]} only with {@code http}, {@code https} or {@code mailto}; FORUM links get the policy's {@code rel};
 *   <li>{@code img[src]} only for an own upload ({@code /media/<module>/…/<name>.png|jpg}), with optional {@code alt};
 *       any other image is removed;
 *   <li>{@code div} only as a YouTube placeholder {@code <div data-youtube-id="<11 chars>"></div>} (emptied; an invalid id
 *       removes it) or a callout {@code <div data-callout="note|warning|tip">}; any other {@code div} is unwrapped;
 *   <li>{@code class} only {@code language-<name>} on a {@code code} directly inside {@code pre}.
 * </ul>
 *
 * No {@code style}, no event attribute, no iframe, script or SVG survives. Sanitizing a result again changes nothing;
 * reads never sanitize again.
 */
@Component
public class HtmlSanitizer {

    private static final String[] TAGS = {
        "p",
        "h2",
        "h3",
        "h4",
        "strong",
        "em",
        "u",
        "s",
        "ul",
        "ol",
        "li",
        "blockquote",
        "code",
        "pre",
        "br",
        "hr",
        "table",
        "thead",
        "tbody",
        "tr",
        "th",
        "td",
        "a",
        "img",
        "div"
    };
    static final String YOUTUBE_ATTR = "data-youtube-id";
    static final String CALLOUT_ATTR = "data-callout";
    private static final Pattern YOUTUBE_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Set<String> CALLOUTS = Set.of("note", "warning", "tip");
    private static final Pattern MEDIA_SRC = Pattern.compile("/media/[a-z0-9-]+(/[a-z0-9-]+)+\\.(png|jpg)");
    private static final Pattern CODE_LANGUAGE = Pattern.compile("language-[a-z0-9+#-]{1,30}");

    private final Map<SanitizerPolicy, Safelist> safelists = new EnumMap<>(SanitizerPolicy.class);

    public HtmlSanitizer() {
        for (var policy : SanitizerPolicy.values()) {
            safelists.put(policy, safelist(policy));
        }
    }

    /**
     * Cleans {@code html} (null is empty) by {@code policy}. Input longer than the policy's limit is refused with
     * {@code 400 VALIDATION_FAILED}.
     */
    public SanitizedHtml sanitize(String html, SanitizerPolicy policy) {
        var input = html == null ? "" : html;
        if (input.length() > policy.maxLength()) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED,
                    "The text is longer than " + policy.maxLength() + " characters.");
        }
        Document clean = new Cleaner(safelists.get(policy)).clean(Jsoup.parseBodyFragment(input));
        tidy(clean.body());
        clean.outputSettings()
                .prettyPrint(false)
                .charset(StandardCharsets.UTF_8)
                .escapeMode(Entities.EscapeMode.base);
        return new SanitizedHtml(clean.body().html(), clean.body().text());
    }

    private static Safelist safelist(SanitizerPolicy policy) {
        var safelist = new Safelist()
                .addTags(TAGS)
                .addAttributes("a", "href")
                .addProtocols("a", "href", "http", "https", "mailto")
                .addAttributes("img", "src", "alt")
                .addAttributes("div", YOUTUBE_ATTR, CALLOUT_ATTR)
                .addAttributes("code", "class");
        if (policy.linkRel() != null) {
            safelist.addEnforcedAttribute("a", "rel", policy.linkRel());
        }
        return safelist;
    }

    /** The rules a tag-and-attribute allowlist cannot express: attribute values and where a tag sits. */
    private static void tidy(Element body) {
        for (var img : body.select("img")) {
            if (!MEDIA_SRC.matcher(img.attr("src")).matches()) {
                img.remove();
            }
        }
        for (var code : body.select("code[class]")) {
            var parent = code.parent();
            var insidePre = parent != null && "pre".equals(parent.normalName());
            if (!insidePre || !CODE_LANGUAGE.matcher(code.attr("class")).matches()) {
                code.removeAttr("class");
            }
        }
        for (var div : body.select("div")) {
            if (div.parent() == null) {
                continue; // inside a div removed above
            }
            if (div.hasAttr(YOUTUBE_ATTR)) {
                youtube(div);
            } else if (CALLOUTS.contains(div.attr(CALLOUT_ATTR))) {
                continue;
            } else {
                div.unwrap();
            }
        }
    }

    private static void youtube(Element div) {
        var id = div.attr(YOUTUBE_ATTR);
        if (!YOUTUBE_ID.matcher(id).matches()) {
            div.remove();
            return;
        }
        div.empty();
        div.clearAttributes();
        div.attr(YOUTUBE_ATTR, id);
    }
}
