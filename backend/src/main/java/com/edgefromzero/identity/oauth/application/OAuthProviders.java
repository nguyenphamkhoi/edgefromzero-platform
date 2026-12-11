package com.edgefromzero.identity.oauth.application;

import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import java.util.List;

/** The providers that are configured: the ones whose button the pages show. */
public interface OAuthProviders {

    List<OAuthProvider> configured();
}
