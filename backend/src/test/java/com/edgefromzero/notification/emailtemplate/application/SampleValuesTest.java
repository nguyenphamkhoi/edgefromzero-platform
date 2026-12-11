package com.edgefromzero.notification.emailtemplate.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SampleValuesTest {

    @Test
    void of_knownNames_getTheirSampleKinds() {
        var values = SampleValues.of(
                List.of("displayName", "link", "unsubscribeUrl", "expiresInHours", "bodyHtml", "title"),
                "https://site.test");

        assertThat(values)
                .containsEntry("displayName", "Alex")
                .containsEntry("link", "https://site.test/example")
                .containsEntry("unsubscribeUrl", "https://site.test/example")
                .containsEntry("expiresInHours", "3")
                .containsEntry("bodyHtml", SampleValues.PARAGRAPH)
                .containsEntry("title", "sample title");
        assertThat(values.keySet())
                .containsExactly("displayName", "link", "unsubscribeUrl", "expiresInHours", "bodyHtml", "title");
    }
}
