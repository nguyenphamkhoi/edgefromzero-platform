package com.edgefromzero.identity.oauth.api;

import com.edgefromzero.identity.oauth.application.OAuthProviders;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** IDN-08: which provider buttons the login and register pages show (the configured providers only). */
@RestController
@RequestMapping("/api/v1/public/auth/providers")
class OAuthProvidersController {

    private final OAuthProviders providers;

    OAuthProvidersController(OAuthProviders providers) {
        this.providers = providers;
    }

    @GetMapping
    List<ProviderResponse> providers() {
        return providers.configured().stream()
                .map(provider -> new ProviderResponse(provider.id(), provider.displayName()))
                .toList();
    }
}
