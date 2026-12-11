package com.edgefromzero.identity.passwordreset.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.domain.PasswordPolicy;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import org.springframework.stereotype.Service;

/**
 * IDN-06: the Member opens a reset link, or the first Administrator an invitation link, and chooses a password. Not
 * transactional itself: the password policy and the BCrypt hash come first, outside any transaction, then
 * {@link PasswordSetter} consumes the token and stores the credential.
 */
@Service
public class SetPassword {

    private final PasswordPolicy policy;
    private final PasswordHasher hasher;
    private final PasswordSetter setter;

    public SetPassword(PasswordPolicy policy, PasswordHasher hasher, PasswordSetter setter) {
        this.policy = policy;
        this.hasher = hasher;
        this.setter = setter;
    }

    public void reset(String rawToken, String newPassword, String ip) {
        set(TokenPurpose.RESET_PASSWORD, rawToken, newPassword, PasswordResetEvents.RESET_AUDIT_ACTION, ip);
    }

    public void acceptInvitation(String rawToken, String password, String ip) {
        set(TokenPurpose.INVITATION, rawToken, password, PasswordResetEvents.INVITATION_AUDIT_ACTION, ip);
    }

    private void set(TokenPurpose purpose, String rawToken, String password, String auditAction, String ip) {
        try {
            policy.check(password);
        } catch (RegistrationRejectedException rejected) {
            throw new BusinessException(IdentityErrorCode.of(rejected.problem()), rejected.getMessage());
        }
        setter.complete(purpose, rawToken, hasher.hash(password), auditAction, ip);
    }
}
