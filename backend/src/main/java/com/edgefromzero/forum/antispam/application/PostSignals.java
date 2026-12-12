package com.edgefromzero.forum.antispam.application;

import org.springframework.lang.Nullable;

/**
 * The bot signals a composer sends with a new Thread or Reply (FRM-14, ADR 0012): the honeypot {@code website}, which a
 * person never fills (the field is hidden), and the {@code captchaToken} for {@code CaptchaVerifier} (null while no
 * provider is configured).
 */
public record PostSignals(
        @Nullable String website, @Nullable String captchaToken) {

    /** No signals: an empty honeypot and no token (callers that are not the composer). */
    public static final PostSignals NONE = new PostSignals(null, null);

    /** True when the honeypot holds anything but blanks: a bot, answered with success and nothing stored. */
    public boolean honeypotFilled() {
        return website != null && !website.isBlank();
    }

    @Override
    public String toString() {
        return "PostSignals[honeypotFilled=" + honeypotFilled() + "]";
    }
}
