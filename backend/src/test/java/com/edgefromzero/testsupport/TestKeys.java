package com.edgefromzero.testsupport;

import com.edgefromzero.identity.signingkey.SigningKeyFixtures.InMemoryStore;
import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** In-memory signing keys for web-slice tests that verify real tokens; import it next to {@code TokenConfig}. */
@TestConfiguration(proxyBeanMethods = false)
public class TestKeys {

    @Bean
    SigningKeys signingKeys(Clock clock) throws IOException {
        var dir = Files.createTempDirectory("test-keys");
        PemKeyFiles.generate(dir, "k1");
        var keys = new SigningKeys(
                new InMemoryStore(), new SigningKeySettings(dir, "k1", false, Duration.ofMinutes(15)), clock);
        keys.activateConfiguredKey();
        return keys;
    }
}
