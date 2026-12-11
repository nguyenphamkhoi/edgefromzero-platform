package com.edgefromzero.identity.profile.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.storage.StorageErrorCode;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.profile.FakeProfileStore;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class ManageProfileTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @TempDir
    Path root;

    private final FakeProfileStore store = new FakeProfileStore();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private LocalDiskFileStorage storage;
    private ManageProfile profile;
    private UUID bob;

    @BeforeEach
    void setUp() {
        storage = new LocalDiskFileStorage(root);
        profile = new ManageProfile(store, outbox, storage, new ImageProcessor(), Clock.fixed(NOW, ZoneOffset.UTC));
        bob = store.add("bob", NOW.minusSeconds(86400), null, "MEMBER");
    }

    private static byte[] png(int width, int height) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private void expectChanged(String... fields) {
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), payload.capture());
        assertThat(((ManageProfile.UserChanged) payload.getValue()).changed()).containsExactly(fields);
    }

    @Test
    void get_returnsTheOwnerView_withDefaultTimeZoneAndNoAvatar() {
        var view = profile.get(bob);

        assertThat(view.handle()).isEqualTo("bob");
        assertThat(view.timeZone()).isEqualTo("UTC");
        assertThat(view.avatarUrl()).isNull();
        assertThat(view.handleChangeableAt()).isNull();
        assertThat(view.roles()).containsExactly("MEMBER");
        assertThat(view.email()).isEqualTo("bob@example.com");
    }

    @Test
    void get_unknownAccount_isNotFound() {
        assertThatThrownBy(() -> profile.get(UUID.randomUUID()))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    @Test
    void update_everyField_storesThemAndPublishesTheChangedNames() {
        var view = profile.update(
                bob, new ProfileChanges(" Bob B ", "bobby", "Hi\u0000 there", "https://example.com", "Europe/Berlin"));

        assertThat(view.displayName()).isEqualTo("Bob B");
        assertThat(view.handle()).isEqualTo("bobby");
        assertThat(view.bio()).isEqualTo("Hi there");
        assertThat(view.websiteUrl()).isEqualTo("https://example.com");
        assertThat(view.timeZone()).isEqualTo("Europe/Berlin");
        assertThat(view.handleChangeableAt()).isEqualTo(NOW.plusSeconds(30L * 86400));
        expectChanged("displayName", "handle", "bio", "websiteUrl", "timeZone");
    }

    @Test
    void update_blankBioAndWebsite_clearThem() {
        profile.update(bob, new ProfileChanges(null, null, "x", "https://example.com", null));

        var view = profile.update(bob, new ProfileChanges(null, null, " ", "", null));

        assertThat(view.bio()).isNull();
        assertThat(view.websiteUrl()).isNull();
    }

    @Test
    void update_sameValues_changesNothingAndPublishesNothing() {
        profile.update(bob, new ProfileChanges("Name of bob", "bob", null, null, "UTC"));

        verifyNoInteractions(outbox);
    }

    @Test
    void update_invalidValues_areValidationOrHandleErrors() {
        assertCode(new ProfileChanges("", null, null, null, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(new ProfileChanges("<b>", null, null, null, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(new ProfileChanges(null, "Bad Handle", null, null, null), IdentityErrorCode.HANDLE_INVALID);
        assertCode(new ProfileChanges(null, "admin", null, null, null), IdentityErrorCode.HANDLE_RESERVED);
        assertCode(new ProfileChanges(null, null, "a".repeat(301), null, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(new ProfileChanges(null, null, null, "javascript:x", null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(new ProfileChanges(null, null, null, null, "+02:00"), CommonErrorCode.VALIDATION_FAILED);
        verifyNoInteractions(outbox);
    }

    private void assertCode(ProfileChanges changes, com.edgefromzero.common.error.ErrorCode code) {
        assertThatThrownBy(() -> profile.update(bob, changes))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void update_handleOfAnotherAccount_isHandleTaken() {
        store.add("alice", NOW.minusSeconds(100), null, "MEMBER");

        assertCode(new ProfileChanges(null, "alice", null, null, null), IdentityErrorCode.HANDLE_TAKEN);
        verifyNoInteractions(outbox);
    }

    @Test
    void update_handleChangedWithin30Days_isTooSoon() {
        var recent = store.add("carol", NOW.minusSeconds(999999), NOW.minusSeconds(29L * 86400), "MEMBER");

        assertThatThrownBy(() -> profile.update(recent, new ProfileChanges(null, "carla", null, null, null)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ProfileErrorCode.HANDLE_CHANGE_TOO_SOON));
    }

    @Test
    void update_handleChangedMoreThan30DaysAgo_isAllowedAndOldHandleIsFree() {
        var old = store.add("dave", NOW.minusSeconds(99999999), NOW.minusSeconds(31L * 86400), "MEMBER");

        profile.update(old, new ProfileChanges(null, "david", null, null, null));
        var other = store.add("erin", NOW.minusSeconds(10), null, "MEMBER");
        var view = profile.update(other, new ProfileChanges(null, "dave", null, null, null));

        assertThat(view.handle()).isEqualTo("dave");
        assertThat(store.row(old).handleChangedAt()).isEqualTo(NOW);
    }

    @Test
    void replaceAvatar_wideImage_isCroppedTo256AndStoredPublicly() throws Exception {
        var url = profile.replaceAvatar(bob, new ByteArrayInputStream(png(600, 300)));

        assertThat(url).startsWith("/media/identity/avatars/2026/").endsWith(".png");
        var key = StorageKey.parse(store.row(bob).avatarKey(), "identity");
        assertThat(key.value()).startsWith("public/identity/avatars/2026/");
        var image = ImageIO.read(storage.open(key));
        assertThat(image.getWidth()).isEqualTo(256);
        assertThat(image.getHeight()).isEqualTo(256);
        assertThat(profile.get(bob).avatarUrl()).isEqualTo(url);
        expectChanged("avatar");
    }

    @Test
    void replaceAvatar_again_deletesTheOldFile() throws Exception {
        profile.replaceAvatar(bob, new ByteArrayInputStream(png(300, 300)));
        var first = StorageKey.parse(store.row(bob).avatarKey(), "identity");

        profile.replaceAvatar(bob, new ByteArrayInputStream(png(300, 300)));

        assertThat(storage.exists(first)).isFalse();
        assertThat(storage.exists(StorageKey.parse(store.row(bob).avatarKey(), "identity")))
                .isTrue();
    }

    @Test
    void replaceAvatar_notAnImage_isImageInvalidAndStoresNothing() {
        assertThatThrownBy(() -> profile.replaceAvatar(bob, new ByteArrayInputStream("hello".getBytes())))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(StorageErrorCode.IMAGE_INVALID));
        assertThat(store.row(bob).avatarKey()).isNull();
        verifyNoInteractions(outbox);
    }

    @Test
    void replaceAvatar_largerThan10Megabytes_isImageTooLarge() {
        var big = new ByteArrayInputStream(new byte[10 * 1024 * 1024 + 1]);

        assertThatThrownBy(() -> profile.replaceAvatar(bob, big))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(StorageErrorCode.IMAGE_TOO_LARGE));
    }

    @Test
    void removeAvatar_deletesTheFileAndPublishes_andIsIdempotent() throws Exception {
        profile.replaceAvatar(bob, new ByteArrayInputStream(png(100, 100)));
        var key = StorageKey.parse(store.row(bob).avatarKey(), "identity");

        profile.removeAvatar(bob);
        profile.removeAvatar(bob);

        assertThat(store.row(bob).avatarKey()).isNull();
        assertThat(storage.exists(key)).isFalse();
        verify(outbox, org.mockito.Mockito.times(2)).publish(any(), any(), eq(1), any());
    }

    @Test
    void publicProfiles_byHandle_showsPublicFieldsAndSortedRoles() {
        var admin = store.add("root", NOW, null, "MEMBER", "ADMIN");
        var view = new PublicProfiles(store).byHandle("root");

        assertThat(view.handle()).isEqualTo("root");
        assertThat(view.roles()).isEqualTo(List.of("ADMIN", "MEMBER"));
        assertThat(view.joinedAt()).isEqualTo(NOW);
        assertThat(admin).isNotNull();
    }

    @Test
    void publicProfiles_unknownOrDeleted_isNotFound() {
        store.markDeleted(bob);
        var profiles = new PublicProfiles(store);

        for (var handle : List.of("bob", "nobody")) {
            assertThatThrownBy(() -> profiles.byHandle(handle))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
        }
    }
}
