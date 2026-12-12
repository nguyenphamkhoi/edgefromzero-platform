package com.edgefromzero.forum.antispam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.forum.antispam.application.ForumImageStore;
import com.edgefromzero.forum.antispam.infrastructure.BanPendingPostsSubscriber;
import com.edgefromzero.forum.facade.ForumDataExporter;
import com.edgefromzero.forum.facade.ForumSitemap;
import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.forum.facade.ThreadSearch;
import com.edgefromzero.forum.facade.ThreadSearchRequest;
import com.edgefromzero.forum.thread.infrastructure.ForumAccountDeletion;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.SiteSettingRows;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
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
 * FRM-14 slice A against PostgreSQL (skipped without Docker): the daily limits, the link, image and video limits, the
 * honeypot, a trust-level-0 post with a link waiting in the Moderation queue until a Moderator approves or rejects it,
 * the events and audit entries of an approval (with the Mention, Auto-watch and Read position steps deferred to it), the
 * ban subscriber, the Forum image upload with its refusals, the images in the data export and the account deletion, and
 * pending posts kept out of the newer public reads (Tags, search, sitemap, Open Graph, top sort, Read counts, history).
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class AntiSpamIT extends PostgresTestBase {

    private static final String THREADS = "/api/v1/forum/threads";
    private static final String PUBLIC = "/api/v1/public/forum/threads";
    private static final String QUEUE = "/api/v1/admin/moderation/queue";
    private static final String PENDING = "/api/v1/admin/moderation/pending";
    private static final String IMAGES = "/api/v1/forum/images";
    private static final String LINK = "<p>See <a href=\"https://example.com/x\">this</a></p>";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private Clock clock;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private CachedSiteSettings cache;

    @Autowired
    private FileStorage storage;

    @Autowired
    private ForumDataExporter exporter;

    @Autowired
    private ThreadSearch search;

    @Autowired
    private ForumSitemap sitemap;

    @Autowired
    private ThreadDirectory directory;

    private TestTokens tokens;
    private SiteSettingRows settings;
    private String tag;
    private UUID ada;
    private UUID ben;
    private UUID kim;
    private UUID moderator;
    private UUID category;
    private long thread;
    private UUID threadId;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        settings = new SiteSettingRows(jdbc, cache);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", 0);
        ben = account("ben", 1);
        kim = account("kim", 2);
        moderator = account("mod", 0, Role.MODERATOR);
        category = category("as-" + tag);
        thread = number(startThread(kim, "Where do you put your stop " + tag, "<p>A question</p>", null)
                .andExpect(status().isCreated()));
        threadId = threadId(thread);
    }

    @AfterEach
    void tearDown() {
        settings.clear();
    }

    // --- fixtures

    private UUID account(String prefix, int trustLevel, Role... staff) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var handle = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " ?, 'ACTIVE', ?, ?)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + prefix,
                now,
                trustLevel);
        var roles = new ArrayList<Role>(List.of(Role.MEMBER));
        roles.addAll(List.of(staff));
        for (var role : roles) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        return id;
    }

    private void mute(UUID user) {
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'MUTE', 'Seeded', ?, 'it')",
                UUID.randomUUID(),
                now,
                now,
                user,
                Timestamp.from(clock.instant().plus(Duration.ofDays(3))));
    }

    private UUID category(String slug) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 0,"
                        + " '#aabbcc', 'EVERYONE', false)",
                id,
                now,
                now,
                slug,
                "Cat " + slug);
        return id;
    }

    private String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private String moderatorToken() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private ResultActions startThread(UUID author, String title, String bodyHtml, String website) throws Exception {
        var body = mapper.createObjectNode()
                .put("categoryId", category.toString())
                .put("title", title)
                .put("bodyHtml", bodyHtml);
        if (website != null) {
            body.put("website", website);
        }
        return send(post(THREADS), member(author), body);
    }

    private ResultActions reply(UUID author, String bodyHtml, String website) throws Exception {
        var body = mapper.createObjectNode().put("bodyHtml", bodyHtml).put("captchaToken", "token-" + tag);
        if (website != null) {
            body.put("website", website);
        }
        return send(post(THREADS + "/" + thread + "/replies"), member(author), body);
    }

    private long number(ResultActions result) throws Exception {
        return read(result).get("number").asLong();
    }

    private UUID threadId(long number) {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, number);
    }

    private UUID replyId(int number) {
        return jdbc.queryForObject(
                "SELECT id FROM forum.replies WHERE thread_id = ? AND number = ?", UUID.class, threadId, number);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, JsonNode body) throws Exception {
        if (token != null) {
            request.header("Authorization", token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private List<JsonNode> outbox(String type, String key, String value) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = ? AND payload ->> ? = ?"
                        + " ORDER BY created_at, id",
                String.class,
                type,
                key,
                value);
        var found = new ArrayList<JsonNode>();
        for (var row : rows) {
            found.add(mapper.readTree(row));
        }
        return found;
    }

    private List<String> auditActions(UUID targetId) throws Exception {
        return outbox("forum.audit.recorded", "targetId", targetId.toString()).stream()
                .map(entry -> entry.get("action").asText())
                .toList();
    }

    private JsonNode queueItem(String type, UUID id) throws Exception {
        var page = read(send(get(QUEUE).param("size", "100").param("targetType", type), moderatorToken(), null)
                .andExpect(status().isOk()));
        for (var p = 0; ; p++) {
            for (var item : page.get("items")) {
                if (item.get("targetId").asText().equals(id.toString())) {
                    return item;
                }
            }
            if ((long) (p + 1) * 100 >= page.get("total").asLong()) {
                return null;
            }
            page = read(send(
                            get(QUEUE)
                                    .param("size", "100")
                                    .param("page", String.valueOf(p + 1))
                                    .param("targetType", type),
                            moderatorToken(),
                            null)
                    .andExpect(status().isOk()));
        }
    }

    private int replyCount() {
        return jdbc.queryForObject("SELECT reply_count FROM forum.threads WHERE id = ?", Integer.class, threadId);
    }

    private String handle(UUID user) {
        return jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, user);
    }

    private boolean watches(UUID user, UUID thread) {
        return jdbc.queryForObject(
                        "SELECT count(*) FROM forum.subscriptions WHERE user_id = ? AND target_type = 'THREAD' AND target_id = ?",
                        Integer.class,
                        user,
                        thread)
                > 0;
    }

    private Integer readPosition(UUID user, UUID thread) {
        return jdbc
                .query(
                        "SELECT last_read_number FROM forum.read_states WHERE user_id = ? AND thread_id = ?",
                        (rs, row) -> rs.getInt(1),
                        user,
                        thread)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private UUID tagRow(String slug) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.tags (id, created_at, updated_at, created_by, updated_by, slug, name)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                id,
                now,
                now,
                slug,
                "Tag " + slug);
        return id;
    }

    private ResultActions startTaggedThread(UUID author, String title, String bodyHtml, UUID tagId) throws Exception {
        var body = mapper.createObjectNode()
                .put("categoryId", category.toString())
                .put("title", title)
                .put("bodyHtml", bodyHtml);
        body.putArray("tagIds").add(tagId.toString());
        return send(post(THREADS), member(author), body);
    }

    private boolean inSitemap(long number) {
        String after = null;
        do {
            var page = sitemap.threads(after, 1000);
            for (var entry : page.entries()) {
                if (entry.path().startsWith("/forum/t/" + number + "/")) {
                    return true;
                }
            }
            after = page.next();
        } while (after != null);
        return false;
    }

    private static byte[] png() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private ResultActions upload(String token, byte[] bytes) throws Exception {
        var request = multipart(IMAGES).file(new MockMultipartFile("file", "a.png", "image/png", bytes));
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    private void imageRow(UUID user, long bytes, Duration ago) {
        var at = Timestamp.from(clock.instant().minus(ago));
        jdbc.update(
                "INSERT INTO forum.images (id, created_at, updated_at, created_by, updated_by, user_id, file_key, bytes,"
                        + " width, height) VALUES (?, ?, ?, 'it', 'it', ?, ?, ?, 1, 1)",
                UUID.randomUUID(),
                at,
                at,
                user,
                "public/forum/2026/" + UUID.randomUUID() + ".png",
                bytes);
    }

    // --- daily limits, media limits, honeypot

    @Test
    void startThread_levelZeroFourthOfTheDay_isRateLimitedWithRetryAfter_nothingStored() throws Exception {
        for (var i = 1; i <= 3; i++) {
            startThread(ada, "A thread number " + i + " " + tag, "<p>x</p>", null)
                    .andExpect(status().isCreated());
        }

        startThread(ada, "A thread number four " + tag, "<p>x</p>", null)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.threads WHERE author_id = ?", Integer.class, ada))
                .isEqualTo(3);
        var retryAfter = Long.parseLong(startThread(ada, "A thread number five " + tag, "<p>x</p>", null)
                .andReturn()
                .getResponse()
                .getHeader("Retry-After"));
        assertThat(retryAfter)
                .isBetween(
                        Duration.ofHours(24).toSeconds() - 120,
                        Duration.ofHours(24).toSeconds());
    }

    @Test
    void postReply_changedSetting_isFollowedByTheNextPost() throws Exception {
        reply(ada, "<p>first</p>", null).andExpect(status().isCreated());
        settings.set("forum.limits.level0.repliesPerDay", "1");

        reply(ada, "<p>second</p>", null).andExpect(status().isTooManyRequests());

        settings.set("forum.limits.level0.repliesPerDay", "5");
        reply(ada, "<p>second</p>", null).andExpect(status().isCreated());
    }

    @Test
    void create_overTheMediaLimits_isRefusedByLevel() throws Exception {
        var three = "<p><a href=\"https://a.example\">a</a> <a href=\"https://b.example\">b</a>"
                + " <a href=\"https://c.example\">c</a></p>";
        reply(ada, three, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINK_LIMIT_EXCEEDED"));
        startThread(
                        ben,
                        "A thread with a video " + tag,
                        "<p>Watch</p><div data-youtube-id=\"dQw4w9WgXcQ\"></div>",
                        null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VIDEO_NOT_ALLOWED"));
        reply(ada, "<p>x</p><img src=\"/media/forum/2026/0193b5a0-0000-7000-8000-000000000001.png\">", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGES_NOT_ALLOWED"));
        reply(kim, three + "<div data-youtube-id=\"dQw4w9WgXcQ\"></div>", null).andExpect(status().isCreated());
        var moderatorReply = mapper.createObjectNode().put("bodyHtml", three);
        send(post(THREADS + "/" + thread + "/replies"), moderatorToken(), moderatorReply)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pending").value(false));
    }

    @Test
    void create_honeypotFilled_answersSuccessAndStoresNothing() throws Exception {
        var threads = jdbc.queryForObject("SELECT count(*) FROM forum.threads WHERE author_id = ?", Long.class, ada);
        var outboxRows = jdbc.queryForObject("SELECT count(*) FROM forum.outbox_events", Long.class);

        startThread(ada, "Cheap signals here " + tag, "<p>buy</p>", "https://spam.example")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").isNumber())
                .andExpect(jsonPath("$.slug").value("cheap-signals-here-" + tag))
                .andExpect(jsonPath("$.pending").value(false));
        reply(ada, "<p>buy</p>", "https://spam.example")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").isNumber())
                .andExpect(jsonPath("$.bodyHtml").value("<p>buy</p>"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.threads WHERE author_id = ?", Long.class, ada))
                .isEqualTo(threads);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.replies WHERE author_id = ?", Long.class, ada))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.outbox_events", Long.class))
                .isEqualTo(outboxRows);
        for (var i = 0; i < 3; i++) {
            startThread(ada, "A real thread number " + i + " " + tag, "<p>x</p>", null)
                    .andExpect(status().isCreated());
        }
    }

    // --- pending posts: the author's view, the queue, approve and reject

    @Test
    void pendingReply_seenOnlyByItsAuthor_thenApproved_isVisibleCountedAndPublishedOnce() throws Exception {
        var replies = PUBLIC + "/" + thread + "/replies";
        var created = read(reply(ada, LINK, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pending").value(true)));
        var number = created.get("number").asInt();
        var id = replyId(number);

        assertThat(replyCount()).isZero();
        assertThat(outbox("forum.reply.created", "replyId", id.toString())).isEmpty();
        send(get(replies), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        send(get(replies), member(ben), null).andExpect(jsonPath("$.total").value(0));
        send(get(replies), member(ada), null)
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].pending").value(true));
        var item = queueItem("REPLY", id);
        assertThat(item).isNotNull();
        assertThat(item.get("kind").asText()).isEqualTo("PENDING_APPROVAL");
        assertThat(item.get("snippet").asText()).isEqualTo("See this");
        assertThat(item.get("authorHandle").asText()).startsWith("ada");
        assertThat(item.get("reportCount").asInt()).isZero();
        send(get(QUEUE + "/REPLY/" + id), moderatorToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.target.state").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.reports.length()").value(0));

        send(post(PENDING + "/REPLY/" + id + "/approve"), moderatorToken(), null)
                .andExpect(status().isNoContent());

        send(get(replies), null, null)
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].pending").value(false));
        assertThat(replyCount()).isEqualTo(1);
        var published = outbox("forum.reply.created", "replyId", id.toString());
        assertThat(published).hasSize(1);
        assertThat(published.getFirst().get("number").asInt()).isEqualTo(number);
        assertThat(published.getFirst().get("authorId").asText()).isEqualTo(ada.toString());
        assertThat(auditActions(id)).containsExactly("reply.approved");
        assertThat(queueItem("REPLY", id)).isNull();
        send(post(PENDING + "/REPLY/" + id + "/approve"), moderatorToken(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_PENDING"));
        assertThat(outbox("forum.reply.created", "replyId", id.toString())).hasSize(1);
    }

    @Test
    void pendingThread_seenOnlyByItsAuthor_thenApproved_isListed() throws Exception {
        var started = read(startThread(ada, "My first link thread " + tag, LINK, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pending").value(true)));
        var number = started.get("number").asLong();
        var id = threadId(number);

        send(get(PUBLIC + "/" + number), null, null).andExpect(status().isNotFound());
        send(get(PUBLIC + "/" + number), member(ben), null).andExpect(status().isNotFound());
        send(get(PUBLIC + "/" + number), moderatorToken(), null).andExpect(status().isNotFound());
        send(get(PUBLIC + "/" + number), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").value(true));
        send(get(PUBLIC + "/" + number + "/replies"), member(ada), null).andExpect(status().isOk());
        send(get(PUBLIC).param("category", "as-" + tag), null, null)
                .andExpect(jsonPath("$.total").value(1));
        assertThat(queueItem("THREAD", id).get("snippet").asText()).isEqualTo("My first link thread " + tag);
        send(
                        post(THREADS + "/" + number + "/replies"),
                        member(kim),
                        mapper.createObjectNode().put("bodyHtml", "<p>x</p>"))
                .andExpect(status().isNotFound());

        send(post(PENDING + "/THREAD/" + id + "/approve"), moderatorToken(), null)
                .andExpect(status().isNoContent());

        send(get(PUBLIC + "/" + number), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").value(false));
        send(get(PUBLIC).param("category", "as-" + tag), null, null)
                .andExpect(jsonPath("$.total").value(2));
        assertThat(auditActions(id)).containsExactly("thread.approved");
    }

    @Test
    void rejectPendingPost_softDeletes_secondCallConflicts() throws Exception {
        var number = read(reply(ada, LINK, null).andExpect(status().isCreated()))
                .get("number")
                .asInt();
        var id = replyId(number);

        send(post(PENDING + "/REPLY/" + id + "/reject"), moderatorToken(), null).andExpect(status().isNoContent());

        var row = jdbc.queryForMap("SELECT deleted_at, body_text FROM forum.replies WHERE id = ?", id);
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("body_text")).isEqualTo("");
        assertThat(queueItem("REPLY", id)).isNull();
        assertThat(auditActions(id)).containsExactly("reply.rejected");
        assertThat(outbox("forum.reply.created", "replyId", id.toString())).isEmpty();
        send(post(PENDING + "/REPLY/" + id + "/reject"), moderatorToken(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_PENDING"));
        send(post(PENDING + "/REPLY/" + id + "/approve"), moderatorToken(), null)
                .andExpect(status().isConflict());
    }

    @Test
    void pendingEndpoints_refusals() throws Exception {
        var visibleReply =
                replyId(read(reply(kim, "<p>fine</p>", null)).get("number").asInt());
        var pending = replyId(read(reply(ada, LINK, null)).get("number").asInt());

        send(post(PENDING + "/REPLY/" + pending + "/approve"), member(kim), null)
                .andExpect(status().isForbidden());
        send(post(PENDING + "/REPLY/" + UUID.randomUUID() + "/approve"), moderatorToken(), null)
                .andExpect(status().isNotFound());
        send(post(PENDING + "/MEMBER/" + pending + "/approve"), moderatorToken(), null)
                .andExpect(status().isBadRequest());
        send(post(PENDING + "/REPLY/" + visibleReply + "/reject"), moderatorToken(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_PENDING"));
        send(post(PENDING + "/THREAD/" + pending + "/approve"), moderatorToken(), null)
                .andExpect(status().isNotFound());
    }

    @Test
    void banSubscriber_hidesPendingPostsOnce_andTheyLeaveTheQueue() throws Exception {
        var pendingReply = replyId(read(reply(ada, LINK, null)).get("number").asInt());
        var pendingThread = threadId(number(startThread(ada, "Banned member's thread " + tag, LINK, null)));
        var event = new EventEnvelope(
                UUID.randomUUID(),
                "identity.user.banned",
                1,
                clock.instant(),
                "identity",
                mapper.createObjectNode().put("userId", ada.toString()).putNull("until"));

        events.deliverTo(BanPendingPostsSubscriber.NAME, event);
        events.deliverTo(BanPendingPostsSubscriber.NAME, event);

        assertThat(jdbc.queryForObject("SELECT status FROM forum.replies WHERE id = ?", String.class, pendingReply))
                .isEqualTo("HIDDEN");
        assertThat(jdbc.queryForObject("SELECT status FROM forum.threads WHERE id = ?", String.class, pendingThread))
                .isEqualTo("HIDDEN");
        assertThat(queueItem("REPLY", pendingReply)).isNull();
        assertThat(queueItem("THREAD", pendingThread)).isNull();
        assertThat(jdbc.queryForObject("SELECT status FROM forum.threads WHERE id = ?", String.class, threadId))
                .isEqualTo("VISIBLE");
    }

    // --- POST /api/v1/forum/images

    @Test
    void uploadForumImage_levelOne_storesUnderTheForumPrefix_andTheImageMayBePosted() throws Exception {
        var answer = read(upload(member(ben), png())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.startsWith("/media/forum/"))));
        var key = answer.get("key").asText();

        assertThat(key).startsWith("public/forum/");
        assertThat(storage.exists(new StorageKey(key))).isTrue();
        assertThat(jdbc.queryForObject("SELECT user_id FROM forum.images WHERE file_key = ?", UUID.class, key))
                .isEqualTo(ben);
        var html = "<p>chart</p><img src=\"" + answer.get("url").asText() + "\" alt=\"chart\">";
        reply(ben, html, null).andExpect(status().isCreated());
        reply(kim, html, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void uploadForumImage_refusals() throws Exception {
        upload(member(ada), png())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IMAGES_NOT_ALLOWED"));
        upload(member(ben), "not an image".getBytes())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_INVALID"));
        upload(null, png()).andExpect(status().isUnauthorized());
        var muted = account("mut", 1);
        mute(muted);
        upload(member(muted), png())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
        upload(member(ben), new byte[10 * 1024 * 1024 + 1]).andExpect(status().isPayloadTooLarge());
    }

    @Test
    void uploadForumImage_quotaUsedUp_isQuotaExceeded() throws Exception {
        imageRow(ben, 50L * 1024 * 1024 - 10, Duration.ofDays(2));

        upload(member(ben), png())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));
    }

    @Test
    void uploadForumImage_twentyFirstOfTheHour_isRateLimited() throws Exception {
        for (var i = 0; i < 20; i++) {
            imageRow(ben, 100, Duration.ofMinutes(30));
        }

        upload(member(ben), png()).andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
    }

    // --- FRM-14 with FRM-05, FRM-10 and FRM-15: what posting runs waits for the approval

    @Test
    void pendingReply_skipsMentionWatchAndReadPosition_approvalRunsThemOnce() throws Exception {
        var body = "<p>@" + handle(ben) + " see <a href=\"https://example.com/x\">this</a></p>";
        var number = read(reply(ada, body, null)
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.pending").value(true)))
                .get("number")
                .asInt();
        var id = replyId(number);

        assertThat(outbox("forum.member.mentioned", "replyId", id.toString())).isEmpty();
        assertThat(watches(ada, threadId)).isFalse();
        assertThat(readPosition(ada, threadId)).isNull();

        send(post(PENDING + "/REPLY/" + id + "/approve"), moderatorToken(), null)
                .andExpect(status().isNoContent());

        var mentioned = outbox("forum.member.mentioned", "replyId", id.toString());
        assertThat(mentioned).hasSize(1);
        assertThat(mentioned.getFirst().get("mentionedUserIds").get(0).asText()).isEqualTo(ben.toString());
        assertThat(watches(ada, threadId)).isTrue();
        assertThat(readPosition(ada, threadId)).isEqualTo(number);
        var created = outbox("forum.reply.created", "replyId", id.toString());
        assertThat(created).hasSize(1);
        var recipients = new ArrayList<String>();
        created.getFirst().get("recipientIds").forEach(node -> recipients.add(node.asText()));
        assertThat(recipients).contains(kim.toString()).doesNotContain(ben.toString(), ada.toString());
    }

    @Test
    void pendingThread_skipsMentionWatchAndReadPosition_approvalRunsThemOnce() throws Exception {
        var body = "<p>@" + handle(ben) + " see <a href=\"https://example.com/x\">this</a></p>";
        var number = number(startThread(ada, "A pending thread with a mention " + tag, body, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pending").value(true)));
        var id = threadId(number);

        assertThat(outbox("forum.member.mentioned", "threadId", id.toString())).isEmpty();
        assertThat(watches(ada, id)).isFalse();
        assertThat(readPosition(ada, id)).isNull();

        send(post(PENDING + "/THREAD/" + id + "/approve"), moderatorToken(), null)
                .andExpect(status().isNoContent());

        var mentioned = outbox("forum.member.mentioned", "threadId", id.toString());
        assertThat(mentioned).hasSize(1);
        assertThat(mentioned.getFirst().path("replyId").asText(null)).isNull();
        assertThat(mentioned.getFirst().get("mentionedUserIds").get(0).asText()).isEqualTo(ben.toString());
        assertThat(watches(ada, id)).isTrue();
        assertThat(readPosition(ada, id)).isZero();
    }

    @Test
    void levelZeroMentionWithoutLink_isNotHeld() throws Exception {
        var mention = "<p>@" + handle(ben) + " what do you think?</p>";

        reply(ada, mention, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pending").value(false));
        startThread(ada, "A question for a member " + tag, mention, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pending").value(false));
    }

    // --- FRM-14 with the newer public reads

    @Test
    void pendingPosts_stayOutOfTagsSearchSitemapOpenGraphTopSortReadCountsAndHistory() throws Exception {
        var word = "quokka" + tag.replaceAll("[0-9]", "k");
        var tagSlug = "as-" + tag;
        var tagId = tagRow(tagSlug);
        var shown = number(startTaggedThread(kim, "A shown thread about " + word, "<p>x</p>", tagId)
                .andExpect(status().isCreated()));
        var pending = number(startTaggedThread(ada, "A pending thread about " + word, LINK, tagId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pending").value(true)));
        var pendingId = threadId(pending);
        for (var target : List.of(pendingId, threadId(shown))) {
            jdbc.update(
                    "INSERT INTO forum.reactions (target_type, target_id, user_id, kind, created_at)"
                            + " VALUES ('THREAD', ?, ?, 'heart', ?)",
                    target,
                    ben,
                    Timestamp.from(clock.instant()));
        }
        send(
                        post(THREADS + "/" + thread + "/seen"),
                        member(ben),
                        mapper.createObjectNode().put("lastReadNumber", 0))
                .andExpect(status().isNoContent());
        var pendingReply = replyId(read(reply(ada, LINK, null)).get("number").asInt());
        jdbc.update(
                "INSERT INTO forum.reactions (target_type, target_id, user_id, kind, created_at)"
                        + " VALUES ('REPLY', ?, ?, 'heart', ?)",
                pendingReply,
                kim,
                Timestamp.from(clock.instant()));

        var tags = read(send(get("/api/v1/public/forum/tags"), null, null).andExpect(status().isOk()));
        var count = -1L;
        for (var item : tags) {
            if (item.get("slug").asText().equals(tagSlug)) {
                count = item.get("threadCount").asLong();
            }
        }
        assertThat(count).isEqualTo(1);
        send(get(PUBLIC).param("tag", tagSlug), null, null)
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].number").value(shown));
        var hits = search.search(new ThreadSearchRequest(word, null, null, ThreadSearchRequest.Solved.ANY), 0, 20);
        assertThat(hits.items()).extracting(ThreadSearch.ThreadHit::number).containsExactly(shown);
        var tagged = search.search(new ThreadSearchRequest(word, null, tagSlug, ThreadSearchRequest.Solved.ANY), 0, 20);
        assertThat(tagged.total()).isEqualTo(1);
        assertThat(inSitemap(shown)).isTrue();
        assertThat(inSitemap(pending)).isFalse();
        assertThat(directory.byNumber(shown)).isPresent();
        assertThat(directory.byNumber(pending)).isEmpty();
        assertThat(directory.byId(pendingId)).isEmpty();
        var top = read(send(
                        get(PUBLIC)
                                .param("category", "as-" + tag)
                                .param("sort", "top")
                                .param("period", "all"),
                        null,
                        null)
                .andExpect(status().isOk()));
        var listed = new ArrayList<Long>();
        top.get("items").forEach(item -> listed.add(item.get("number").asLong()));
        assertThat(listed).contains(shown).doesNotContain(pending);
        var asBen = read(send(get(PUBLIC).param("category", "as-" + tag), member(ben), null)
                .andExpect(status().isOk()));
        for (var item : asBen.get("items")) {
            if (item.get("number").asLong() == thread) {
                assertThat(item.get("readState").get("unreadCount").asInt()).isZero();
            }
        }
        send(get(PUBLIC + "/" + thread), member(ben), null)
                .andExpect(jsonPath("$.firstUnread").doesNotExist());
        send(get(THREADS + "/" + pending + "/revisions"), moderatorToken(), null)
                .andExpect(status().isNotFound());
        send(get(THREADS + "/" + pending + "/revisions"), member(ada), null).andExpect(status().isOk());
        var pendingNumber =
                jdbc.queryForObject("SELECT number FROM forum.replies WHERE id = ?", Integer.class, pendingReply);
        send(get(THREADS + "/" + thread + "/replies/" + pendingNumber + "/revisions"), moderatorToken(), null)
                .andExpect(status().isNotFound());
        send(get(THREADS + "/" + thread + "/replies/" + pendingNumber + "/revisions"), member(ada), null)
                .andExpect(status().isOk());
    }

    // --- forum.images in the data export and the account deletion

    @Test
    void forumImages_areExported_andRemovedByTheAccountDeletion_twiceHasNoExtraEffect() throws Exception {
        var key = read(upload(member(ben), png()).andExpect(status().isCreated()))
                .get("key")
                .asText();

        var images = (List<?>) ((Map<?, ?>) exporter.export(ben).data()).get("images");
        assertThat(images).hasSize(1);
        var exported = (ForumImageStore.ExportedImage) images.getFirst();
        assertThat(exported.url()).isEqualTo("/media/" + key.substring("public/".length()));
        assertThat(exported.bytes()).isPositive();
        assertThat((List<?>) ((Map<?, ?>) exporter.export(kim).data()).get("images"))
                .isEmpty();
        imageRow(kim, 100, Duration.ofDays(1));
        var event = new EventEnvelope(
                UUID.randomUUID(),
                "identity.user.deleted",
                1,
                clock.instant(),
                "identity",
                mapper.createObjectNode().put("userId", ben.toString()));

        events.deliverTo(ForumAccountDeletion.NAME, event);
        events.deliverTo(ForumAccountDeletion.NAME, event);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.images WHERE user_id = ?", Integer.class, ben))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.images WHERE user_id = ?", Integer.class, kim))
                .isEqualTo(1);
    }
}
