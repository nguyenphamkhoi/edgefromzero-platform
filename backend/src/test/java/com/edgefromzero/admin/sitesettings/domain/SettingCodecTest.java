package com.edgefromzero.admin.sitesettings.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.admin.facade.SettingKey;
import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SocialLink;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SettingCodecTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static void assertRejected(SettingKey<?> key, String value, String message) {
        assertThatThrownBy(() -> SettingCodec.parse(key, json(value)))
                .isInstanceOfSatisfying(SettingRejectedException.class, e -> {
                    assertThat(e.key()).isEqualTo(key.name());
                    assertThat(e.getMessage()).startsWith(key.name()).contains(message);
                });
    }

    @Test
    void parse_text_isTrimmedAndKeptWithinItsLimits() {
        assertThat(SettingCodec.parse(SiteSettingKeys.SITE_NAME, json("\"  Edge  \"")))
                .isEqualTo("Edge");
        assertThat(SettingCodec.parse(SiteSettingKeys.SITE_NAME, json("\"" + "é".repeat(60) + "\"")))
                .hasSize(60);
        assertThat(SettingCodec.parse(SiteSettingKeys.SITE_BANNER, json("\"\"")))
                .isEmpty();
    }

    @Test
    void parse_textOutOfRangeWrongTypeOrControlCharacters_isRejected() {
        assertRejected(SiteSettingKeys.SITE_NAME, "\"   \"", "1 to 60 characters");
        assertRejected(SiteSettingKeys.SITE_NAME, "\"" + "a".repeat(61) + "\"", "1 to 60 characters");
        assertRejected(SiteSettingKeys.SITE_TAGLINE, "\"" + "a".repeat(121) + "\"", "at most 120 characters");
        assertRejected(SiteSettingKeys.SITE_NAME, "12", "must be text");
        assertRejected(SiteSettingKeys.SITE_BANNER, "\"one\\ntwo\"", "control characters");
    }

    @Test
    void parse_flag_acceptsOnlyBooleans() {
        assertThat(SettingCodec.parse(SiteSettingKeys.REGISTRATION_OPEN, json("false")))
                .isFalse();
        assertRejected(SiteSettingKeys.REGISTRATION_OPEN, "\"false\"", "true or false");
        assertRejected(SiteSettingKeys.REGISTRATION_OPEN, "0", "true or false");
    }

    @Test
    void parse_count_acceptsWholeNumbersInRange() {
        assertThat(SettingCodec.parse(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB, json("10000")))
                .isEqualTo(10_000);
        assertRejected(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB, "0", "from 1 to 10000");
        assertRejected(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB, "10001", "from 1 to 10000");
        assertRejected(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB, "5.5", "whole number");
        assertRejected(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB, "\"5\"", "whole number");
        assertRejected(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB, "99999999999", "whole number");
        assertRejected(SiteSettingKeys.FORUM_IMAGE_MIN_LEVEL, "4", "from 0 to 3");
    }

    @Test
    void parse_limit_isANumberOrEmptyForNoLimit() {
        var key = SiteSettingKeys.linksPerPost(0);
        assertThat(SettingCodec.parse(key, json("0"))).isEqualTo(OptionalInt.of(0));
        assertThat(SettingCodec.parse(key, json("\"\""))).isEqualTo(OptionalInt.empty());
        assertRejected(key, "101", "or empty for no limit");
        assertRejected(key, "-1", "or empty for no limit");
        assertRejected(key, "\"none\"", "or empty for no limit");
    }

    @Test
    void parse_links_keepsTrimmedHttpsLinks() {
        var links = SettingCodec.parse(
                SiteSettingKeys.SITE_SOCIAL_LINKS,
                json("[{\"name\":\" YouTube \",\"url\":\"https://www.youtube.com/@edge\"}]"));

        assertThat(links).containsExactly(new SocialLink("YouTube", "https://www.youtube.com/@edge"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "[1]",
                "[{\"name\":\"X\"}]",
                "[{\"name\":\"X\",\"url\":\"https://x.test\",\"extra\":1}]",
                "[{\"name\":\"\",\"url\":\"https://x.test\"}]",
                "[{\"name\":\"0123456789012345678901234567890\",\"url\":\"https://x.test\"}]",
                "[{\"name\":1,\"url\":\"https://x.test\"}]",
                "[{\"name\":\"X\",\"url\":\"http://x.test\"}]",
                "[{\"name\":\"X\",\"url\":\"javascript:alert(1)\"}]",
                "[{\"name\":\"X\",\"url\":\"https://user@x.test\"}]",
                "[{\"name\":\"X\",\"url\":\"https:///path\"}]",
                "[{\"name\":\"X\",\"url\":\"https://x.test/a b\"}]",
                "[{\"name\":\"X\",\"url\":\"https://x.test/%zz\"}]",
                "[{\"name\":\"X\",\"url\":5}]"
            })
    void parse_badLinks_areRejected(String value) {
        assertThatThrownBy(() -> SettingCodec.parse(SiteSettingKeys.SITE_SOCIAL_LINKS, json(value)))
                .isInstanceOf(SettingRejectedException.class);
    }

    @Test
    void parse_tooManyOrTooLongLinks_isRejected() {
        var nine =
                "[" + String.join(",", java.util.Collections.nCopies(9, "{\"name\":\"X\",\"url\":\"https://x.test\"}"))
                        + "]";
        assertRejected(SiteSettingKeys.SITE_SOCIAL_LINKS, nine, "at most 8 links");
        var longUrl = "https://x.test/" + "a".repeat(190);
        assertRejected(
                SiteSettingKeys.SITE_SOCIAL_LINKS,
                "[{\"name\":\"X\",\"url\":\"" + longUrl + "\"}]",
                "at most 200 characters");
    }

    @Test
    void parse_missingValue_isRejected() {
        assertThatThrownBy(() -> SettingCodec.parse(SiteSettingKeys.SITE_NAME, null))
                .isInstanceOf(SettingRejectedException.class);
        assertRejected(SiteSettingKeys.SITE_NAME, "null", "needs a value");
    }

    @Test
    void toJson_everyDefault_parsesBackToItself() {
        for (var key : SiteSettingKeys.ALL) {
            var json = SettingCodec.toJson(key, key.defaultValue());
            assertThat(SettingCodec.parse(key, json)).as(key.name()).isEqualTo(key.defaultValue());
        }
    }

    @Test
    void toJson_valuesOfEachType_haveTheirJsonForm() {
        assertThat(SettingCodec.toJson(SiteSettingKeys.linksPerPost(3), OptionalInt.empty()))
                .isEqualTo(json("\"\""));
        assertThat(SettingCodec.toJson(SiteSettingKeys.linksPerPost(0), OptionalInt.of(2)))
                .isEqualTo(json("2"));
        assertThat(SettingCodec.toJson(
                        SiteSettingKeys.SITE_SOCIAL_LINKS, List.of(new SocialLink("GitHub", "https://github.com/x"))))
                .isEqualTo(json("[{\"name\":\"GitHub\",\"url\":\"https://github.com/x\"}]"));
        assertThat(SettingCodec.toJson(SiteSettingKeys.REGISTRATION_OPEN, true)).isEqualTo(json("true"));
    }
}
