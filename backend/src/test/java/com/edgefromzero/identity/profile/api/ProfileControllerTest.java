package com.edgefromzero.identity.profile.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.profile.FakeProfileStore;
import com.edgefromzero.identity.profile.application.ManageProfile;
import com.edgefromzero.identity.profile.application.PublicProfiles;
import com.edgefromzero.identity.sanction.FakeSanctionStore;
import com.edgefromzero.identity.sanction.application.ViewSanctions;
import com.edgefromzero.identity.sanction.domain.SanctionKind;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.time.Instant;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * IDN-11 web layer with the real resource-server chain and real tokens, the real application services over an in-memory
 * store and a temporary-directory file storage; the outbox is a mocked boundary.
 */
@WebMvcTest(controllers = {ProfileController.class, PublicMemberController.class})
@Import({
    SecurityConfig.class,
    TokenConfig.class,
    TestKeys.class,
    WebSliceSecurityTestConfig.RateLimitBeans.class,
    com.edgefromzero.common.web.RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    ProfileController.class,
    PublicMemberController.class,
    ManageProfile.class,
    PublicProfiles.class,
    ViewSanctions.class,
    ImageProcessor.class,
    ProfileControllerTest.Beans.class
})
@TestPropertySource(properties = "platform.public-url=https://beta.example.test")
class ProfileControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private FakeProfileStore store;

    @Autowired
    private FakeSanctionStore sanctionStore;

    @MockitoBean
    private OutboxPublisher outbox;

    private TestTokens tokens;
    private UUID bob;
    private UUID alice;

    @BeforeEach
    void setUp() {
        store.clear();
        sanctionStore.clear();
        tokens = new TestTokens(issuer);
        bob = store.add("bob", Instant.parse("2026-01-01T00:00:00Z"), null, "MEMBER");
        alice = store.add("alice", Instant.parse("2026-01-02T00:00:00Z"), null, "MEMBER");
    }

    private String auth(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder request, String token, String body) {
        return request.header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static byte[] png() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    @Test
    void getMe_authenticated_returnsOwnProfile() throws Exception {
        mvc.perform(get("/api/v1/me").header("Authorization", auth(bob)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bob.toString()))
                .andExpect(jsonPath("$.email").value("bob@example.com"))
                .andExpect(jsonPath("$.handle").value("bob"))
                .andExpect(jsonPath("$.timeZone").value("UTC"))
                .andExpect(jsonPath("$.roles[0]").value("MEMBER"));
    }

    @Test
    void getMe_withoutToken_isUnauthenticated() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void getMe_accountOfTheTokenIsGone_isNotFound() throws Exception {
        store.markDeleted(bob);

        mvc.perform(get("/api/v1/me").header("Authorization", auth(bob)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void patchMe_changesOnlyTheTokensOwnAccount() throws Exception {
        mvc.perform(json(patch("/api/v1/me"), auth(bob), "{\"displayName\":\"Robert\",\"bio\":\"hello\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Robert"))
                .andExpect(jsonPath("$.bio").value("hello"));

        org.assertj.core.api.Assertions.assertThat(store.row(alice).displayName())
                .isEqualTo("Name of alice");
    }

    @Test
    void patchMe_invalidValues_areValidationFailed() throws Exception {
        mvc.perform(json(patch("/api/v1/me"), auth(bob), "{\"bio\":\"" + "a".repeat(301) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(json(patch("/api/v1/me"), auth(bob), "{\"displayName\":\"" + "a".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void patchMe_handleRules_giveInvalidReservedTaken() throws Exception {
        mvc.perform(json(patch("/api/v1/me"), auth(bob), "{\"handle\":\"No Good\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HANDLE_INVALID"));
        mvc.perform(json(patch("/api/v1/me"), auth(bob), "{\"handle\":\"admin\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HANDLE_RESERVED"));
        mvc.perform(json(patch("/api/v1/me"), auth(bob), "{\"handle\":\"alice\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDLE_TAKEN"));
    }

    @Test
    void patchMe_secondHandleChangeRightAway_isTooSoon() throws Exception {
        mvc.perform(json(patch("/api/v1/me"), auth(bob), "{\"handle\":\"bobby\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handleChangeableAt").isNotEmpty());
        mvc.perform(json(patch("/api/v1/me"), auth(bob), "{\"handle\":\"bobby2\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDLE_CHANGE_TOO_SOON"));
    }

    @Test
    void patchMe_withoutToken_isUnauthenticated() throws Exception {
        mvc.perform(patch("/api/v1/me").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void putAvatar_png_isStoredAndShownInGetMe() throws Exception {
        var file = new MockMultipartFile("file", "a.png", "image/png", png());

        mvc.perform(multipart("/api/v1/me/avatar")
                        .file(file)
                        .with(request -> {
                            request.setMethod("PUT");
                            return request;
                        })
                        .header("Authorization", auth(bob)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(org.hamcrest.Matchers.startsWith("/media/identity/avatars/")));
        mvc.perform(get("/api/v1/me").header("Authorization", auth(bob)))
                .andExpect(jsonPath("$.avatarUrl").isNotEmpty());
    }

    @Test
    void putAvatar_notAnImage_isImageInvalid() throws Exception {
        var file = new MockMultipartFile("file", "a.png", "image/png", "text".getBytes());

        mvc.perform(multipart("/api/v1/me/avatar")
                        .file(file)
                        .with(request -> {
                            request.setMethod("PUT");
                            return request;
                        })
                        .header("Authorization", auth(bob)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_INVALID"));
    }

    @Test
    void putAvatar_withoutToken_isUnauthenticated() throws Exception {
        var file = new MockMultipartFile("file", "a.png", "image/png", png());

        mvc.perform(multipart("/api/v1/me/avatar").file(file).with(request -> {
                    request.setMethod("PUT");
                    return request;
                }))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteAvatar_withoutAvatar_is204() throws Exception {
        mvc.perform(delete("/api/v1/me/avatar").header("Authorization", auth(bob)))
                .andExpect(status().isNoContent());
    }

    @Test
    void publicMember_found_showsOnlyPublicFields() throws Exception {
        mvc.perform(get("/api/v1/public/members/bob"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.handle").value("bob"))
                .andExpect(jsonPath("$.displayName").value("Name of bob"))
                .andExpect(jsonPath("$.joinedAt").value("2026-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.roles[0]").value("MEMBER"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.status").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("@"))));
    }

    private void banBob() {
        var issuer = sanctionStore.add("root");
        var target = sanctionStore.add("bob");
        sanctionStore.seed(
                target,
                SanctionKind.BAN,
                "Spam in the forum",
                Instant.parse("2099-01-01T00:00:00Z"),
                issuer,
                Instant.parse("2026-12-01T00:00:00Z"));
    }

    @Test
    void publicMember_staffWithSanctionView_seesTheActiveSanctions() throws Exception {
        banBob();
        var token = "Bearer " + tokens.of(alice, true, true, Role.MEMBER, Role.MODERATOR);

        mvc.perform(get("/api/v1/public/members/bob").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sanctions.length()").value(1))
                .andExpect(jsonPath("$.sanctions[0].kind").value("BAN"))
                .andExpect(jsonPath("$.sanctions[0].reason").value("Spam in the forum"))
                .andExpect(jsonPath("$.sanctions[0].issuedBy").value("root"))
                .andExpect(jsonPath("$.sanctions[0].until").value("2099-01-01T00:00:00Z"));
    }

    @Test
    void publicMember_staffWithoutSanctionsOnTheAccount_getsAnEmptyList() throws Exception {
        var token = "Bearer " + tokens.of(alice, true, true, Role.MEMBER, Role.MODERATOR);

        mvc.perform(get("/api/v1/public/members/bob").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sanctions.length()").value(0));
    }

    @Test
    void publicMember_guestMemberAndStaffWithoutMfa_neverSeeSanctionsOrReasons() throws Exception {
        banBob();
        var staffWithoutMfa = "Bearer " + tokens.of(alice, true, false, Role.MEMBER, Role.MODERATOR);

        for (var token : new String[] {null, auth(alice), staffWithoutMfa}) {
            var request = get("/api/v1/public/members/bob");
            if (token != null) {
                request.header("Authorization", token);
            }
            mvc.perform(request)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sanctions").doesNotExist())
                    .andExpect(
                            content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Spam"))));
        }
    }

    @Test
    void publicMember_unknownOrDeleted_isNotFound() throws Exception {
        store.markDeleted(alice);

        mvc.perform(get("/api/v1/public/members/alice")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/public/members/nobody"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}

    static class Beans {

        @Bean
        FakeProfileStore fakeProfileStore() {
            return new FakeProfileStore();
        }

        @Bean
        FakeSanctionStore fakeSanctionStore() {
            return new FakeSanctionStore();
        }

        @Bean
        LocalDiskFileStorage fileStorage() throws Exception {
            return new LocalDiskFileStorage(Files.createTempDirectory("profile-test"));
        }
    }
}
