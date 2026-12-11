package com.edgefromzero.common.html;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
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
 *   <li>{@code class} only {@code language-<name>} on a {@code code} directly inside {@code pre};
 *   <li>FORUM only (FRM-04): a Quote block {@code <blockquote data-quote="<handle>" data-quote-link="/forum/t/<n>/<slug>">}
 *       with an optional {@code #reply-<k>} on the link; any other value of either attribute drops both and leaves a plain
 *       {@code blockquote}; a {@code blockquote} inside a Quote block is unwrapped (flattened), and a Quote block holding
 *       more than 1 000 characters of text is refused with {@code 400 VALIDATION_FAILED};
 *   <li>FORUM only (FRM-05): a Mention link {@code <a data-mention href="/members/<handle>">} is the one relative
 *       {@code href} kept, and only together with {@code data-mention}; {@code data-mention} on any other link is dropped.
 *       {@link MentionMarkup} makes these links; a submitted one is unwrapped and resolved again by the forum.
 *   <li>FORUM only (CMS-08): a link to a blog Post's address {@code /posts/<slug>/} without {@code data-mention} keeps its
 *       relative {@code href} (the first post of a Discussion thread links to its Post).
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
    static final String QUOTE_ATTR = "data-quote";
    static final String QUOTE_LINK_ATTR = "data-quote-link";
    static final String MENTION_ATTR = "data-mention";
    /** The most text a Quote block holds, in characters. */
    public static final int QUOTE_MAX = 1_000;

    private static final Pattern YOUTUBE_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Set<String> CALLOUTS = Set.of("note", "warning", "tip");
    private static final Pattern MEDIA_SRC = Pattern.compile("/media/[a-z0-9-]+(/[a-z0-9-]+)+\\.(png|jpg)");
    private static final Pattern CODE_LANGUAGE = Pattern.compile("language-[a-z0-9+#-]{1,30}");
    /** A Handle (GLOSSARY): 3–20 of {@code [a-z0-9_]}. */
    private static final Pattern QUOTE_HANDLE = Pattern.compile("[a-z0-9_]{3,20}");
    /** A Thread's address (Phase 2 decision 16), optionally at one of its Replies. */
    private static final Pattern QUOTE_LINK = Pattern.compile(
            "/forum/t/[1-9][0-9]{0,17}/(?=[a-z0-9-]{1,80}(#|$))[a-z0-9]+(-[a-z0-9]+)*(#reply-[1-9][0-9]{0,8})?");

    /** A Mention link's address: a Member's profile (GLOSSARY Handle). */
    static final Pattern MENTION_HREF = Pattern.compile("/members/[a-z0-9_]{3,20}");

    /** A blog Post's address (Phase 2 decision 16): its Slug with the trailing slash (CMS-08). */
    static final Pattern POST_HREF = Pattern.compile("/posts/[a-z0-9]+(-[a-z0-9]+)*/");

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
        var safelist = (policy == SanitizerPolicy.FORUM ? new ForumSafelist() : new Safelist())
                .addTags(TAGS)
                .addAttributes("a", "href")
                .addProtocols("a", "href", "http", "https", "mailto")
                .addAttributes("img", "src", "alt")
                .addAttributes("div", YOUTUBE_ATTR, CALLOUT_ATTR)
                .addAttributes("code", "class");
        if (policy.linkRel() != null) {
            safelist.addEnforcedAttribute("a", "rel", policy.linkRel());
        }
        if (policy == SanitizerPolicy.FORUM) {
            safelist.addAttributes("blockquote", QUOTE_ATTR, QUOTE_LINK_ATTR);
            safelist.addAttributes("a", MENTION_ATTR);
        }
        return safelist;
    }

    /**
     * The FORUM allowlist: a link's relative {@code href} survives only when it is a Mention link's address and the link
     * carries {@code data-mention} (FRM-05), or when it is a Post's address (CMS-08); every other {@code href} still needs
     * one of the allowed protocols.
     */
    private static final class ForumSafelist extends Safelist {

        @Override
        public boolean isSafeAttribute(String tagName, Element el, Attribute attr) {
            if ("a".equals(tagName)
                    && "href".equals(attr.getKey())
                    && el.hasAttr(MENTION_ATTR)
                    && MENTION_HREF.matcher(attr.getValue()).matches()) {
                return true;
            }
            if ("a".equals(tagName)
                    && "href".equals(attr.getKey())
                    && !el.hasAttr(MENTION_ATTR)
                    && POST_HREF.matcher(attr.getValue()).matches()) {
                return true;
            }
            return super.isSafeAttribute(tagName, el, attr);
        }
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
        quotes(body);
        for (var link : body.select("a[" + MENTION_ATTR + "]")) {
            if (MENTION_HREF.matcher(link.attr("href")).matches()) {
                link.attr(MENTION_ATTR, "");
            } else {
                link.removeAttr(MENTION_ATTR);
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

    /**
     * Quote blocks (FRM-04): both attributes valid or neither kept; inside a valid one every {@code blockquote} is
     * unwrapped; its text is at most {@link #QUOTE_MAX} characters. Only the FORUM policy lets the attributes through.
     */
    private static void quotes(Element body) {
        for (var quote : body.select("blockquote[" + QUOTE_ATTR + "], blockquote[" + QUOTE_LINK_ATTR + "]")) {
            if (quote.parent() == null) {
                continue; // unwrapped inside an outer Quote block
            }
            if (!QUOTE_HANDLE.matcher(quote.attr(QUOTE_ATTR)).matches()
                    || !QUOTE_LINK.matcher(quote.attr(QUOTE_LINK_ATTR)).matches()) {
                quote.removeAttr(QUOTE_ATTR);
                quote.removeAttr(QUOTE_LINK_ATTR);
                continue;
            }
            for (var inner : quote.select("blockquote")) {
                if (inner != quote) {
                    inner.unwrap();
                }
            }
            var text = quote.text();
            if (text.codePointCount(0, text.length()) > QUOTE_MAX) {
                throw new BusinessException(
                        CommonErrorCode.VALIDATION_FAILED, "A quote holds at most " + QUOTE_MAX + " characters.");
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
