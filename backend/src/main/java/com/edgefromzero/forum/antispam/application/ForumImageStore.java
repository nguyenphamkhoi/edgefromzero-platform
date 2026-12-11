package com.edgefromzero.forum.antispam.application;

import com.edgefromzero.forum.antispam.application.PostingStore.Counted;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The rows of {@code forum.images} (FRM-14): one per Forum image a Member uploaded. */
public interface ForumImageStore {

    void insert(ForumImage image);

    /** The bytes the Member's Forum images use: the quota's "used" (ADR 0010). */
    long usedBytes(UUID userId);

    /** How many images the Member uploaded at or after {@code since}, and the oldest of them. */
    Counted uploadedSince(UUID userId, Instant since);

    /** Which of {@code keys} are images the Member uploaded. */
    Set<String> ownedBy(UUID userId, Set<String> keys);

    /** The Member's Forum images, oldest first, for their data export (IDN-12). */
    List<ExportedImage> uploadedBy(UUID userId);

    /** Deletes the Member's rows (their account was deleted, IDN-13); returns how many. */
    int deleteOfUser(UUID userId);

    /** A Forum image row; {@code fileKey} is {@code public/forum/<yyyy>/<uuid>.png|jpg}. */
    record ForumImage(UUID id, UUID userId, String fileKey, long bytes, int width, int height, Instant createdAt) {}

    /** A Forum image in the data export: its public address ({@code /media/forum/…}), size and upload time. */
    record ExportedImage(String url, long bytes, int width, int height, Instant createdAt) {}
}
