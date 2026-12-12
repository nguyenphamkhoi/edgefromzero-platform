package com.edgefromzero.journal.image.application;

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
import com.edgefromzero.journal.image.FakeTradeImageStore;
import com.edgefromzero.journal.image.domain.ImageKind;
import com.edgefromzero.journal.image.domain.ImageStage;
import com.edgefromzero.journal.image.domain.TradeImage;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The application rules of JRN-06 with in-memory stores, the real image processor and a disk store in a temp folder. */
class TradeImagesTest {

    private static final Instant NOW = Instant.parse("2026-12-11T09:00:00Z");
    private static final String LINK = "https://www.tradingview.com/x/AbC123/";

    @TempDir
    Path root;

    private final FakeTradeImageStore store = new FakeTradeImageStore();
    private final FakeSiteSettings settings = new FakeSiteSettings();
    private final UUID ada = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID trade = UUID.randomUUID();
    private FileStorage storage;
    private TradeImages images;

    @BeforeEach
    void setUp() {
        storage = new LocalDiskFileStorage(root);
        images = new TradeImages(
                store, store, storage, new ImageProcessor(), settings, Clock.fixed(NOW, ZoneOffset.UTC));
        store.addTrade(ada, trade);
    }

    @Test
    void uploadTradeImage_png_storesThePrivateFile_andCountsItsBytes() throws IOException {
        var view = upload("AT_ENTRY", " Entry ");

        assertThat(view.kind()).isEqualTo(ImageKind.FILE);
        assertThat(view.stage()).isEqualTo(ImageStage.AT_ENTRY);
        assertThat(view.caption()).isEqualTo("Entry");
        assertThat(view.width()).isEqualTo(40);
        assertThat(view.height()).isEqualTo(30);
        assertThat(view.contentPath()).isEqualTo("/api/v1/journal/images/" + view.id() + "/content");
        assertThat(view.externalUrl()).isNull();
        var row = store.rows().getFirst();
        assertThat(row.fileKey()).matches("private/journal/2026/[0-9a-f-]+\\.png");
        assertThat(storage.exists(new StorageKey(row.fileKey()))).isTrue();
        assertThat(images.getJournalStorage(ada).usedBytes())
                .isEqualTo(view.bytes())
                .isPositive();
        assertThat(images.getJournalStorage(ada).quotaBytes()).isEqualTo(500L * 1024 * 1024);
    }

    @Test
    void uploadTradeImage_overTheQuota_isQuotaExceeded_andNothingIsStored() {
        settings.set(SiteSettingKeys.QUOTA_JOURNAL_IMAGE_MB, 1);
        store.setUsage(ada, 1024L * 1024 - 10);

        assertCode(() -> upload("AT_ENTRY", null), StorageErrorCode.QUOTA_EXCEEDED);
        assertThat(store.rows()).isEmpty();
        assertThat(root.resolve("private").toFile().exists()).isFalse();
    }

    @Test
    void uploadTradeImage_invalidFieldsOrImage_areRefusedBeforeAnythingIsStored() {
        assertCode(() -> upload("LATER", null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> upload("AT_EXIT", "a".repeat(201)), CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> images.uploadTradeImage(
                        ada, trade, new ByteArrayInputStream("GIF89a".getBytes()), "AT_EXIT", null),
                StorageErrorCode.IMAGE_INVALID);
        assertThat(store.rows()).isEmpty();
    }

    @Test
    void uploadTradeImage_anotherMembersTrade_isTradeNotFound() {
        assertCode(
                () -> images.uploadTradeImage(bob, trade, new ByteArrayInputStream(png()), "AT_ENTRY", null),
                TradeErrorCode.TRADE_NOT_FOUND);
        assertCode(() -> images.addTradeImageLink(bob, trade, LINK, "AT_ENTRY", null), TradeErrorCode.TRADE_NOT_FOUND);
        assertCode(() -> images.listTradeImages(bob, trade), TradeErrorCode.TRADE_NOT_FOUND);
        assertThat(images.getJournalStorage(bob).usedBytes()).isZero();
    }

    @Test
    void addTradeImageLink_snapshotLink_isStoredWithoutBytes() {
        var view = images.addTradeImageLink(ada, trade, LINK, "REVIEW", null);

        assertThat(view.kind()).isEqualTo(ImageKind.LINK);
        assertThat(view.externalUrl()).isEqualTo(LINK);
        assertThat(view.contentPath()).isNull();
        assertThat(view.bytes()).isZero();
        assertThat(images.getJournalStorage(ada).usedBytes()).isZero();
    }

    @Test
    void addTradeImageLink_otherUrl_isTradingViewLinkInvalid() {
        assertCode(
                () -> images.addTradeImageLink(ada, trade, "https://example.com/x/1/", "REVIEW", null),
                ImageErrorCode.TRADINGVIEW_LINK_INVALID);
        assertCode(() -> images.addTradeImageLink(ada, trade, LINK, "SOON", null), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void the21stImage_ofATrade_isTradeImageLimit() throws IOException {
        for (var i = 0; i < TradeImage.MAX_PER_TRADE - 1; i++) {
            images.addTradeImageLink(ada, trade, LINK, "AT_ENTRY", null);
        }
        upload("AT_EXIT", null);

        assertCode(
                () -> images.addTradeImageLink(ada, trade, LINK, "AT_ENTRY", null), ImageErrorCode.TRADE_IMAGE_LIMIT);
        assertCode(() -> upload("AT_EXIT", null), ImageErrorCode.TRADE_IMAGE_LIMIT);
        assertThat(images.listTradeImages(ada, trade)).hasSize(TradeImage.MAX_PER_TRADE);
    }

    @Test
    void listTradeImages_byStageThenTime() throws IOException {
        upload("REVIEW", null);
        images.addTradeImageLink(ada, trade, LINK, "BEFORE_ENTRY", null);

        assertThat(images.listTradeImages(ada, trade))
                .extracting(TradeImageView::stage)
                .containsExactly(ImageStage.BEFORE_ENTRY, ImageStage.REVIEW);
    }

    @Test
    void updateTradeImage_changesStageAndCaption_andAnotherMember_isNotFound() {
        var view = images.addTradeImageLink(ada, trade, LINK, "AT_ENTRY", "Old");

        var updated = images.updateTradeImage(ada, view.id(), "AT_EXIT", " ");

        assertThat(updated.stage()).isEqualTo(ImageStage.AT_EXIT);
        assertThat(updated.caption()).isNull();
        assertCode(() -> images.updateTradeImage(bob, view.id(), "AT_EXIT", null), ImageErrorCode.IMAGE_NOT_FOUND);
        assertCode(() -> images.updateTradeImage(ada, view.id(), "NEVER", null), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void getTradeImageContent_ownersFile_isItsBytes_andALinkOrAnotherMember_isNotFound() throws IOException {
        var file = upload("AT_ENTRY", null);
        var link = images.addTradeImageLink(ada, trade, LINK, "AT_ENTRY", null);

        var content = images.getTradeImageContent(ada, file.id());
        try (var in = content.content()) {
            assertThat(in.readAllBytes()).hasSize((int) file.bytes());
        }
        assertThat(content.contentType()).isEqualTo("image/png");
        assertThat(content.size()).isEqualTo(file.bytes());
        assertCode(() -> images.getTradeImageContent(bob, file.id()), ImageErrorCode.IMAGE_NOT_FOUND);
        assertCode(() -> images.getTradeImageContent(ada, link.id()), ImageErrorCode.IMAGE_NOT_FOUND);
        assertCode(() -> images.getTradeImageContent(ada, UUID.randomUUID()), ImageErrorCode.IMAGE_NOT_FOUND);
    }

    @Test
    void getTradeImageContent_fileGoneFromDisk_isNotFound() throws IOException {
        var file = upload("AT_ENTRY", null);
        storage.delete(new StorageKey(store.rows().getFirst().fileKey()));

        assertCode(() -> images.getTradeImageContent(ada, file.id()), ImageErrorCode.IMAGE_NOT_FOUND);
    }

    @Test
    void getTradeImageContent_keyOfAnotherModule_isRefused() {
        var foreign = new TradeImage(
                UUID.randomUUID(),
                ada,
                trade,
                ImageStage.AT_ENTRY,
                "private/identity/2026/x.png",
                null,
                10,
                1,
                1,
                null,
                NOW,
                NOW);
        store.insert(foreign, "test");

        assertCode(() -> images.getTradeImageContent(ada, foreign.id()), StorageErrorCode.STORAGE_KEY_INVALID);
    }

    @Test
    void deleteTradeImage_subtractsTheBytes_andDeletesTheFile() throws IOException {
        var file = upload("AT_ENTRY", null);
        var key = new StorageKey(store.rows().getFirst().fileKey());

        assertCode(() -> images.deleteTradeImage(bob, file.id()), ImageErrorCode.IMAGE_NOT_FOUND);
        images.deleteTradeImage(ada, file.id());

        assertThat(store.rows()).isEmpty();
        assertThat(images.getJournalStorage(ada).usedBytes()).isZero();
        assertThat(storage.exists(key)).isFalse(); // outside a transaction the delete runs at once
        assertCode(() -> images.deleteTradeImage(ada, file.id()), ImageErrorCode.IMAGE_NOT_FOUND);
    }

    @Test
    void cleanup_onTradeDeletion_removesTheTradesImages_bytesAndFiles() throws IOException {
        upload("AT_ENTRY", null);
        images.addTradeImageLink(ada, trade, LINK, "AT_ENTRY", null);
        var other = UUID.randomUUID();
        store.addTrade(ada, other);
        images.addTradeImageLink(ada, other, LINK, "AT_ENTRY", null);
        var key = new StorageKey(store.rows().getFirst().fileKey());
        var cleanup = new TradeImageCleanup(store, store, storage, Clock.fixed(NOW, ZoneOffset.UTC));

        cleanup.deleting(ada, List.of());
        cleanup.deleting(bob, List.of(trade));
        assertThat(store.rows()).hasSize(3);
        cleanup.deleting(ada, List.of(trade));

        assertThat(store.rows())
                .singleElement()
                .satisfies(image -> assertThat(image.tradeId()).isEqualTo(other));
        assertThat(images.getJournalStorage(ada).usedBytes()).isZero();
        assertThat(storage.exists(key)).isFalse();
    }

    @Test
    void erasure_deletesEveryImageAndTheUsage_ofThatMemberOnly() throws IOException {
        upload("AT_ENTRY", null);
        var bobsTrade = UUID.randomUUID();
        store.addTrade(bob, bobsTrade);
        images.addTradeImageLink(bob, bobsTrade, LINK, "AT_ENTRY", null);
        var key = new StorageKey(store.rows().getFirst().fileKey());
        var erasure = new TradeImageErasure(store, store, storage);

        assertThat(erasure.eraseOf(ada)).isEqualTo(1);

        assertThat(store.rows())
                .singleElement()
                .satisfies(image -> assertThat(image.userId()).isEqualTo(bob));
        assertThat(store.used(ada, "journal")).isZero();
        assertThat(storage.exists(key)).isFalse();
        assertThat(erasure.eraseOf(ada)).isZero();
    }

    @Test
    void export_holdsTheMetadataAndKey_ofTheOwnersImages() throws IOException {
        var file = upload("AT_ENTRY", "Entry");
        var bobsTrade = UUID.randomUUID();
        store.addTrade(bob, bobsTrade);
        images.addTradeImageLink(bob, bobsTrade, LINK, "AT_ENTRY", null);

        var exported = new TradeImageExport(store).imagesOf(ada);

        assertThat(exported).singleElement().satisfies(image -> {
            assertThat(image.id()).isEqualTo(file.id());
            assertThat(image.tradeId()).isEqualTo(trade);
            assertThat(image.stage()).isEqualTo(ImageStage.AT_ENTRY);
            assertThat(image.kind()).isEqualTo(ImageKind.FILE);
            assertThat(image.fileKey()).startsWith("private/journal/");
            assertThat(image.bytes()).isEqualTo(file.bytes());
            assertThat(image.caption()).isEqualTo("Entry");
        });
    }

    private TradeImageView upload(String stage, String caption) throws IOException {
        return images.uploadTradeImage(ada, trade, new ByteArrayInputStream(png()), stage, caption);
    }

    private static byte[] png() throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }
}
