package com.edgefromzero.identity.oauth.api;

import com.edgefromzero.identity.oauth.infrastructure.FakeProvider;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The local OAuth 2.0 provider of ADR 0007 (authorization code with PKCE): an HTML page of test identities, the token
 * endpoint and the user-info endpoint. Present only with {@code OAUTH_FAKE_ENABLED=true} (otherwise these paths are a
 * plain 404), and the application refuses to start with it on a public URL.
 */
@RestController
@RequestMapping("/api/v1/auth/oauth/fake")
@ConditionalOnProperty(name = "platform.oauth.fake.enabled", havingValue = "true")
class FakeProviderController {

    private final FakeProvider provider;

    FakeProviderController(FakeProvider provider) {
        this.provider = provider;
    }

    @GetMapping(path = "/authorize", produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> authorizePage(
            @RequestParam(name = "client_id", required = false) String clientId,
            @RequestParam(name = "redirect_uri", required = false) String redirectUri,
            @RequestParam(required = false) String state,
            @RequestParam(name = "code_challenge", required = false) String codeChallenge) {
        if (!validClient(clientId, redirectUri)) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body("Unknown client or redirect URI.");
        }
        var page = new StringBuilder("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">")
                .append("<title>Fake provider</title></head><body><h1>Fake OAuth provider</h1>")
                .append("<p>Local development only. Pick a test identity.</p>");
        for (var identity : FakeProvider.IDENTITIES) {
            page.append("<form method=\"post\" action=\"/api/v1/auth/oauth/fake/authorize\">")
                    .append(hidden("client_id", clientId))
                    .append(hidden("redirect_uri", redirectUri))
                    .append(hidden("state", state))
                    .append(hidden("code_challenge", codeChallenge))
                    .append(hidden("identity", identity.key()))
                    .append("<button type=\"submit\">Continue as ")
                    .append(HtmlUtils.htmlEscape(identity.email()))
                    .append(identity.emailVerified() ? " (email verified)" : " (email not verified)")
                    .append("</button></form>");
        }
        page.append("</body></html>");
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.TEXT_HTML)
                .body(page.toString());
    }

    @PostMapping(path = "/authorize", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    ResponseEntity<Void> authorize(
            @RequestParam(name = "client_id", required = false) String clientId,
            @RequestParam(name = "redirect_uri", required = false) String redirectUri,
            @RequestParam(required = false) String state,
            @RequestParam(name = "code_challenge", required = false) String codeChallenge,
            @RequestParam(required = false) String identity) {
        var chosen = provider.identity(identity);
        if (!validClient(clientId, redirectUri) || chosen.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        var code = provider.issueCode(
                chosen.get(), codeChallenge == null || codeChallenge.isBlank() ? null : codeChallenge, redirectUri);
        var target = UriComponentsBuilder.fromUriString(redirectUri)
                .queryParam("code", code)
                .queryParam("state", state)
                .build()
                .toUri();
        return ResponseEntity.status(HttpStatus.FOUND).location(target).build();
    }

    @PostMapping(
            path = "/token",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, Object>> token(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(name = "grant_type", required = false) String grantType,
            @RequestParam(required = false) String code,
            @RequestParam(name = "redirect_uri", required = false) String redirectUri,
            @RequestParam(name = "code_verifier", required = false) String codeVerifier,
            @RequestParam(name = "client_id", required = false) String clientId,
            @RequestParam(name = "client_secret", required = false) String clientSecret) {
        if (!clientAuthenticated(authorization, clientId, clientSecret)) {
            return error(HttpStatus.UNAUTHORIZED, "invalid_client");
        }
        if (!"authorization_code".equals(grantType)) {
            return error(HttpStatus.BAD_REQUEST, "unsupported_grant_type");
        }
        return provider.redeem(code, codeVerifier, redirectUri)
                .<ResponseEntity<Map<String, Object>>>map(token -> {
                    var body = new LinkedHashMap<String, Object>();
                    body.put("access_token", token);
                    body.put("token_type", "Bearer");
                    body.put("expires_in", provider.tokenLifetimeSeconds());
                    body.put("scope", "profile email");
                    return ResponseEntity.ok()
                            .header(HttpHeaders.CACHE_CONTROL, "no-store")
                            .body(body);
                })
                .orElseGet(() -> error(HttpStatus.BAD_REQUEST, "invalid_grant"));
    }

    @RequestMapping(
            path = "/userinfo",
            method = {RequestMethod.GET, RequestMethod.POST},
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, Object>> userinfo(
            @RequestParam(name = "access_token", required = false) String accessToken) {
        return provider.identityOfToken(accessToken)
                .<ResponseEntity<Map<String, Object>>>map(identity -> {
                    var body = new LinkedHashMap<String, Object>();
                    body.put("sub", identity.subject());
                    body.put("email", identity.email());
                    body.put("email_verified", identity.emailVerified());
                    body.put("name", identity.name());
                    return ResponseEntity.ok(body);
                })
                .orElseGet(() -> error(HttpStatus.UNAUTHORIZED, "invalid_token"));
    }

    private boolean validClient(String clientId, String redirectUri) {
        return provider.clientId().equals(clientId) && provider.redirectUri().equals(redirectUri);
    }

    /** HTTP Basic (what the OAuth2 client sends) or the same two values in the form. */
    private boolean clientAuthenticated(String authorization, String clientId, String clientSecret) {
        var id = clientId;
        var secret = clientSecret;
        if (authorization != null && authorization.startsWith("Basic ")) {
            try {
                var decoded =
                        new String(Base64.getDecoder().decode(authorization.substring(6)), StandardCharsets.UTF_8);
                var colon = decoded.indexOf(':');
                if (colon > 0) {
                    id = java.net.URLDecoder.decode(decoded.substring(0, colon), StandardCharsets.UTF_8);
                    secret = java.net.URLDecoder.decode(decoded.substring(colon + 1), StandardCharsets.UTF_8);
                }
            } catch (IllegalArgumentException malformed) {
                return false;
            }
        }
        return provider.clientId().equals(id) && provider.clientSecret().equals(secret);
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String code) {
        return ResponseEntity.status(status).body(Map.of("error", code));
    }

    private static String hidden(String name, String value) {
        return "<input type=\"hidden\" name=\"" + name + "\" value=\""
                + HtmlUtils.htmlEscape(value == null ? "" : value) + "\">";
    }
}
