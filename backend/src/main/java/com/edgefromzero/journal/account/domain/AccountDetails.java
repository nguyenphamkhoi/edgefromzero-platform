package com.edgefromzero.journal.account.domain;

import com.edgefromzero.journal.money.domain.Decimals;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * The fields of a Trading account its owner sets, checked (JRN-01 §3): the name 1–50 characters after trimming, the
 * broker at most 50 (blank is none), the platform {@code MT5}/{@code OTHER}, the kind {@code DEMO}/{@code LIVE}, the
 * currency three upper-case letters (ISO 4217 form), the Server UTC offset −720 to +840 minutes in steps of 15 and the
 * starting balance 0 or more with at most 4 decimals ({@code NUMERIC(19,4)}). {@code broker} is null for none.
 */
public record AccountDetails(
        String name,
        String broker,
        Platform platform,
        AccountKind kind,
        String currency,
        int serverUtcOffsetMinutes,
        BigDecimal startingBalance) {

    public static final int NAME_MAX = 50;
    public static final int BROKER_MAX = 50;
    public static final int OFFSET_MIN = -720;
    public static final int OFFSET_MAX = 840;
    public static final int OFFSET_STEP = 15;

    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

    /** The checked fields; the first broken rule is an {@link AccountRejectedException}. */
    public static AccountDetails of(
            String name,
            String broker,
            String platform,
            String kind,
            String currency,
            Integer serverUtcOffsetMinutes,
            String startingBalance) {
        return new AccountDetails(
                name(name),
                broker(broker),
                choice(Platform.class, "platform", platform),
                choice(AccountKind.class, "kind", kind),
                currency(currency),
                offset(serverUtcOffsetMinutes),
                balance(startingBalance));
    }

    private static String name(String raw) {
        var name = raw == null ? "" : raw.strip();
        var length = name.codePointCount(0, name.length());
        if (length < 1 || length > NAME_MAX) {
            throw new AccountRejectedException("name must be 1 to 50 characters.");
        }
        if (name.codePoints().anyMatch(Character::isISOControl)) {
            throw new AccountRejectedException("name must be plain text.");
        }
        return name;
    }

    private static String broker(String raw) {
        var broker = raw == null ? "" : raw.strip();
        if (broker.isEmpty()) {
            return null;
        }
        if (broker.codePointCount(0, broker.length()) > BROKER_MAX) {
            throw new AccountRejectedException("broker may have at most 50 characters.");
        }
        if (broker.codePoints().anyMatch(Character::isISOControl)) {
            throw new AccountRejectedException("broker must be plain text.");
        }
        return broker;
    }

    private static <E extends Enum<E>> E choice(Class<E> type, String field, String raw) {
        try {
            return Enum.valueOf(type, raw == null ? "" : raw);
        } catch (IllegalArgumentException e) {
            throw new AccountRejectedException(
                    field + " must be one of " + Arrays.toString(type.getEnumConstants()) + ".");
        }
    }

    private static String currency(String raw) {
        if (raw == null || !CURRENCY.matcher(raw).matches()) {
            throw new AccountRejectedException("currency must be three upper-case letters, such as USD.");
        }
        return raw;
    }

    private static int offset(Integer raw) {
        if (raw == null || raw < OFFSET_MIN || raw > OFFSET_MAX || raw % OFFSET_STEP != 0) {
            throw new AccountRejectedException("serverUtcOffsetMinutes must be -720 to 840 in steps of 15.");
        }
        return raw;
    }

    private static BigDecimal balance(String raw) {
        BigDecimal value;
        try {
            value = Decimals.parse("startingBalance", raw, 15, 4);
        } catch (IllegalArgumentException e) {
            throw new AccountRejectedException(e.getMessage());
        }
        if (value.signum() < 0) {
            throw new AccountRejectedException("startingBalance must be 0 or more.");
        }
        return value;
    }
}
