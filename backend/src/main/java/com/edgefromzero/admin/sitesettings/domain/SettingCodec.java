package com.edgefromzero.admin.sitesettings.domain;

import com.edgefromzero.admin.facade.SettingKey;
import com.edgefromzero.admin.facade.SettingType;
import com.edgefromzero.admin.facade.SocialLink;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * Turns the JSON value of a setting into its typed value and back, checking the limits of its {@link SettingType}. The
 * same check runs on a save and on every read of a stored value.
 */
public final class SettingCodec {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private SettingCodec() {}

    /** The typed value of {@code json} for {@code key}; texts are trimmed. */
    @SuppressWarnings("unchecked")
    public static <T> T parse(SettingKey<T> key, JsonNode json) {
        if (json == null || json.isNull() || json.isMissingNode()) {
            throw rejected(key, "needs a value.");
        }
        SettingType<?> type = key.type();
        Object value =
                switch (type) {
                    case SettingType.Text text -> text(key, json, text);
                    case SettingType.Flag flag -> flag(key, json);
                    case SettingType.Count count -> count(key, json, count.min(), count.max());
                    case SettingType.Limit limit -> limit(key, json, limit);
                    case SettingType.Links links -> links(key, json, links);
                };
        return (T) value;
    }

    /** The JSON form of a typed value of {@code key}. */
    public static JsonNode toJson(SettingKey<?> key, Object value) {
        SettingType<?> type = key.type();
        return switch (type) {
            case SettingType.Text text -> JSON.textNode((String) value);
            case SettingType.Flag flag -> JSON.booleanNode((Boolean) value);
            case SettingType.Count count -> JSON.numberNode((Integer) value);
            case SettingType.Limit limit -> {
                var optional = (OptionalInt) value;
                yield optional.isPresent() ? JSON.numberNode(optional.getAsInt()) : JSON.textNode("");
            }
            case SettingType.Links links -> {
                var array = JSON.arrayNode();
                for (var item : (List<?>) value) {
                    var link = (SocialLink) item;
                    array.addObject().put("name", link.name()).put("url", link.url());
                }
                yield array;
            }
        };
    }

    private static String text(SettingKey<?> key, JsonNode json, SettingType.Text type) {
        if (!json.isTextual()) {
            throw rejected(key, "must be text.");
        }
        var value = json.asText().strip();
        var length = value.codePointCount(0, value.length());
        if (length < type.minLength() || length > type.maxLength()) {
            throw rejected(
                    key,
                    type.minLength() == 0
                            ? "must be at most " + type.maxLength() + " characters."
                            : "must be " + type.minLength() + " to " + type.maxLength() + " characters.");
        }
        if (hasControlCharacter(value)) {
            throw rejected(key, "must not hold line breaks or control characters.");
        }
        return value;
    }

    private static Boolean flag(SettingKey<?> key, JsonNode json) {
        if (!json.isBoolean()) {
            throw rejected(key, "must be true or false.");
        }
        return json.booleanValue();
    }

    private static Integer count(SettingKey<?> key, JsonNode json, int min, int max) {
        if (!json.isIntegralNumber() || !json.canConvertToInt() || json.intValue() < min || json.intValue() > max) {
            throw rejected(key, "must be a whole number from " + min + " to " + max + ".");
        }
        return json.intValue();
    }

    private static OptionalInt limit(SettingKey<?> key, JsonNode json, SettingType.Limit type) {
        if (json.isTextual() && json.asText().isBlank()) {
            return OptionalInt.empty();
        }
        if (!json.isIntegralNumber()
                || !json.canConvertToInt()
                || json.intValue() < type.min()
                || json.intValue() > type.max()) {
            throw rejected(
                    key,
                    "must be a whole number from " + type.min() + " to " + type.max() + ", or empty for no limit.");
        }
        return OptionalInt.of(json.intValue());
    }

    private static List<SocialLink> links(SettingKey<?> key, JsonNode json, SettingType.Links type) {
        if (!json.isArray()) {
            throw rejected(key, "must be a list of links.");
        }
        if (json.size() > type.maxCount()) {
            throw rejected(key, "must hold at most " + type.maxCount() + " links.");
        }
        var links = new ArrayList<SocialLink>();
        for (var item : json) {
            if (!item.isObject() || item.size() != 2 || !item.has("name") || !item.has("url")) {
                throw rejected(key, "must hold links of a name and a url only.");
            }
            var name = item.get("name");
            if (!name.isTextual()) {
                throw rejected(key, "must hold link names as text.");
            }
            var label = name.asText().strip();
            var length = label.codePointCount(0, label.length());
            if (length < 1 || length > type.maxNameLength() || hasControlCharacter(label)) {
                throw rejected(
                        key, "must hold link names of 1 to " + type.maxNameLength() + " characters on one line.");
            }
            links.add(new SocialLink(label, url(key, item.get("url"), type.maxUrlLength())));
        }
        return List.copyOf(links);
    }

    private static String url(SettingKey<?> key, JsonNode json, int maxLength) {
        var message = "must hold https addresses of at most " + maxLength + " characters.";
        if (!json.isTextual()) {
            throw rejected(key, message);
        }
        var value = json.asText().strip();
        if (value.isEmpty() || value.length() > maxLength || value.chars().anyMatch(c -> c <= ' ' || c == 127)) {
            throw rejected(key, message);
        }
        try {
            var uri = new URI(value);
            if (!"https".equals(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getHost().isBlank()
                    || uri.getRawUserInfo() != null) {
                throw rejected(key, message);
            }
        } catch (URISyntaxException e) {
            throw rejected(key, message);
        }
        return value;
    }

    private static boolean hasControlCharacter(String value) {
        return value.codePoints().anyMatch(Character::isISOControl);
    }

    private static SettingRejectedException rejected(SettingKey<?> key, String problem) {
        return new SettingRejectedException(key.name(), key.name() + " " + problem);
    }
}
