package com.edgefromzero.journal.review.infrastructure;

import com.edgefromzero.journal.plan.domain.Emotion;
import com.edgefromzero.journal.review.application.TradeReviewStore;
import com.edgefromzero.journal.review.domain.PlanFollowed;
import com.edgefromzero.journal.review.domain.ReviewDetails;
import com.edgefromzero.journal.review.domain.TradeReview;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTradeReviewStore implements TradeReviewStore {

    private static final String COLUMNS = "trade_id, user_id, plan_followed, emotions_after::text AS emotions_after,"
            + " emotion_after_intensity, went_well, lesson, lesson_post_id, reviewed_at, created_at, updated_at";
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcTradeReviewStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<TradeStatus> findTradeStatus(UUID userId, UUID tradeId) {
        return status("", userId, tradeId);
    }

    @Override
    public Optional<TradeStatus> lockTrade(UUID userId, UUID tradeId) {
        return status(" FOR NO KEY UPDATE", userId, tradeId);
    }

    private Optional<TradeStatus> status(String lock, UUID userId, UUID tradeId) {
        return jdbc
                .query(
                        "SELECT status FROM journal.trades WHERE user_id = ? AND id = ?" + lock,
                        (rs, row) -> TradeStatus.valueOf(rs.getString("status")),
                        userId,
                        tradeId)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<TradeReview> find(UUID userId, UUID tradeId) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM journal.trade_reviews WHERE user_id = ? AND trade_id = ?",
                        (rs, row) -> review(rs),
                        userId,
                        tradeId)
                .stream()
                .findFirst();
    }

    @Override
    public void save(TradeReview review) {
        var details = review.details();
        jdbc.update(
                "INSERT INTO journal.trade_reviews (trade_id, user_id, plan_followed, emotions_after,"
                        + " emotion_after_intensity, went_well, lesson, lesson_post_id, reviewed_at, created_at,"
                        + " updated_at) VALUES (?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?)"
                        + " ON CONFLICT (trade_id) DO UPDATE SET plan_followed = EXCLUDED.plan_followed,"
                        + " emotions_after = EXCLUDED.emotions_after,"
                        + " emotion_after_intensity = EXCLUDED.emotion_after_intensity,"
                        + " went_well = EXCLUDED.went_well, lesson = EXCLUDED.lesson,"
                        + " lesson_post_id = EXCLUDED.lesson_post_id, updated_at = EXCLUDED.updated_at"
                        + " WHERE journal.trade_reviews.user_id = EXCLUDED.user_id",
                review.tradeId(),
                review.userId(),
                details.planFollowed().name(),
                json(details.emotionsAfter().stream().map(Emotion::name).toList()),
                details.emotionAfterIntensity(),
                details.wentWell(),
                details.lesson(),
                details.lessonPostId(),
                Timestamp.from(review.reviewedAt()),
                Timestamp.from(review.createdAt()),
                Timestamp.from(review.updatedAt()));
    }

    @Override
    public Set<UUID> reviewedAmong(UUID userId, Collection<UUID> tradeIds) {
        if (tradeIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT trade_id FROM journal.trade_reviews WHERE user_id = ? AND trade_id = ANY (?)");
                    statement.setObject(1, userId);
                    statement.setArray(2, connection.createArrayOf("uuid", tradeIds.toArray()));
                    return statement;
                },
                (rs, row) -> rs.getObject("trade_id", UUID.class)));
    }

    @Override
    public List<TradeReview> findAllOf(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trade_reviews WHERE user_id = ? ORDER BY reviewed_at, trade_id",
                (rs, row) -> review(rs),
                userId);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        return jdbc.update("DELETE FROM journal.trade_reviews WHERE user_id = ?", userId);
    }

    private TradeReview review(ResultSet rs) throws SQLException {
        return new TradeReview(
                rs.getObject("trade_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                new ReviewDetails(
                        PlanFollowed.valueOf(rs.getString("plan_followed")),
                        strings(rs.getString("emotions_after")).stream()
                                .map(Emotion::valueOf)
                                .toList(),
                        rs.getObject("emotion_after_intensity", Integer.class),
                        rs.getString("went_well"),
                        rs.getString("lesson"),
                        rs.getObject("lesson_post_id", UUID.class)),
                rs.getTimestamp("reviewed_at").toInstant(),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private String json(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A review list could not be written as JSON", e);
        }
    }

    private List<String> strings(String json) {
        try {
            return objectMapper.readValue(json, STRINGS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable list of a stored review", e);
        }
    }
}
