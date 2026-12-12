package com.edgefromzero.notification.email.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MaskedAddressTest {

    @Test
    void of_address_keepsTheFirstCharacterAndTheDomain() {
        assertThat(MaskedAddress.of("alice@example.com")).isEqualTo("a***@example.com");
        assertThat(MaskedAddress.of("b@x.io")).isEqualTo("b***@x.io");
    }

    @Test
    void of_notAnAddress_givesStarsOnly() {
        assertThat(MaskedAddress.of(null)).isEqualTo("***");
        assertThat(MaskedAddress.of("@example.com")).isEqualTo("***");
        assertThat(MaskedAddress.of("alice@")).isEqualTo("***");
        assertThat(MaskedAddress.of("alice")).isEqualTo("***");
    }
}
