package com.edgefromzero.content.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.facade.ContentDataExporter;
import com.edgefromzero.content.post.application.PostImageExport;
import com.edgefromzero.content.post.infrastructure.ImageSweepJob;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.SiteSettingRows;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * CMS-07 against PostgreSQL (skipped without Docker): the upload with its five cases, the clean JPEG, the quota, the
 * cover picker's list, the body and Cover rules, the alt check at submit, approve and a Published edit, the sweep and the
 * data export.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PostImagesIT extends PostgresTestBase {

    private static final String IMAGES = "/api/v1/posts/images";
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private FileStorage storage;

    @Autowired
    private CachedSiteSettings siteSettingsCache;

    @Autowired
    private ImageSweepJob sweepJob;

    @Autowired
    private ContentDataExporter exporter;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID admin;
    private UUID moderator;
    private String tag;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER, Role.AUTHOR);
        bob = account("bob", Role.MEMBER, Role.AUTHOR);
        admin = account("adm", Role.MEMBER, Role.ADMIN);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
    }

    @AfterEach
    void tearDown() {
        new SiteSettingRows(jdbc, siteSettingsCache).clear();
    }

    // --- POST /api/v1/posts/images

    @Test
    void uploadPostImage_png_isCreatedStoredAndRowWritten() throws Exception {
        var answer = upload(ada(), "a.png", png(64, 48), "A chart")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.width").value(64))
                .andExpect(jsonPath("$.height").value(48))
                .andExpect(jsonPath("$.alt").value("A chart"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        var json = mapper.readTree(answer);
        var key = json.get("key").asText();
        assertThat(key).matches("public/content/\\d{4}/[0-9a-f-]+\\.png");
        assertThat(json.get("url").asText()).isEqualTo("/media/" + key.substring("public/".length()));
        assertThat(storage.size(new StorageKey(key)))
                .isEqualTo(json.get("bytes").asLong());
        assertThat(jdbc.queryForObject(
                        "SELECT created_by FROM content.post_images WHERE file_key = ? AND post_id IS NULL",
                        String.class,
                        key))
                .isEqualTo(ada.toString());
    }

    @Test
    void uploadPostImage_jpegWithGpsExif_comesOutClean() throws Exception {
        var answer = upload(ada(), "photo.jpg", insertAfterSoi(jpeg(40, 30), app1Exif()), null)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        var key = new StorageKey(mapper.readTree(answer).get("key").asText());
        assertThat(key.value()).endsWith(".jpg");
        try (var stored = storage.open(key)) {
            assertThat(new String(stored.readAllBytes(), StandardCharsets.ISO_8859_1))
                    .doesNotContain("Exif", "GPS");
        }
    }

    @Test
    void uploadPostImage_gifOrRenamedText_isImageInvalid() throws Exception {
        upload(ada(), "a.gif", "GIF89a......".getBytes(StandardCharsets.ISO_8859_1), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_INVALID"));
        upload(ada(), "a.png", "not an image".getBytes(StandardCharsets.UTF_8), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_INVALID"));
        assertThat(rowsBy(ada)).isZero();
    }

    @Test
    void uploadPostImage_over10Mb_isImageTooLarge() throws Exception {
        var big = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy(png(2, 2), 0, big, 0, 8);

        upload(ada(), "big.png", big, null)
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("IMAGE_TOO_LARGE"));
        assertThat(rowsBy(ada)).isZero();
    }

    @Test
    void uploadPostImage_overTheQuota_isQuotaExceeded_andNothingIsStored() throws Exception {
        new SiteSettingRows(jdbc, siteSettingsCache).set("quota.contentImageMb", "1");
        insertImage("public/content/2026/full-" + tag + ".png", ada, 1024L * 1024 - 10, Instant.now());

        upload(ada(), "a.png", png(64, 48), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));
        assertThat(rowsBy(ada)).isEqualTo(1);
        upload(bob(), "a.png", png(64, 48), null).andExpect(status().isCreated());
    }

    @Test
    void uploadPostImage_altTooLong_isValidationFailed() throws Exception {
        upload(ada(), "a.png", png(4, 4), "a".repeat(201))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void uploadPostImage_moderatorOrAuthorWithoutMfa_isForbidden() throws Exception {
        upload("Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR), "a.png", png(4, 4), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        upload("Bearer " + tokens.of(ada, true, false, Role.MEMBER, Role.AUTHOR), "a.png", png(4, 4), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        upload(null, "a.png", png(4, 4), null).andExpect(status().isUnauthorized());
        assertThat(rowsBy(ada)).isZero();
    }

    // --- GET /api/v1/posts/images

    @Test
    void listRecentPostImages_ownAndThePosts_anotherAuthorsPostIsNotFound() throws Exception {
        var mine = uploadKey(ada());
        var postId = draft(ada(), "<p>x</p>");

        send(get(IMAGES).param("postId", postId.toString()), ada(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value(mine));
        send(get(IMAGES).param("postId", postId.toString()), bob(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(get(IMAGES).param("size", "101"), ada(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(IMAGES), "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR), null)
                .andExpect(status().isForbidden());
    }

    // --- the body and Cover rules on save

    @Test
    void savePost_bodyAndCoverImages_areAttached_otherImagesAreRefused() throws Exception {
        var inBody = uploadKey(ada());
        var cover = uploadKey(ada());
        var html = "<p>x</p><img src=\"" + url(inBody) + "\" alt=\"Chart\">";

        send(
                        post("/api/v1/posts"),
                        ada(),
                        body("Other " + tag, "<p>x</p><img src=\"/media/forum/2026/a.png\" alt=\"a\">"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post("/api/v1/posts"), ada(), body("Away " + tag, "<img src=\"https://example.com/a.png\" alt=\"a\">"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(
                        post("/api/v1/posts"),
                        ada(),
                        body("Cover " + tag, "<p>x</p>")
                                .put("coverKey", "public/content/2026/missing-" + tag + ".png")
                                .put("coverAlt", "Alt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        var created = send(
                        post("/api/v1/posts"),
                        ada(),
                        body("Pictures " + tag, html).put("coverKey", cover).put("coverAlt", "Cover"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.coverKey").value(cover))
                .andReturn()
                .getResponse()
                .getContentAsString();

        var postId = mapper.readTree(created).get("id").asText();
        assertThat(postIdOf(inBody)).isEqualTo(postId);
        assertThat(postIdOf(cover)).isEqualTo(postId);
    }

    // --- the alt check

    @Test
    void submitPost_imageWithoutAlt_isAltMissing_draftKeepsIt() throws Exception {
        var key = uploadKey(ada());
        var id = draft(ada(), "<p>x</p><img src=\"" + url(key) + "\">");

        send(post("/api/v1/posts/" + id + "/submit"), ada(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_IMAGE_ALT_MISSING"));
        assertThat(statusOf(id)).isEqualTo("DRAFT");
    }

    @Test
    void approvePost_imageWithoutAlt_isAltMissing() throws Exception {
        var key = uploadKey(ada());
        var id = draft(ada(), "<p>x</p><img src=\"" + url(key) + "\" alt=\"Chart\">");
        send(post("/api/v1/posts/" + id + "/submit"), ada(), null).andExpect(status().isOk());
        jdbc.update(
                "UPDATE content.posts SET body_html = ? WHERE id = ?", "<p>x</p><img src=\"" + url(key) + "\">", id);

        send(post("/api/v1/posts/" + id + "/approve"), admin(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_IMAGE_ALT_MISSING"));
        assertThat(statusOf(id)).isEqualTo("IN_REVIEW");
    }

    @Test
    void editPost_publishedWithImageWithoutAlt_isAltMissing() throws Exception {
        var key = uploadKey(ada());
        var id = draft(ada(), "<p>x</p>");
        send(post("/api/v1/posts/" + id + "/submit"), ada(), null).andExpect(status().isOk());
        send(post("/api/v1/posts/" + id + "/approve"), admin(), null).andExpect(status().isOk());
        var version = jdbc.queryForObject("SELECT version FROM content.posts WHERE id = ?", Long.class, id);

        send(
                        put("/api/v1/posts/" + id),
                        ada(),
                        body("Draft " + tag, "<p>x</p><img src=\"" + url(key) + "\" alt=\"\">")
                                .put("version", version))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_IMAGE_ALT_MISSING"));
        assertThat(statusOf(id)).isEqualTo("PUBLISHED");
    }

    // --- content.image-sweep

    @Test
    void imageSweep_removesOldOrphansOnly_andASecondRunChangesNothing() throws Exception {
        var old = Instant.now().minus(Duration.ofDays(8));
        var orphan = storedImage("orphan", old);
        var recent = storedImage("recent", Instant.now().minus(Duration.ofDays(6)));
        var inBody = storedImage("body", old);
        var asCover = storedImage("cover", old);
        var inRevision = storedImage("revision", old);
        insertPost("<p><img src=\"" + url(inBody) + "\" alt=\"a\"></p>", asCover);
        var restorable = insertPost("<p>now without it</p>", null);
        jdbc.update(
                "INSERT INTO content.post_revisions (id, created_at, updated_at, created_by, updated_by, post_id,"
                        + " number, title, excerpt, body_html, reason) VALUES (?, ?, ?, 'it', 'it', ?, 1, 'T', ?, ?,"
                        + " 'SUBMIT')",
                UUID.randomUUID(),
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()),
                restorable,
                EXCERPT,
                "<p><img src=\"" + url(inRevision) + "\" alt=\"a\"></p>");

        sweepJob.sweepOrphanImages();

        assertThat(rowExists(orphan)).isFalse();
        assertThat(storage.exists(new StorageKey(orphan))).isFalse();
        for (var kept : List.of(recent, inBody, asCover, inRevision)) {
            assertThat(rowExists(kept)).as(kept).isTrue();
            assertThat(storage.exists(new StorageKey(kept))).as(kept).isTrue();
        }

        sweepJob.sweepOrphanImages();

        for (var kept : List.of(recent, inBody, asCover, inRevision)) {
            assertThat(rowExists(kept)).as(kept).isTrue();
        }
    }

    // --- data export

    @Test
    void export_listsTheMembersUploadedImages() throws Exception {
        var key = uploadKey(ada());

        var data = (Map<?, ?>) exporter.export(ada).data();

        assertThat((List<?>) data.get("images"))
                .singleElement()
                .isInstanceOfSatisfying(
                        PostImageExport.ExportedImage.class,
                        image -> assertThat(image.key()).isEqualTo(key));
    }

    // --- helpers

    private UUID account(String prefix, Role... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var handle = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " ?, 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + prefix,
                now);
        for (var role : roles) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        return id;
    }

    private String ada() {
        return "Bearer " + tokens.of(ada, true, true, Role.MEMBER, Role.AUTHOR);
    }

    private String bob() {
        return "Bearer " + tokens.of(bob, true, true, Role.MEMBER, Role.AUTHOR);
    }

    private String admin() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private ResultActions upload(String token, String name, byte[] bytes, String alt) throws Exception {
        var request = multipart(IMAGES).file(new MockMultipartFile("file", name, "image/png", bytes));
        if (alt != null) {
            request.param("alt", alt);
        }
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    private String uploadKey(String token) throws Exception {
        var answer = upload(token, "a.png", png(8, 8), null)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return mapper.readTree(answer).get("key").asText();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, JsonNode body) throws Exception {
        request.header("Authorization", token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private ObjectNode body(String title, String html) {
        var body = mapper.createObjectNode()
                .put("title", title)
                .put("excerpt", EXCERPT)
                .put("kind", "article")
                .put("bodyHtml", html);
        body.putArray("topics").add("Risk");
        return body;
    }

    private UUID draft(String token, String html) throws Exception {
        var answer = send(post("/api/v1/posts"), token, body("Draft " + tag, html))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(mapper.readTree(answer).get("id").asText());
    }

    private UUID insertPost(String html, String coverKey) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, slug, title, excerpt,"
                        + " kind, body_html, body_text, cover_key, cover_alt, author_id) VALUES (?, ?, ?, 'it', 'it', ?,"
                        + " 'T', ?, 'article', ?, 'x', ?, ?, ?)",
                id,
                now,
                now,
                "sweep-" + UUID.randomUUID(),
                EXCERPT,
                html,
                coverKey,
                coverKey == null ? null : "Cover",
                ada);
        return id;
    }

    private void insertImage(String key, UUID by, long bytes, Instant at) {
        jdbc.update(
                "INSERT INTO content.post_images (id, created_at, updated_at, created_by, updated_by, file_key, width,"
                        + " height, bytes) VALUES (?, ?, ?, ?, ?, ?, 1, 1, ?)",
                UUID.randomUUID(),
                Timestamp.from(at),
                Timestamp.from(at),
                by.toString(),
                by.toString(),
                key,
                bytes);
    }

    /** A row and its file, created at {@code at}. */
    private String storedImage(String name, Instant at) {
        var key = "public/content/2026/" + name + "-" + tag + ".png";
        storage.put(new StorageKey(key), new ByteArrayInputStream(new byte[] {1, 2, 3}), 3);
        insertImage(key, bob, 3, at);
        return key;
    }

    private static String url(String key) {
        return "/media/" + key.substring("public/".length());
    }

    private boolean rowExists(String key) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM content.post_images WHERE file_key = ?)", Boolean.class, key));
    }

    private String postIdOf(String key) {
        return jdbc.queryForObject(
                "SELECT post_id::text FROM content.post_images WHERE file_key = ?", String.class, key);
    }

    private long rowsBy(UUID uploader) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM content.post_images WHERE created_by = ?", Long.class, uploader.toString());
        return count == null ? 0 : count;
    }

    private String statusOf(UUID id) {
        return jdbc.queryForObject("SELECT status FROM content.posts WHERE id = ?", String.class, id);
    }

    private static byte[] png(int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private static byte[] jpeg(int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        return out.toByteArray();
    }

    private static byte[] app1Exif() {
        var payload = "Exif\0\0GPSLatitude 10.7769 GPSLongitude 106.7009".getBytes(StandardCharsets.ISO_8859_1);
        var segment = ByteBuffer.allocate(4 + payload.length);
        segment.put((byte) 0xFF)
                .put((byte) 0xE1)
                .putShort((short) (payload.length + 2))
                .put(payload);
        return segment.array();
    }

    private static byte[] insertAfterSoi(byte[] jpeg, byte[] segment) {
        var out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.writeBytes(segment);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }
}
