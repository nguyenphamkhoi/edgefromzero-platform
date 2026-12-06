package com.edgefromzero.identity.signingkey.application;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Component;

/** Activates the configured signing key once the context is built and before the server takes requests. */
@Component
@DependsOn("identityFlyway")
class SigningKeyStartup implements SmartInitializingSingleton {

    private final SigningKeys keys;

    SigningKeyStartup(SigningKeys keys) {
        this.keys = keys;
    }

    @Override
    public void afterSingletonsInstantiated() {
        keys.activateConfiguredKey();
    }
}
