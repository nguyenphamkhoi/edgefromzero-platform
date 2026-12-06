package com.edgefromzero.identity.onetimetoken.application;

import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;

/** Persistence of single-use tokens (table {@code one_time_tokens}); only the hash is stored. */
public interface OneTimeTokenStore {

    void save(OneTimeToken token);
}
