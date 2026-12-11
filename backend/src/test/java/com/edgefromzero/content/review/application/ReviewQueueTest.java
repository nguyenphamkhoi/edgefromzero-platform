package com.edgefromzero.content.review.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.FakeMemberDirectory;
import com.edgefromzero.content.post.FakePostRevisionStore;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.application.PostRevisions;
import com.edgefromzero.content.topic.FakeTopicStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReviewQueueTest {

    private static final Instant T0 = Instant.parse("2026-12-11T08:00:00Z");

    private final List<ReviewQueueStore.QueueRow> rows = new ArrayList<>();
    private final FakeMemberDirectory members = new FakeMemberDirectory();
    private ReviewQueue queue;

    @BeforeEach
    void setUp() {
        var store = new ReviewQueueStore() {
            @Override
            public List<QueueRow> page(int page, int size) {
                return rows.stream().skip((long) page * size).limit(size).toList();
            }

            @Override
            public long count() {
                return rows.size();
            }

            @Override
            public Optional<Submission> newestSubmission(UUID postId) {
                return Optional.empty();
            }
        };
        var posts = new FakePostStore();
        var revisions = new PostRevisions(new FakePostRevisionStore(posts), posts, members);
        queue = new ReviewQueue(store, posts, revisions, new FakeTopicStore(), members);
    }

    private UUID row(String title, UUID author, Integer number, boolean republication) {
        var id = UUID.randomUUID();
        rows.add(new ReviewQueueStore.QueueRow(
                id, title, "article", "An excerpt", author, T0.plusSeconds(rows.size()), number, republication));
        return id;
    }

    @Test
    void listReviewQueue_page_readsTheAuthorsInOneBatchedCall() {
        var ada = UUID.randomUUID();
        var bob = UUID.randomUUID();
        members.add(ada, "ada");
        members.add(bob, "bob");
        row("First", ada, 1, false);
        row("Second", bob, 4, true);
        row("Third", ada, 2, false);
        row("Orphan", null, null, false);

        var page = queue.listReviewQueue(0, 25);

        assertThat(members.calls).isEqualTo(1);
        assertThat(page.total()).isEqualTo(4);
        assertThat(page.items())
                .extracting(ReviewQueueItem::title)
                .containsExactly("First", "Second", "Third", "Orphan");
        assertThat(page.items().get(1).author().handle()).isEqualTo("bob");
        assertThat(page.items().get(1).republication()).isTrue();
        assertThat(page.items().get(1).revisionNumber()).isEqualTo(4);
        assertThat(page.items().get(3).author()).isNull();
        assertThat(page.items().get(3).revisionNumber()).isNull();
    }

    @Test
    void listReviewQueue_noAuthors_asksTheDirectoryNothing() {
        row("Orphan", null, 1, false);

        assertThat(queue.listReviewQueue(0, 10).items()).hasSize(1);
        assertThat(members.calls).isZero();
    }

    @Test
    void listReviewQueue_outOfBounds_isAValidationError() {
        for (var bounds : List.of(new int[] {-1, 25}, new int[] {0, 0}, new int[] {0, ReviewQueue.MAX_SIZE + 1})) {
            assertThatThrownBy(() -> queue.listReviewQueue(bounds[0], bounds[1]))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            error -> assertThat(error.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        }
    }

    @Test
    void viewReviewItem_unknownPost_isNotFound() {
        assertThatThrownBy(() -> queue.viewReviewItem(UUID.randomUUID()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }
}
