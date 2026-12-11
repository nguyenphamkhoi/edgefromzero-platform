package com.edgefromzero.forum.reply.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.reply.FakeReplyStore;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReadRepliesTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private FakeReplyStore replies;
    private FakeMemberDirectory members;
    private ReadReplies read;
    private Thread thread;
    private UUID ada;

    @BeforeEach
    void setUp() {
        replies = new FakeReplyStore();
        var threads = new FakeThreadStore();
        members = new FakeMemberDirectory();
        read = new ReadReplies(replies, threads, members);
        ada = UUID.randomUUID();
        members.add(ada, "ada");
        thread = Thread.start(
                UUID.randomUUID(),
                3,
                UUID.randomUUID(),
                ada,
                ThreadContent.of("A thread with replies", "<p>t</p>", "t"),
                NOW);
        threads.put(thread);
    }

    private Reply put(int number, UUID author, Reply replyTo) {
        var reply = Reply.post(
                UUID.randomUUID(),
                thread.id(),
                number,
                author,
                replyTo,
                ReplyBody.of("<p>r" + number + "</p>", "r" + number),
                NOW.plusSeconds(number));
        replies.put(reply);
        return reply;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void listReplies_byNumber_hiddenLeftOutDeletedAsPlaceholders_oneDirectoryCall() {
        var first = put(1, ada, null);
        var second = put(2, UUID.randomUUID(), first);
        var hidden = put(3, ada, null);
        replies.setStatus(hidden, ReplyStatus.HIDDEN);
        var deleted = put(4, ada, second);
        deleted.deleteBy(ada, NOW);
        replies.put(deleted);

        var page = read.listReplies(3, 0, 20);

        assertThat(page.total()).isEqualTo(3);
        assertThat(page.items()).extracting(ReplyView::number).containsExactly(1, 2, 4);
        assertThat(page.items().get(0).author().handle()).isEqualTo("ada");
        assertThat(page.items().get(0).bodyHtml()).isEqualTo("<p>r1</p>");
        assertThat(page.items().get(1).author()).isNull();
        assertThat(page.items().get(1).replyToNumber()).isEqualTo(1);
        var placeholder = page.items().get(2);
        assertThat(placeholder.deleted()).isTrue();
        assertThat(placeholder.bodyHtml()).isNull();
        assertThat(placeholder.author()).isNull();
        assertThat(placeholder.replyToNumber()).isEqualTo(2);
        assertThat(members.calls).isEqualTo(1);
    }

    @Test
    void listReplies_secondPage_isTheRest() {
        for (int i = 1; i <= 3; i++) {
            put(i, ada, null);
        }

        var page = read.listReplies(3, 1, 2);

        assertThat(page.items()).extracting(ReplyView::number).containsExactly(3);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(2);
        assertThat(page.total()).isEqualTo(3);
    }

    @Test
    void listReplies_noReplyOrOnlyDeleted_callsNoDirectory() {
        assertThat(read.listReplies(3, 0, 20).items()).isEmpty();
        assertThat(members.calls).isZero();
    }

    @Test
    void listReplies_badPaging_isValidationFailed_unknownThreadNotFound() {
        assertCode(() -> read.listReplies(3, -1, 20), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listReplies(3, 0, 0), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listReplies(3, 0, 51), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listReplies(99, 0, 20), ThreadErrorCode.THREAD_NOT_FOUND);
    }
}
