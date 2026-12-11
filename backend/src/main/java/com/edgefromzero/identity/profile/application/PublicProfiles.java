package com.edgefromzero.identity.profile.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** IDN-11: the public profile of a member by handle; unknown and deleted accounts are the same {@code 404}. */
@Service
public class PublicProfiles {

    private final ProfileStore store;

    public PublicProfiles(ProfileStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public PublicProfile byHandle(String handle) {
        var row = store.findLiveByHandle(handle)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Member not found."));
        return ProfileViews.publicOf(row, store.roleNames(row.id()));
    }
}
