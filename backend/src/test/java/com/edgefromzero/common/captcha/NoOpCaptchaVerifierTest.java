package com.edgefromzero.common.captcha;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class NoOpCaptchaVerifierTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(NoOpCaptchaVerifier.class);

    @Test
    void adapter_propertyMissing_isCreated() {
        runner.run(ctx -> assertThat(ctx).hasSingleBean(CaptchaVerifier.class));
    }

    @Test
    void adapter_emptyProvider_isCreated() {
        runner.withPropertyValues("platform.captcha.provider=")
                .run(ctx -> assertThat(ctx).hasSingleBean(CaptchaVerifier.class));
    }

    @Test
    void adapter_providerNone_isCreatedAndAcceptsEverything() {
        runner.withPropertyValues("platform.captcha.provider=none").run(ctx -> {
            assertThat(ctx).hasSingleBean(CaptchaVerifier.class);
            assertThat(ctx.getBean(CaptchaVerifier.class).verify(null, "203.0.113.1"))
                    .isTrue();
        });
    }

    @Test
    void adapter_otherProvider_isNotCreated() {
        runner.withPropertyValues("platform.captcha.provider=turnstile")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(CaptchaVerifier.class));
    }
}
