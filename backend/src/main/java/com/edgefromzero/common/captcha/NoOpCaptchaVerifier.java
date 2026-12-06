package com.edgefromzero.common.captcha;

import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Component;

/** Accepts every request: used while {@code CAPTCHA_PROVIDER} is unset, empty or {@code none}. */
@Component
@Conditional(NoCaptchaProvider.class)
class NoOpCaptchaVerifier implements CaptchaVerifier {

    @Override
    public boolean verify(String token, String clientIp) {
        return true;
    }
}
