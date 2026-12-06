package com.edgefromzero.common.captcha;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** True when {@code platform.captcha.provider} is missing, empty or {@code none}: an empty {@code CAPTCHA_PROVIDER} means none. */
class NoCaptchaProvider implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        var provider = context.getEnvironment().getProperty("platform.captcha.provider", "");
        return provider.isBlank() || provider.trim().equalsIgnoreCase("none");
    }
}
