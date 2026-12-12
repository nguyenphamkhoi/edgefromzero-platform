package com.edgefromzero.admin.eventhealth.api;

import com.edgefromzero.common.event.DeadLetters;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** The bodies of {@code /api/v1/admin/dead-letters} (ADM-06). */
public final class DeadLetterResponses {

    private DeadLetterResponses() {}

    /** One Dead letter; {@code error} holds at most 500 characters in a listing. */
    public record DeadLetterView(
            UUID id,
            String module,
            UUID eventId,
            String subscriber,
            String eventType,
            DeadLetters.Status status,
            String error,
            boolean sensitive,
            Instant createdAt,
            @Nullable Instant redrivenAt) {

        public static DeadLetterView of(DeadLetters.Item item) {
            return new DeadLetterView(
                    item.id(),
                    item.module(),
                    item.eventId(),
                    item.subscriber(),
                    item.eventType(),
                    item.status(),
                    item.error(),
                    item.sensitive(),
                    item.createdAt(),
                    item.redrivenAt());
        }
    }

    /** One Dead letter with its full error and its envelope (null for a sensitive event). */
    public record DeadLetterDetailView(
            UUID id,
            String module,
            UUID eventId,
            String subscriber,
            String eventType,
            DeadLetters.Status status,
            String error,
            boolean sensitive,
            Instant createdAt,
            @Nullable Instant redrivenAt,
            @Nullable Map<String, Object> envelope) {}

    /** One page, newest first. */
    public record DeadLetterListResponse(List<DeadLetterView> items, int page, int size, long total) {}
}
