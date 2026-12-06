package com.edgefromzero.common.captcha;

/** Port of the bot check of anonymous forms (ADR 0012). Adapters for a provider are added when the owner approves one. */
public interface CaptchaVerifier {

    /** True when the token proves a human (or when no provider is configured). {@code token} may be null. */
    boolean verify(String token, String clientIp);
}
