package com.edgefromzero.forum.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.ThreadExport;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ForumDataExporterTest {

    @Test
    void export_member_isTheirThreadsWithoutFiles() {
        var store = new FakeThreadStore();
        var member = UUID.randomUUID();
        var at = Instant.parse("2026-12-11T10:00:00Z");
        store.put(Thread.start(
                UUID.randomUUID(),
                1,
                UUID.randomUUID(),
                member,
                ThreadContent.of("My first thread", "<p>t</p>", "t"),
                at));
        store.put(Thread.start(
                UUID.randomUUID(),
                2,
                UUID.randomUUID(),
                UUID.randomUUID(),
                ThreadContent.of("Not mine at all", "<p>x</p>", "x"),
                at));
        var exporter = new ForumDataExporter(new ThreadExport(store));

        var part = exporter.export(member);

        assertThat(exporter.section()).isEqualTo("forum");
        assertThat(part.data())
                .isEqualTo(Map.of(
                        "threads", List.of(new ThreadStore.ExportedThread(1, "My first thread", "category", "t", at))));
        assertThat(part.files()).isEmpty();
    }
}
