package com.edgefromzero.identity.totp.api;

import java.util.List;

/** The ten recovery codes, shown once. */
public record RecoveryCodesResponse(List<String> recoveryCodes) {

    @Override
    public String toString() {
        return "RecoveryCodesResponse[***]";
    }
}
