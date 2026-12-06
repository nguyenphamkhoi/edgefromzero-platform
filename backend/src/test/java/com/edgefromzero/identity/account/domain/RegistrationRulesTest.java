package com.edgefromzero.identity.account.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RegistrationRulesTest {

    private static final CommonPasswords COMMON = CommonPasswords.load();
    private static final PasswordPolicy POLICY = new PasswordPolicy(COMMON);

    private static RegistrationProblem problemOf(Runnable action) {
        return org.assertj.core.api.Assertions.catchThrowableOfType(RegistrationRejectedException.class, action::run)
                .problem();
    }

    @Test
    void emailAddress_withSpacesAndCapitals_isTrimmedAndLowerCased() {
        assertThat(new EmailAddress("  Jane.Doe@Example.COM ").value()).isEqualTo("jane.doe@example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "plain", "a@b", "a@@b.com", "a b@c.com", "@c.com", "a@.com", "a@c..com"})
    void emailAddress_withBadShape_isRejected(String value) {
        assertThat(problemOf(() -> new EmailAddress(value))).isEqualTo(RegistrationProblem.EMAIL_INVALID);
    }

    @Test
    void emailAddress_longerThan254_isRejected() {
        var tooLong = "a".repeat(60) + "@" + "b".repeat(190) + ".com";

        assertThat(problemOf(() -> new EmailAddress(tooLong))).isEqualTo(RegistrationProblem.EMAIL_INVALID);
    }

    @Test
    void emailAddress_toString_hidesTheAddress() {
        assertThat(new EmailAddress("a@b.com").toString()).doesNotContain("a@b.com");
    }

    @Test
    void displayName_withSpaces_isTrimmed() {
        assertThat(new DisplayName("  Jane Doe ").value()).isEqualTo("Jane Doe");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "<b>x</b>", "line\nbreak"})
    void displayName_withNoTextOrMarkup_isRejected(String value) {
        assertThat(problemOf(() -> new DisplayName(value))).isEqualTo(RegistrationProblem.DISPLAY_NAME_INVALID);
    }

    @Test
    void displayName_of51Characters_isRejectedAnd50Accepted() {
        assertThat(new DisplayName("x".repeat(50)).value()).hasSize(50);
        assertThat(problemOf(() -> new DisplayName("x".repeat(51))))
                .isEqualTo(RegistrationProblem.DISPLAY_NAME_INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "a_b_c_1", "xxxxxxxxxxxxxxxxxxxx", "user_2026"})
    void handle_withAllowedShape_isAccepted(String value) {
        assertThat(new Handle(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "xxxxxxxxxxxxxxxxxxxxx", "Bob", "a-b", "a b", "bob!", "tiếng"})
    void handle_withBadShape_isInvalid(String value) {
        assertThat(problemOf(() -> new Handle(value))).isEqualTo(RegistrationProblem.HANDLE_INVALID);
    }

    @Test
    void handle_null_isInvalid() {
        assertThat(problemOf(() -> new Handle(null))).isEqualTo(RegistrationProblem.HANDLE_INVALID);
    }

    @Test
    void handle_inTheReservedList_isReserved() {
        assertThat(ReservedHandles.all()).hasSize(25);
        for (var reserved : ReservedHandles.all()) {
            if (reserved.length() >= 3) {
                assertThat(problemOf(() -> new Handle(reserved))).isEqualTo(RegistrationProblem.HANDLE_RESERVED);
            }
        }
        assertThat(ReservedHandles.isReserved("me")).isTrue();
    }

    @Test
    void commonPasswords_resource_holdsTenThousandLowerCasedEntries() {
        assertThat(COMMON.size()).isGreaterThanOrEqualTo(10_000);
        assertThat(COMMON.contains("PASSWORD")).isTrue();
        assertThat(COMMON.contains("a-long-unusual-passphrase-1f3k9")).isFalse();
    }

    @Test
    void passwordPolicy_withNinePasswordCharacters_isTooWeak() {
        assertThat(problemOf(() -> POLICY.check("xK3$mQ9vL"))).isEqualTo(RegistrationProblem.PASSWORD_TOO_WEAK);
    }

    @Test
    void passwordPolicy_withTenCharacters_isAccepted() {
        POLICY.check("xK3$mQ9vLz");
    }

    @Test
    void passwordPolicy_withACommonPasswordInAnyCase_isTooWeak() {
        var common = CommonPasswords.load();
        var candidate = common.contains("1234567890") ? "1234567890" : "qwertyuiop";

        assertThat(problemOf(() -> POLICY.check(candidate.toUpperCase())))
                .isEqualTo(RegistrationProblem.PASSWORD_TOO_WEAK);
    }

    @Test
    void passwordPolicy_of129Characters_isTooLong() {
        assertThatThrownBy(() -> POLICY.check("xK3$".repeat(33)))
                .isInstanceOfSatisfying(
                        RegistrationRejectedException.class,
                        e -> assertThat(e.problem()).isEqualTo(RegistrationProblem.PASSWORD_TOO_LONG));
        POLICY.check("xK3$".repeat(32));
    }

    @Test
    void account_register_startsPendingAsMemberAtTrustLevelZero() {
        var now = Instant.parse("2026-12-07T10:00:00Z");

        var account = Account.register(
                Ids.newId(), new EmailAddress("a@b.com"), new Handle("jane"), new DisplayName("Jane"), now);

        assertThat(account.status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
        assertThat(account.roles()).containsExactly(Role.MEMBER);
        assertThat(account.trustLevel()).isZero();
        assertThat(account.createdAt()).isEqualTo(now);
    }

    @Test
    void identityErrorCode_mapsEveryProblemToItsApiCode() {
        assertThat(IdentityErrorCode.of(RegistrationProblem.HANDLE_INVALID))
                .isEqualTo(IdentityErrorCode.HANDLE_INVALID);
        assertThat(IdentityErrorCode.of(RegistrationProblem.HANDLE_RESERVED))
                .isEqualTo(IdentityErrorCode.HANDLE_RESERVED);
        assertThat(IdentityErrorCode.of(RegistrationProblem.PASSWORD_TOO_WEAK))
                .isEqualTo(IdentityErrorCode.PASSWORD_TOO_WEAK);
        assertThat(IdentityErrorCode.of(RegistrationProblem.PASSWORD_TOO_LONG))
                .isEqualTo(CommonErrorCode.VALIDATION_FAILED);
        assertThat(IdentityErrorCode.of(RegistrationProblem.EMAIL_INVALID))
                .isEqualTo(CommonErrorCode.VALIDATION_FAILED);
        assertThat(IdentityErrorCode.HANDLE_TAKEN.status().value()).isEqualTo(409);
    }
}
