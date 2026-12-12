package com.edgefromzero.admin.facade;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

/** {@code platform.site.beta} as {@code application.yml} binds it to {@code SITE_BETA} (Phase 2 plan decision 43). */
class SitePropertiesTest {

    private static SiteProperties bind(MockEnvironment environment) throws IOException {
        for (var source : new YamlPropertySourceLoader().load("app", new ClassPathResource("application.yml"))) {
            environment.getPropertySources().addLast(source);
        }
        return Binder.get(environment).bindOrCreate("platform.site", SiteProperties.class);
    }

    @Test
    void beta_siteBetaUnset_isTrue() throws IOException {
        assertThat(bind(new MockEnvironment()).beta()).isTrue();
    }

    @Test
    void beta_siteBetaFalse_isFalse() throws IOException {
        assertThat(bind(new MockEnvironment().withProperty("SITE_BETA", "false"))
                        .beta())
                .isFalse();
    }

    @Test
    void beta_noPropertyAtAll_isTrue() {
        assertThat(Binder.get(new MockEnvironment())
                        .bindOrCreate("platform.site", SiteProperties.class)
                        .beta())
                .isTrue();
    }
}
