package com.edgefromzero.identity.signingkey.infrastructure;

import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class SigningKeyConfig {

    @Bean
    SigningKeySettings signingKeySettings(
            @Value("${platform.jwt.signing-keys-dir}") Path dir,
            @Value("${platform.jwt.active-kid}") String activeKid,
            @Value("${platform.jwt.generate-missing-key:false}") boolean generateMissing,
            @Value("${platform.identity.access-token-ttl:PT15M}") Duration accessTokenTtl) {
        PemKeyFiles.requireValidKid(activeKid);
        return new SigningKeySettings(dir.toAbsolutePath().normalize(), activeKid, generateMissing, accessTokenTtl);
    }
}
