package com.edgefromzero.forum.thread.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.forum.facade.ThreadSearch.ThreadHit;
import com.edgefromzero.forum.facade.ThreadSearch.ThreadHitTag;
import com.edgefromzero.forum.facade.ThreadSearchRequest;
import com.edgefromzero.forum.facade.ThreadSearchRequest.Solved;
import com.edgefromzero.forum.tag.application.TagStore;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * FRM-11 against PostgreSQL (skipped without Docker): a filtered page of {@link JdbcThreadSearch} reads the Tags of all
 * its Threads in one query (no N+1). The real Tag store is wrapped, so its reads of a page's Tags are counted.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class JdbcThreadSearchIT extends PostgresTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TagStore tagStore;

    private static String word() {
        var random = ThreadLocalRandom.current();
        var letters = new StringBuilder("zq");
        for (var i = 0; i < 10; i++) {
            letters.append((char) ('a' + random.nextInt(26)));
        }
        return letters.toString();
    }

    @Test
    void search_filteredPageOfTaggedThreads_readsTheTagsOfThePageInOneQuery() {
        var w = word();
        var categorySlug = "nplus-" + w;
        var categoryId = UUID.randomUUID();
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, 'N plus one',"
                        + " 0, '#aabbcc', 'EVERYONE', FALSE)",
                categoryId,
                Timestamp.from(now),
                Timestamp.from(now),
                categorySlug);
        var tagId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.tags (id, created_at, updated_at, created_by, updated_by, slug, name)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                tagId,
                Timestamp.from(now),
                Timestamp.from(now),
                "n-" + w,
                "Tag " + w);
        var threadIds = new ArrayList<UUID>();
        for (var i = 0; i < 3; i++) {
            var id = UUID.randomUUID();
            var activity = Timestamp.from(now.minus(Duration.ofHours(i + 1)));
            jdbc.update(
                    "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, version, number,"
                            + " slug, category_id, author_id, title, first_body_html, first_body_text, last_reply_at)"
                            + " VALUES (?, ?, ?, 'it', 'it', 0, nextval('forum.thread_number_seq'), 'n-plus-one', ?,"
                            + " ?, ?, '<p>b</p>', 'Body.', ?)",
                    id,
                    activity,
                    activity,
                    categoryId,
                    UUID.randomUUID(),
                    "Question " + w,
                    activity);
            jdbc.update(
                    "INSERT INTO forum.thread_tags (thread_id, tag_id, created_at) VALUES (?, ?, ?)",
                    id,
                    tagId,
                    Timestamp.from(now));
            threadIds.add(id);
        }
        var reads = new ArrayList<List<Object>>();
        var counting = (TagStore) Proxy.newProxyInstance(
                TagStore.class.getClassLoader(), new Class<?>[] {TagStore.class}, (proxy, method, args) -> {
                    if (method.getName().equals("tagsOf")) {
                        reads.add(new ArrayList<Object>((Collection<?>) args[0]));
                    }
                    try {
                        return method.invoke(tagStore, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        var search = new JdbcThreadSearch(jdbc, new ThreadTags(counting));

        var hits = search.search(new ThreadSearchRequest(w, categorySlug, "n-" + w, Solved.FIRST), 0, 20);

        assertThat(hits.total()).isEqualTo(3);
        assertThat(hits.items())
                .extracting(ThreadHit::tags)
                .containsOnly(List.of(new ThreadHitTag("n-" + w, "Tag " + w)));
        assertThat(reads).hasSize(1);
        assertThat(reads.getFirst()).containsExactlyInAnyOrderElementsOf(threadIds);
    }
}
