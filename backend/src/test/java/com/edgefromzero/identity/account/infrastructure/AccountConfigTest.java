package com.edgefromzero.identity.account.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AccountConfigTest {

    private final AccountConfig config = new AccountConfig();

    @Test
    void passwordHasher_hashesWithBcryptCost12AndASalt() {
        var hasher = config.passwordHasher();

        var first = hasher.hash("correct horse battery");
        var second = hasher.hash("correct horse battery");

        assertThat(first).startsWith("$2a$12$").isNotEqualTo(second).doesNotContain("correct horse");
        assertThat(new BCryptPasswordEncoder().matches("correct horse battery", first))
                .isTrue();
    }

    @Test
    void passwordPolicy_usesTheShippedCommonPasswordList() {
        var policy = config.passwordPolicy();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> policy.check("1234567890"))
                .hasMessageContaining("common");
    }

    @Test
    void identityConstraintErrors_mapTheHandleIndexToHandleTaken() throws Exception {
        var errors = new UniqueConstraintErrors();

        config.identityConstraintErrors(errors).afterPropertiesSet();

        assertThat(errors.find("users_handle_live_uq"))
                .get()
                .extracting(UniqueConstraintErrors.BusinessError::errorCode)
                .isEqualTo(IdentityErrorCode.HANDLE_TAKEN);
    }
}
