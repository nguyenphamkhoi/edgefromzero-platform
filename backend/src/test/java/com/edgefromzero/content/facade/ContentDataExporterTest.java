package com.edgefromzero.content.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.content.post.FakePostImageStore;
import com.edgefromzero.content.post.FakePostRevisionStore;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.application.PostExport;
import com.edgefromzero.content.post.application.PostImageExport;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ContentDataExporterTest {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Test
    void export_memberWithoutPosts_isAnEmptyPostListWithoutFiles() {
        var exporter = new ContentDataExporter(
                new PostExport(new FakePostStore(), new FakePostRevisionStore(new FakePostStore())),
                new PostImageExport(new FakePostImageStore()));

        var part = exporter.export(UUID.randomUUID());

        assertThat(exporter.section()).isEqualTo("content");
        assertThat(part.data()).isEqualTo(Map.of("posts", List.of(), "images", List.of()));
        assertThat(part.files()).isEmpty();
    }

    @Test
    void export_member_listsTheirPostsOnly() {
        var store = new FakePostStore();
        var ada = UUID.randomUUID();
        var content = PostContent.of("Title", EXCERPT, "article", null, null, null, null, null);
        store.put(Post.draft(UUID.randomUUID(), ada, "title", content, new PostBody("<p>b</p>", "b"), Instant.now()));
        store.put(Post.draft(
                UUID.randomUUID(), UUID.randomUUID(), "other", content, new PostBody("<p>o</p>", "o"), Instant.now()));

        var images = new FakePostImageStore();
        images.put("public/content/2026/mine.png", ada.toString(), 123);
        images.put("public/content/2026/theirs.png", UUID.randomUUID().toString(), 9);
        var data = (Map<?, ?>) new ContentDataExporter(
                        new PostExport(store, new FakePostRevisionStore(store)), new PostImageExport(images))
                .export(ada)
                .data();

        assertThat((List<?>) data.get("posts"))
                .singleElement()
                .isInstanceOfSatisfying(
                        PostStore.ExportedPost.class,
                        post -> assertThat(post.bodyHtml()).isEqualTo("<p>b</p>"));
        assertThat((List<?>) data.get("images"))
                .singleElement()
                .isInstanceOfSatisfying(PostImageExport.ExportedImage.class, image -> {
                    assertThat(image.key()).isEqualTo("public/content/2026/mine.png");
                    assertThat(image.bytes()).isEqualTo(123);
                });
    }
}
