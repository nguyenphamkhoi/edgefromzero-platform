package com.edgefromzero.identity.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/** IDN-11 against PostgreSQL (skipped without Docker): columns, the unique handle, the event, the avatar file. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ProfileIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    private UUID account(String handle) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, trust_level) VALUES (?, ?, ?, 'test', 'test', 0, ?, ?, 'Test',"
                        + " 'ACTIVE', 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, 'MEMBER', ?)", id, now);
        return id;
    }

    private String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private String auth(UUID id) {
        return "Bearer " + new TestTokens(issuer).of(id, true, false, Role.MEMBER);
    }

    private int events(UUID id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.changed'"
                        + " AND payload->>'userId' = ?",
                Integer.class,
                id.toString());
    }

    @Test
    void patchMe_storesColumnsAndWritesOneEvent() throws Exception {
        var id = account("pf" + suffix());

        mvc.perform(patch("/api/v1/me")
                        .header("Authorization", auth(id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"bio\":\"Hello\",\"timeZone\":\"Europe/Berlin\",\"handle\":\"nh" + suffix() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value("Hello"));

        assertThat(jdbc.queryForObject("SELECT bio FROM identity.users WHERE id = ?", String.class, id))
                .isEqualTo("Hello");
        assertThat(jdbc.queryForObject(
                        "SELECT handle_changed_at FROM identity.users WHERE id = ?", Timestamp.class, id))
                .isNotNull();
        assertThat(events(id)).isEqualTo(1);
    }

    @Test
    void patchMe_handleOfAnotherAccount_isConflictAndWritesNoEvent() throws Exception {
        var taken = "tk" + suffix();
        account(taken);
        var id = account("pf" + suffix());

        mvc.perform(patch("/api/v1/me")
                        .header("Authorization", auth(id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"handle\":\"" + taken + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDLE_TAKEN"));

        assertThat(events(id)).isZero();
    }

    @Test
    void avatar_uploadThenReplaceThenDelete_keepsOneFileAndWritesEvents() throws Exception {
        var id = account("av" + suffix());
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(500, 300, BufferedImage.TYPE_INT_RGB), "png", out);
        var file = new MockMultipartFile("file", "a.png", "image/png", out.toByteArray());

        for (int i = 0; i < 2; i++) {
            mvc.perform(multipart("/api/v1/me/avatar")
                            .file(file)
                            .with(request -> {
                                request.setMethod("PUT");
                                return request;
                            })
                            .header("Authorization", auth(id)))
                    .andExpect(status().isOk());
        }
        var key = jdbc.queryForObject("SELECT avatar_key FROM identity.users WHERE id = ?", String.class, id);
        assertThat(key).startsWith("public/identity/avatars/");

        mvc.perform(delete("/api/v1/me/avatar").header("Authorization", auth(id)))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT avatar_key FROM identity.users WHERE id = ?", String.class, id))
                .isNull();
        assertThat(events(id)).isEqualTo(3);
    }

    @Test
    void publicMember_deletedAccount_isNotFound() throws Exception {
        var handle = "dl" + suffix();
        var id = account(handle);
        mvc.perform(get("/api/v1/public/members/" + handle)).andExpect(status().isOk());

        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", id);

        mvc.perform(get("/api/v1/public/members/" + handle)).andExpect(status().isNotFound());
    }
}
