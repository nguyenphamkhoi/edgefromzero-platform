package com.edgefromzero.identity.profile.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.common.storage.AfterCommitDeletion;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.ImageLimits;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.QuotaGuard;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.DisplayName;
import com.edgefromzero.identity.account.domain.Handle;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.profile.domain.Bio;
import com.edgefromzero.identity.profile.domain.ProfileRejectedException;
import com.edgefromzero.identity.profile.domain.TimeZoneId;
import com.edgefromzero.identity.profile.domain.WebsiteUrl;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-11: a member reads and edits their own profile and avatar. There is no id in any path: the account is the token's
 * subject, so another member's profile cannot be reached. Every change publishes {@code identity.user.changed} with the
 * names of the changed fields in the same transaction.
 */
@Service
public class ManageProfile {

    public static final String USER_CHANGED = "identity.user.changed";
    static final long AVATAR_QUOTA_BYTES = 5L * 1024 * 1024;
    static final int AVATAR_EDGE = 256;

    /** Ids and the facts subscribers need: which parts of the account changed. */
    public record UserChanged(UUID userId, List<String> changed) {}

    private final ProfileStore store;
    private final OutboxPublisher outbox;
    private final FileStorage storage;
    private final ImageProcessor images;
    private final Clock clock;

    public ManageProfile(
            ProfileStore store, OutboxPublisher outbox, FileStorage storage, ImageProcessor images, Clock clock) {
        this.store = store;
        this.outbox = outbox;
        this.storage = storage;
        this.images = images;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ProfileView get(UUID userId) {
        var row = store.findLive(userId).orElseThrow(ManageProfile::notFound);
        return ProfileViews.owner(row, store.roleNames(userId));
    }

    @Transactional
    public ProfileView update(UUID userId, ProfileChanges changes) {
        var row = store.findLiveForUpdate(userId).orElseThrow(ManageProfile::notFound);
        var now = clock.instant();
        var changed = new ArrayList<String>();
        var displayName = row.displayName();
        var handle = row.handle();
        var bio = row.bio();
        var website = row.websiteUrl();
        var timeZone = row.timeZone();
        var handleChangedAt = row.handleChangedAt();
        try {
            if (changes.displayName() != null) {
                var next = new DisplayName(changes.displayName()).value();
                if (!next.equals(displayName)) {
                    displayName = next;
                    changed.add("displayName");
                }
            }
            if (changes.handle() != null && !changes.handle().equals(handle)) {
                var next = new Handle(changes.handle()).value();
                if (handleChangedAt != null
                        && now.isBefore(handleChangedAt.plus(ProfileViews.HANDLE_CHANGE_INTERVAL))) {
                    throw new BusinessException(
                            ProfileErrorCode.HANDLE_CHANGE_TOO_SOON, "The handle can be changed once every 30 days.");
                }
                handle = next;
                handleChangedAt = now;
                changed.add("handle");
            }
            if (changes.bio() != null) {
                var next = Bio.parse(changes.bio()).orElse(null);
                if (!Objects.equals(next, bio)) {
                    bio = next;
                    changed.add("bio");
                }
            }
            if (changes.websiteUrl() != null) {
                var next = WebsiteUrl.parse(changes.websiteUrl()).orElse(null);
                if (!Objects.equals(next, website)) {
                    website = next;
                    changed.add("websiteUrl");
                }
            }
            if (changes.timeZone() != null) {
                var next = TimeZoneId.parse(changes.timeZone());
                if (!next.equals(timeZone == null ? TimeZoneId.DEFAULT : timeZone)) {
                    timeZone = next;
                    changed.add("timeZone");
                }
            }
        } catch (RegistrationRejectedException rejected) {
            throw new BusinessException(IdentityErrorCode.of(rejected.problem()), rejected.getMessage());
        } catch (ProfileRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        if (!changed.isEmpty()) {
            try {
                store.update(
                        userId,
                        new ProfileStore.Update(displayName, handle, bio, website, timeZone, handleChangedAt),
                        now);
            } catch (AccountConflictException conflict) {
                throw new BusinessException(IdentityErrorCode.HANDLE_TAKEN, "This handle is taken.");
            }
            publish(userId, changed);
        }
        return get(userId);
    }

    /** Crops to 256x256, re-encodes, stores under {@code public/identity/avatars/}; the old file goes after commit. */
    @Transactional
    public String replaceAvatar(UUID userId, InputStream upload) {
        var row = store.findLiveForUpdate(userId).orElseThrow(ManageProfile::notFound);
        var image = images.process(upload, ImageLimits.standard().cropSquare(AVATAR_EDGE));
        // Avatars are the only identity upload and the old one is replaced, so the bytes in use are nil.
        QuotaGuard.check(0, image.size(), AVATAR_QUOTA_BYTES);
        var year = clock.instant().atZone(ZoneOffset.UTC).getYear();
        var key = new StorageKey("public/identity/avatars/" + year + "/" + Ids.newId() + "."
                + image.format().extension());
        storage.put(key, new ByteArrayInputStream(image.bytes()), image.size());
        try {
            store.setAvatarKey(userId, key.value(), clock.instant());
            publish(userId, List.of("avatar"));
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
        deleteOld(row.avatarKey());
        return key.publicUrl();
    }

    @Transactional
    public void removeAvatar(UUID userId) {
        var row = store.findLiveForUpdate(userId).orElseThrow(ManageProfile::notFound);
        if (row.avatarKey() == null) {
            return;
        }
        store.setAvatarKey(userId, null, clock.instant());
        publish(userId, List.of("avatar"));
        deleteOld(row.avatarKey());
    }

    private void deleteOld(String key) {
        if (key != null) {
            AfterCommitDeletion.delete(storage, StorageKey.parse(key, ProfileViews.KEY_PREFIX));
        }
    }

    private void publish(UUID userId, List<String> changed) {
        outbox.publish(IdentityModuleConfig.SCHEMA, USER_CHANGED, 1, new UserChanged(userId, List.copyOf(changed)));
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Account not found.");
    }
}
