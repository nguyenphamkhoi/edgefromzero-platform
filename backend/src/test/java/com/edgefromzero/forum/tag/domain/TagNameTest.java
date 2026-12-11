package com.edgefromzero.forum.tag.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TagNameTest {

    @Test
    void of_nameWithBlanksAndCase_isTrimmedAndSlugIsLowerCaseWithDashes() {
        var name = TagName.of("  Risk   Management!  ");

        assertThat(name.name()).isEqualTo("Risk Management!");
        assertThat(name.slug()).isEqualTo("risk-management");
    }

    @Test
    void of_runsOutsideAsciiLettersAndDigits_becomeOneDashAndAreTrimmed() {
        assertThat(TagName.of("--C# / .NET--").slug()).isEqualTo("c-net");
        assertThat(TagName.of("Smart Money Concepts (SMC)").slug()).isEqualTo("smart-money-concepts-smc");
        assertThat(TagName.of("Über 4H").slug()).isEqualTo("ber-4h");
        assertThat(TagName.of("XAUUSD").slug()).isEqualTo("xauusd");
    }

    @Test
    void of_thirtyCharacters_isAccepted_andTheSlugStaysWithinThirty() {
        var name = TagName.of("a".repeat(29) + "İ");

        assertThat(name.name()).hasSize(30);
        assertThat(name.slug()).hasSizeLessThanOrEqualTo(30).matches("[a-z0-9]+(-[a-z0-9]+)*");
    }

    @Test
    void of_tooShortTooLongBlankOrNull_isRejected() {
        assertThatThrownBy(() -> TagName.of("a")).isInstanceOf(TagRejectedException.class);
        assertThatThrownBy(() -> TagName.of("  a  ")).isInstanceOf(TagRejectedException.class);
        assertThatThrownBy(() -> TagName.of("x".repeat(31))).isInstanceOf(TagRejectedException.class);
        assertThatThrownBy(() -> TagName.of("   ")).isInstanceOf(TagRejectedException.class);
        assertThatThrownBy(() -> TagName.of(null)).isInstanceOf(TagRejectedException.class);
    }

    @Test
    void of_noLetterOrDigitOrAControlCharacter_isRejected() {
        assertThatThrownBy(() -> TagName.of("日本語")).isInstanceOf(TagRejectedException.class);
        assertThatThrownBy(() -> TagName.of("--")).isInstanceOf(TagRejectedException.class);
        assertThatThrownBy(() -> TagName.of("ab\u0000cd")).isInstanceOf(TagRejectedException.class);
    }
}
