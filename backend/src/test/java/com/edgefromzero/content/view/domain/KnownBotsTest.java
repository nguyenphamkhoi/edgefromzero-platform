package com.edgefromzero.content.view.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class KnownBotsTest {

    @Test
    void markers_areTheSpecList() {
        assertThat(KnownBots.MARKERS)
                .containsExactly(
                        "bot",
                        "crawler",
                        "spider",
                        "slurp",
                        "facebookexternalhit",
                        "headless",
                        "curl",
                        "wget",
                        "python-requests");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "   ",
                "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
                "Mozilla/5.0 (compatible; bingBOT/2.0)",
                "SomeCrawler/1.0",
                "Baiduspider",
                "Mozilla/5.0 (compatible; Yahoo! Slurp)",
                "facebookexternalhit/1.1",
                "Mozilla/5.0 HeadlessChrome/120.0",
                "curl/8.5.0",
                "Wget/1.21",
                "python-requests/2.31"
            })
    void isBot_emptyOrMarked_isTrue(String agent) {
        assertThat(KnownBots.isBot(agent)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0 Safari/537.36",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148"
            })
    void isBot_browser_isFalse(String agent) {
        assertThat(KnownBots.isBot(agent)).isFalse();
    }
}
