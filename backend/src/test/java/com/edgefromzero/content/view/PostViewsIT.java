package com.edgefromzero.content.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.content.facade.PostStats;
import com.edgefromzero.content.view.application.RecordPostView;
import com.edgefromzero.content.view.application.ViewRollup;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * CMS-13 against PostgreSQL (skipped without Docker): the view ping (one row per visitor and day, bots and other
 * statuses not counted), the roll-up, the totals on the staff list and the dashboard facade.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PostViewsIT extends PostgresTestBase {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";
    private static final String BROWSER = "Mozilla/5.0 (X11; Linux x86_64) Firefox/133.0";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private RecordPostView recordPostView;

    @Autowired
    private ViewRollup rollup;

    @Autowired
    private PostStats stats;

    @Autowired
    private Clock clock;

    private String tag;
    private UUID ada;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account();
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private UUID account() {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var handle = "ada" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " 'Ada', 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                now);
        for (var role : new Role[] {Role.MEMBER, Role.AUTHOR}) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        return id;
    }

    private record Created(UUID id, String slug) {}

    private Created storePost(String name, String status) {
        var slug = name + "-" + tag;
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var published = "PUBLISHED".equals(status) ? Timestamp.from(now) : null;
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, author_id, published_at, first_published_at,"
                        + " slug_frozen) VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, 'article', '<p>Words</p>', 'Words', ?,"
                        + " ?, ?, ?, ?)",
                id,
                Timestamp.from(now),
                Timestamp.from(now),
                slug,
                "Title " + name + " " + tag,
                EXCERPT,
                status,
                ada,
                published,
                published,
                published != null);
        return new Created(id, slug);
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static MockHttpServletRequestBuilder ping(String slug, String ip, String agent) {
        var request = post("/api/v1/public/posts/{slug}/views", slug).with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
        return agent == null ? request : request.header("User-Agent", agent);
    }

    private long rawRows(UUID postId) {
        return jdbc.queryForObject("SELECT count(*) FROM content.post_views_raw WHERE post_id = ?", Long.class, postId);
    }

    private void raw(UUID postId, LocalDate day) {
        var hash = new byte[32];
        ThreadLocalRandom.current().nextBytes(hash);
        jdbc.update(
                "INSERT INTO content.post_views_raw (post_id, day, visitor_hash) VALUES (?, ?, ?)",
                postId,
                Date.valueOf(day),
                HexFormat.of().formatHex(hash));
    }

    private void daily(UUID postId, LocalDate day, long views) {
        jdbc.update(
                "INSERT INTO content.post_views_daily (post_id, day, views) VALUES (?, ?, ?)",
                postId,
                Date.valueOf(day),
                views);
    }

    private Long dailyViews(UUID postId, LocalDate day) {
        return jdbc
                .queryForList(
                        "SELECT views FROM content.post_views_daily WHERE post_id = ? AND day = ?",
                        Long.class,
                        postId,
                        Date.valueOf(day))
                .stream()
                .findFirst()
                .orElse(null);
    }

    private void rollUpAll() {
        while (rollup.rollUpBatch() == ViewRollup.BATCH) {
            // the next batch
        }
    }

    /** A day of its own far in the past, so another test's rows never fall into it. */
    private static LocalDate ownPastDay() {
        return LocalDate.of(1990, 1, 1).plusDays(ThreadLocalRandom.current().nextInt(0, 3000));
    }

    // --- POST /api/v1/public/posts/{slug}/views

    @Test
    void recordPostView_sameVisitorTwice_oneRowWithAHashOnly() throws Exception {
        var post = storePost("twice", "PUBLISHED");

        mvc.perform(ping(post.slug(), "198.51.100.40", BROWSER)).andExpect(status().isNoContent());
        mvc.perform(ping(post.slug(), "198.51.100.40", BROWSER)).andExpect(status().isNoContent());

        var rows =
                jdbc.queryForList("SELECT day, visitor_hash FROM content.post_views_raw WHERE post_id = ?", post.id());
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.get("day")).isEqualTo(Date.valueOf(today()));
            assertThat((String) row.get("visitor_hash")).matches("[0-9a-f]{64}");
        });
        assertThat(jdbc.queryForObject(
                        "SELECT octet_length(salt) FROM content.view_salts WHERE day = ?",
                        Integer.class,
                        Date.valueOf(today())))
                .isEqualTo(32);
    }

    @Test
    void recordPostView_twoVisitors_twoRows() throws Exception {
        var post = storePost("two", "PUBLISHED");

        mvc.perform(ping(post.slug(), "198.51.100.41", BROWSER)).andExpect(status().isNoContent());
        mvc.perform(ping(post.slug(), "198.51.100.42", BROWSER)).andExpect(status().isNoContent());

        assertThat(rawRows(post.id())).isEqualTo(2);
    }

    @Test
    void recordPostView_bot_is204AndCountsNothing() throws Exception {
        var post = storePost("bot", "PUBLISHED");

        mvc.perform(ping(post.slug(), "198.51.100.43", "Mozilla/5.0 (compatible; Googlebot/2.1)"))
                .andExpect(status().isNoContent());
        mvc.perform(ping(post.slug(), "198.51.100.43", null)).andExpect(status().isNoContent());

        assertThat(rawRows(post.id())).isZero();
    }

    @Test
    void recordPostView_unknownOrDraftSlug_is404AndLeavesNoRow() throws Exception {
        var draft = storePost("draft", "DRAFT");

        mvc.perform(ping("no-such-post-" + tag, "198.51.100.44", BROWSER)).andExpect(status().isNotFound());
        mvc.perform(ping(draft.slug(), "198.51.100.44", BROWSER)).andExpect(status().isNotFound());

        assertThat(rawRows(draft.id())).isZero();
    }

    @Test
    void recordPostView_twentySimultaneousPingsOfOneVisitor_oneRow() throws Exception {
        var post = storePost("race", "PUBLISHED");
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(20);
        try {
            var results = new ArrayList<Future<?>>();
            for (var i = 0; i < 20; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    recordPostView.recordPostView(post.slug(), "198.51.100.45", BROWSER);
                    return null;
                }));
            }
            start.countDown();
            for (var result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(rawRows(post.id())).isEqualTo(1);
    }

    // --- job content.view-rollup

    @Test
    void rollUp_movesEarlierDaysKeepsTodayAndASecondRunChangesNothing() {
        var post = storePost("rollup", "PUBLISHED");
        var yesterday = today().minusDays(1);
        daily(post.id(), yesterday, 4);
        raw(post.id(), yesterday);
        raw(post.id(), yesterday);
        raw(post.id(), today().minusDays(3));
        raw(post.id(), today());

        rollUpAll();

        assertThat(dailyViews(post.id(), yesterday)).isEqualTo(6);
        assertThat(dailyViews(post.id(), today().minusDays(3))).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT day FROM content.post_views_raw WHERE post_id = ?", Date.class, post.id()))
                .containsExactly(Date.valueOf(today()));

        rollUpAll();

        assertThat(dailyViews(post.id(), yesterday)).isEqualTo(6);
        assertThat(rawRows(post.id())).isEqualTo(1);
    }

    @Test
    void deletePastSalts_deletesEarlierDaysAndKeepsToday() throws Exception {
        var post = storePost("salt", "PUBLISHED");
        var past = ownPastDay();
        jdbc.update(
                "INSERT INTO content.view_salts (day, salt) VALUES (?, ?) ON CONFLICT (day) DO NOTHING",
                Date.valueOf(past),
                new byte[32]);
        mvc.perform(ping(post.slug(), "198.51.100.46", BROWSER)).andExpect(status().isNoContent());

        rollup.deletePastSalts();

        var count = "SELECT count(*) FROM content.view_salts WHERE day = ?";
        assertThat(jdbc.queryForObject(count, Long.class, Date.valueOf(past))).isZero();
        assertThat(jdbc.queryForObject(count, Long.class, Date.valueOf(today())))
                .isEqualTo(1);
    }

    // --- GET /api/v1/posts (CMS-01) with views

    @Test
    void searchStaffPosts_views_combineDailyTotalsAndRawRows() throws Exception {
        var viewed = storePost("viewed", "PUBLISHED");
        var unseen = storePost("unseen", "DRAFT");
        daily(viewed.id(), today().minusDays(2), 10);
        daily(viewed.id(), today().minusDays(1), 3);
        raw(viewed.id(), today());
        raw(viewed.id(), today());
        var token = "Bearer " + new TestTokens(issuer).of(ada, true, true, Role.MEMBER, Role.AUTHOR);

        var body = mvc.perform(get("/api/v1/posts").param("q", tag).header("Authorization", token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        var views = new java.util.HashMap<String, Long>();
        mapper.readTree(body)
                .get("items")
                .forEach(item ->
                        views.put(item.get("id").asText(), item.get("views").asLong()));
        assertThat(views)
                .containsEntry(viewed.id().toString(), 15L)
                .containsEntry(unseen.id().toString(), 0L);
    }

    // --- content.facade.PostStats

    @Test
    void postStats_withDashboardView_countsAndViewsInRange() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(ada.toString(), null, "DASHBOARD_VIEW"));
        var before = stats.counts();
        var post = storePost("stats", "IN_REVIEW");
        var day = ownPastDay();
        daily(post.id(), day, 7);
        daily(post.id(), day.plusDays(1), 2);
        raw(post.id(), day.plusDays(1));

        var after = stats.counts();

        assertThat(after.inReview()).isEqualTo(before.inReview() + 1);
        assertThat(after.draft()).isEqualTo(before.draft());
        assertThat(stats.views(day, day.plusDays(1))).isEqualTo(10);
        assertThat(stats.views(day.plusDays(1), day.plusDays(1))).isEqualTo(3);
    }

    @Test
    void postStats_withoutDashboardView_isDenied() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(ada.toString(), null, "POST_WRITE"));

        assertThatThrownBy(() -> stats.counts()).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> stats.views(today(), today())).isInstanceOf(AccessDeniedException.class);
    }
}
