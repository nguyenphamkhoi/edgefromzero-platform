package com.edgefromzero.identity.session.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DeviceLabelTest {

    private static final String CHROME_WIN =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";
    private static final String EDGE_WIN = CHROME_WIN + " Edg/126.0.0.0";
    private static final String OPERA_WIN = CHROME_WIN + " OPR/110.0.0.0";
    private static final String FIREFOX_LINUX =
            "Mozilla/5.0 (X11; Ubuntu; Linux x86_64; rv:127.0) Gecko/20100101 Firefox/127.0";
    private static final String SAFARI_MAC =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15";
    private static final String SAFARI_IOS =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1";
    private static final String CHROME_ANDROID =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final String CHROME_IOS =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/126.0.0.0 Mobile/15E148 Safari/604.1";

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                CHROME_WIN + "|Chrome on Windows",
                EDGE_WIN + "|Edge on Windows",
                OPERA_WIN + "|Opera on Windows",
                FIREFOX_LINUX + "|Firefox on Linux",
                SAFARI_MAC + "|Safari on macOS",
                SAFARI_IOS + "|Safari on iOS",
                CHROME_ANDROID + "|Chrome on Android",
                CHROME_IOS + "|Chrome on iOS",
            })
    void of_commonUserAgents_namesBrowserAndSystem(String userAgent, String expected) {
        assertThat(DeviceLabel.of(userAgent)).isEqualTo(expected);
    }

    @Test
    void of_nullBlankOrUnrecognised_isUnknownDevice() {
        assertThat(DeviceLabel.of(null)).isEqualTo("Unknown device");
        assertThat(DeviceLabel.of("   ")).isEqualTo("Unknown device");
        assertThat(DeviceLabel.of("curl/8.4.0")).isEqualTo("Unknown device");
    }

    @Test
    void of_knownSystemWithoutKnownBrowser_namesTheSystem() {
        assertThat(DeviceLabel.of("SomeApp/1.0 (Windows NT 10.0)")).isEqualTo("Unknown browser on Windows");
    }

    @Test
    void of_knownBrowserWithoutKnownSystem_namesTheBrowser() {
        assertThat(DeviceLabel.of("Mozilla/5.0 (PlayStation) Firefox/100.0")).isEqualTo("Firefox");
    }
}
