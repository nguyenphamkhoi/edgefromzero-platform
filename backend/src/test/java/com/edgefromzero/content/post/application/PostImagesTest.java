package com.edgefromzero.content.post.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.storage.StorageErrorCode;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.post.FakePostImageStore;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PostImagesTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @TempDir
    Path root;

    private FakePostImageStore store;
    private FakePostStore posts;
    private FakeSiteSettings settings;
    private FileStorage storage;
    private PostImages images;
    private Editor ada;

    @BeforeEach
    void setUp() {
        store = new FakePostImageStore();
        posts = new FakePostStore();
        settings = new FakeSiteSettings();
        storage = new LocalDiskFileStorage(root);
        images =
                new PostImages(store, posts, storage, new ImageProcessor(), settings, Clock.fixed(NOW, ZoneOffset.UTC));
        ada = new Editor(UUID.randomUUID(), false);
    }

    @Test
    void uploadPostImage_png_storesTheReEncodedFileAndItsRow() throws IOException {
        var view = images.uploadPostImage(ada, new ByteArrayInputStream(png(40, 30)), "  A chart  ");

        assertThat(view.key()).matches("public/content/2026/[0-9a-f-]+\\.png");
        assertThat(view.url()).isEqualTo("/media/" + view.key().substring("public/".length()));
        assertThat(view.width()).isEqualTo(40);
        assertThat(view.height()).isEqualTo(30);
        assertThat(view.alt()).isEqualTo("A chart");
        assertThat(storage.size(new StorageKey(view.key()))).isEqualTo(view.bytes());
        var row = store.find(view.key());
        assertThat(row.createdBy()).isEqualTo(ada.id().toString());
        assertThat(row.postId()).isNull();
        assertThat(row.createdAt()).isEqualTo(NOW);
    }

    @Test
    void uploadPostImage_blankAlt_isStoredWithoutAlt_tooLongAlt_isRefusedBeforeReading() throws IOException {
        assertThat(images.uploadPostImage(ada, new ByteArrayInputStream(png(4, 4)), " ")
                        .alt())
                .isNull();

        assertCode(
                () -> images.uploadPostImage(ada, new ByteArrayInputStream(png(4, 4)), "a".repeat(201)),
                CommonErrorCode.VALIDATION_FAILED);
        assertThat(store.all()).hasSize(1);
    }

    @Test
    void uploadPostImage_gifOrText_isImageInvalid_andNothingIsStored() throws IOException {
        var gif = "GIF89a....".getBytes(StandardCharsets.ISO_8859_1);
        var text = "just text, renamed to .png".getBytes(StandardCharsets.UTF_8);

        assertCode(
                () -> images.uploadPostImage(ada, new ByteArrayInputStream(gif), null), StorageErrorCode.IMAGE_INVALID);
        assertCode(
                () -> images.uploadPostImage(ada, new ByteArrayInputStream(text), null),
                StorageErrorCode.IMAGE_INVALID);
        assertThat(store.all()).isEmpty();
        assertThat(files()).isEmpty();
    }

    @Test
    void uploadPostImage_overTheQuota_isQuotaExceeded_andNothingIsStored() throws IOException {
        settings.set(SiteSettingKeys.QUOTA_CONTENT_IMAGE_MB, 1);
        store.put("public/content/2026/old.png", ada.id().toString(), 1024L * 1024 - 10);
        store.put("public/content/2026/other.png", UUID.randomUUID().toString(), 1024L * 1024);

        assertCode(
                () -> images.uploadPostImage(ada, new ByteArrayInputStream(png(40, 30)), null),
                StorageErrorCode.QUOTA_EXCEEDED);
        assertThat(store.all()).hasSize(2);
        assertThat(files()).isEmpty();
    }

    @Test
    void uploadPostImage_rowWriteFails_removesTheFile() throws IOException {
        var failing = new FakePostImageStore() {
            @Override
            public void insert(PostImage image) {
                throw new IllegalStateException("database down");
            }
        };
        var withFailingStore = new PostImages(
                failing, posts, storage, new ImageProcessor(), settings, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> withFailingStore.uploadPostImage(ada, new ByteArrayInputStream(png(4, 4)), null))
                .isInstanceOf(IllegalStateException.class);
        assertThat(files()).isEmpty();
    }

    @Test
    void listRecentPostImages_ownUploadsAndThePostsImages_newestFirst() {
        var post = post(ada.id());
        store.insert(image("public/content/2026/mine-old.png", ada.id(), null, NOW.minus(Duration.ofDays(2))));
        store.insert(image("public/content/2026/mine-new.png", ada.id(), null, NOW));
        store.insert(image("public/content/2026/in-post.png", UUID.randomUUID(), post, NOW.minus(Duration.ofDays(1))));
        store.insert(image("public/content/2026/foreign.png", UUID.randomUUID(), null, NOW));

        var keys = images.listRecentPostImages(ada, post, 30).stream()
                .map(PostImageView::key)
                .toList();

        assertThat(keys)
                .containsExactly(
                        "public/content/2026/mine-new.png",
                        "public/content/2026/in-post.png",
                        "public/content/2026/mine-old.png");
        assertThat(images.listRecentPostImages(ada, null, 1)).hasSize(1);
    }

    @Test
    void listRecentPostImages_anotherAuthorsPost_isNotFound_badSize_isValidationFailed() {
        var theirs = post(UUID.randomUUID());

        assertCode(() -> images.listRecentPostImages(ada, theirs, 30), CommonErrorCode.NOT_FOUND);
        assertCode(() -> images.listRecentPostImages(ada, UUID.randomUUID(), 30), CommonErrorCode.NOT_FOUND);
        assertCode(() -> images.listRecentPostImages(ada, null, 0), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> images.listRecentPostImages(ada, null, 101), CommonErrorCode.VALIDATION_FAILED);
        assertThat(images.listRecentPostImages(new Editor(UUID.randomUUID(), true), theirs, 30))
                .isEmpty();
    }

    private UUID post(UUID authorId) {
        var content = PostContent.of("Title", EXCERPT, "article", null, null, null, null, null);
        var post =
                Post.draft(UUID.randomUUID(), authorId, "t-" + UUID.randomUUID(), content, new PostBody("", ""), NOW);
        posts.put(post);
        return post.id();
    }

    private static PostImageStore.PostImage image(String key, UUID by, UUID postId, Instant at) {
        return new PostImageStore.PostImage(UUID.randomUUID(), key, null, 4, 4, 10, postId, at, by.toString());
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile).toList();
        }
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private static byte[] png(int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
