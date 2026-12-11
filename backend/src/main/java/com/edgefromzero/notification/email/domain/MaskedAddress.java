package com.edgefromzero.notification.email.domain;

/** An email address as an Administrator sees it in a list: the first character, then {@code ***@domain}. */
public final class MaskedAddress {

    private MaskedAddress() {}

    /** {@code alice@example.com} gives {@code a***@example.com}; text without a local part and a domain gives {@code ***}. */
    public static String of(String address) {
        if (address == null) {
            return "***";
        }
        var at = address.lastIndexOf('@');
        if (at < 1 || at == address.length() - 1) {
            return "***";
        }
        return address.charAt(0) + "***" + address.substring(at);
    }
}
