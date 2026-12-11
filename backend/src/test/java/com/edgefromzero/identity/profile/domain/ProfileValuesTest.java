package com.edgefromzero.identity.profile.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ProfileValuesTest {

    @Test
    void bio_withControlCharacters_keepsNewlineAndTrims() {
        assertThat(Bio.parse("  hello\u0000\u0007\r\nworld\t ")).contains("hello\nworld");
    }

    @Test
    void bio_blank_isEmpty() {
        assertThat(Bio.parse(" \n ")).isEmpty();
    }

    @Test
    void bio_exactly300CodePoints_isAccepted() {
        assertThat(Bio.parse("a".repeat(300))).isPresent();
    }

    @Test
    void bio_301Characters_isRejected() {
        assertThatThrownBy(() -> Bio.parse("a".repeat(301))).isInstanceOf(ProfileRejectedException.class);
    }

    @Test
    void website_https_isAccepted() {
        assertThat(WebsiteUrl.parse(" https://example.com/me ")).contains("https://example.com/me");
    }

    @Test
    void website_blank_isEmpty() {
        assertThat(WebsiteUrl.parse("  ")).isEmpty();
    }

    @Test
    void website_otherSchemeOrNoHostOrTooLong_isRejected() {
        for (var bad : new String[] {
            "javascript:alert(1)", "ftp://example.com", "example.com", "https://", "https://a b.com", "not a url"
        }) {
            assertThatThrownBy(() -> WebsiteUrl.parse(bad)).as(bad).isInstanceOf(ProfileRejectedException.class);
        }
        assertThatThrownBy(() -> WebsiteUrl.parse("https://example.com/" + "a".repeat(190)))
                .isInstanceOf(ProfileRejectedException.class);
    }

    @Test
    void timeZone_regionIdAndUtc_areAccepted() {
        assertThat(TimeZoneId.parse("Europe/Berlin")).isEqualTo("Europe/Berlin");
        assertThat(TimeZoneId.parse("UTC")).isEqualTo("UTC");
    }

    @Test
    void timeZone_offsetsAndUnknownIds_areRejected() {
        for (var bad : new String[] {"+02:00", "GMT+2", "Etc/GMT+2", "Mars/Base", "", "Z"}) {
            assertThatThrownBy(() -> TimeZoneId.parse(bad)).as(bad).isInstanceOf(ProfileRejectedException.class);
        }
    }
}
