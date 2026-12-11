package com.edgefromzero.identity.oauth.infrastructure;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * GitHub's {@code /user} answer may hold a public address nobody verified, so the address is read from
 * {@code /user/emails} (primary and verified only) and replaces whatever {@code /user} said.
 */
final class GithubUserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    static final String EMAILS_URL = "https://api.github.com/user/emails";

    private final DefaultOAuth2UserService delegate = new DefaultOAuth2UserService();
    private final RestClient http = RestClient.create();

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        var user = delegate.loadUser(request);
        var attributes = new HashMap<>(user.getAttributes());
        attributes.remove("email");
        attributes.put("email_verified", false);
        try {
            List<Map<String, Object>> emails = http.get()
                    .uri(EMAILS_URL)
                    .header(
                            HttpHeaders.AUTHORIZATION,
                            "Bearer " + request.getAccessToken().getTokenValue())
                    .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            GithubEmails.primaryVerified(emails).ifPresent(email -> {
                attributes.put("email", email);
                attributes.put("email_verified", true);
            });
        } catch (RestClientException failed) {
            throw new OAuth2AuthenticationException(new OAuth2Error("github_emails_unavailable"), failed);
        }
        var nameAttribute = request.getClientRegistration()
                .getProviderDetails()
                .getUserInfoEndpoint()
                .getUserNameAttributeName();
        return new DefaultOAuth2User(user.getAuthorities(), attributes, nameAttribute);
    }
}
