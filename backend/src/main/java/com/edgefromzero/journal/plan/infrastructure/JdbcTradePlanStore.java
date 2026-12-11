package com.edgefromzero.journal.plan.infrastructure;

import com.edgefromzero.journal.plan.application.TradePlanStore;
import com.edgefromzero.journal.plan.domain.ChecklistAnswer;
import com.edgefromzero.journal.plan.domain.Emotion;
import com.edgefromzero.journal.plan.domain.PlanDetails;
import com.edgefromzero.journal.plan.domain.TradePlan;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTradePlanStore implements TradePlanStore {

    private static final String COLUMNS = "trade_id, user_id, thesis, confluences::text AS confluences, htf_context,"
            + " rationale, invalidation, confidence, emotions_before::text AS emotions_before,"
            + " emotion_before_intensity, created_at, updated_at";
    private static final String ANSWER_COLUMNS = "trade_id, item_key, item_text, answer";
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcTradePlanStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<PlannedTrade> findTrade(UUID userId, UUID tradeId) {
        return trade("", userId, tradeId);
    }

    @Override
    public Optional<PlannedTrade> lockTrade(UUID userId, UUID tradeId) {
        return trade(" FOR UPDATE", userId, tradeId);
    }

    private Optional<PlannedTrade> trade(String lock, UUID userId, UUID tradeId) {
        return jdbc
                .query(
                        "SELECT setup_id FROM journal.trades WHERE user_id = ? AND id = ?" + lock,
                        (rs, row) -> new PlannedTrade(rs.getObject("setup_id", UUID.class)),
                        userId,
                        tradeId)
                .stream()
                .findFirst();
    }

    @Override
    public void changeSetup(UUID userId, UUID tradeId, UUID setupId, Instant now, String actor) {
        jdbc.update(
                "UPDATE journal.trades SET setup_id = ?, updated_at = ?, updated_by = ?, version = version + 1"
                        + " WHERE user_id = ? AND id = ?",
                setupId,
                Timestamp.from(now),
                actor,
                userId,
                tradeId);
    }

    @Override
    public Optional<TradePlan> find(UUID userId, UUID tradeId) {
        var rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trade_plans WHERE user_id = ? AND trade_id = ?",
                (rs, row) -> new Row(rs, this),
                userId,
                tradeId);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        var answers = new HashMap<UUID, List<ChecklistAnswer>>();
        jdbc.query(
                "SELECT " + ANSWER_COLUMNS + " FROM journal.trade_checklist_answers WHERE user_id = ? AND trade_id = ?"
                        + " ORDER BY position",
                rs -> {
                    collect(answers, rs);
                },
                userId,
                tradeId);
        return Optional.of(rows.get(0).plan(answers));
    }

    @Override
    public void save(TradePlan plan) {
        var details = plan.details();
        jdbc.update(
                "INSERT INTO journal.trade_plans (trade_id, user_id, thesis, confluences, htf_context, rationale,"
                        + " invalidation, confidence, emotions_before, emotion_before_intensity, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?::jsonb, ?, ?, ?)"
                        + " ON CONFLICT (trade_id) DO UPDATE SET thesis = EXCLUDED.thesis,"
                        + " confluences = EXCLUDED.confluences, htf_context = EXCLUDED.htf_context,"
                        + " rationale = EXCLUDED.rationale, invalidation = EXCLUDED.invalidation,"
                        + " confidence = EXCLUDED.confidence, emotions_before = EXCLUDED.emotions_before,"
                        + " emotion_before_intensity = EXCLUDED.emotion_before_intensity,"
                        + " updated_at = EXCLUDED.updated_at"
                        + " WHERE journal.trade_plans.user_id = EXCLUDED.user_id",
                plan.tradeId(),
                plan.userId(),
                details.thesis(),
                json(details.confluences()),
                details.htfContext(),
                details.rationale(),
                details.invalidation(),
                details.confidence(),
                json(details.emotionsBefore().stream().map(Emotion::name).toList()),
                details.emotionBeforeIntensity(),
                Timestamp.from(plan.createdAt()),
                Timestamp.from(plan.updatedAt()));
        jdbc.update(
                "DELETE FROM journal.trade_checklist_answers WHERE user_id = ? AND trade_id = ?",
                plan.userId(),
                plan.tradeId());
        var checklist = details.checklist();
        var rows = new ArrayList<Object[]>(checklist.size());
        for (var i = 0; i < checklist.size(); i++) {
            var answer = checklist.get(i);
            rows.add(new Object[] {
                plan.tradeId(),
                answer.itemKey(),
                plan.userId(),
                i,
                answer.itemText(),
                answer.answer().name(),
                Timestamp.from(plan.updatedAt())
            });
        }
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(
                    "INSERT INTO journal.trade_checklist_answers (trade_id, item_key, user_id, position, item_text,"
                            + " answer, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    rows);
        }
    }

    @Override
    public List<TradePlan> findAllOf(UUID userId) {
        var rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trade_plans WHERE user_id = ? ORDER BY created_at, trade_id",
                (rs, row) -> new Row(rs, this),
                userId);
        var answers = new HashMap<UUID, List<ChecklistAnswer>>();
        jdbc.query(
                "SELECT " + ANSWER_COLUMNS + " FROM journal.trade_checklist_answers WHERE user_id = ?"
                        + " ORDER BY trade_id, position",
                rs -> {
                    collect(answers, rs);
                },
                userId);
        return rows.stream().map(row -> row.plan(answers)).toList();
    }

    @Override
    public Set<UUID> tradesWithPlan(UUID userId, Collection<UUID> tradeIds) {
        if (tradeIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT trade_id FROM journal.trade_plans WHERE user_id = ? AND trade_id = ANY (?)");
                    statement.setObject(1, userId);
                    statement.setArray(2, connection.createArrayOf("uuid", tradeIds.toArray()));
                    return statement;
                },
                (rs, row) -> rs.getObject("trade_id", UUID.class)));
    }

    @Override
    public int deleteAllOf(UUID userId) {
        jdbc.update("DELETE FROM journal.trade_checklist_answers WHERE user_id = ?", userId);
        return jdbc.update("DELETE FROM journal.trade_plans WHERE user_id = ?", userId);
    }

    private static void collect(Map<UUID, List<ChecklistAnswer>> answers, ResultSet rs) throws SQLException {
        answers.computeIfAbsent(rs.getObject("trade_id", UUID.class), key -> new ArrayList<>())
                .add(new ChecklistAnswer(
                        rs.getString("item_key"),
                        rs.getString("item_text"),
                        ChecklistAnswer.Answer.valueOf(rs.getString("answer"))));
    }

    private String json(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A plan list could not be written as JSON", e);
        }
    }

    private List<String> strings(String json) {
        try {
            return objectMapper.readValue(json, STRINGS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable list of a stored plan", e);
        }
    }

    /** One {@code trade_plans} row, read before its checklist answers. */
    private record Row(UUID tradeId, UUID userId, PlanDetails details, Instant createdAt, Instant updatedAt) {

        Row(ResultSet rs, JdbcTradePlanStore store) throws SQLException {
            this(
                    rs.getObject("trade_id", UUID.class),
                    rs.getObject("user_id", UUID.class),
                    new PlanDetails(
                            rs.getString("thesis"),
                            store.strings(rs.getString("confluences")),
                            rs.getString("htf_context"),
                            rs.getString("rationale"),
                            rs.getString("invalidation"),
                            rs.getObject("confidence", Integer.class),
                            store.strings(rs.getString("emotions_before")).stream()
                                    .map(Emotion::valueOf)
                                    .toList(),
                            rs.getObject("emotion_before_intensity", Integer.class),
                            List.of()),
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getTimestamp("updated_at").toInstant());
        }

        TradePlan plan(Map<UUID, List<ChecklistAnswer>> answers) {
            var d = details;
            var withAnswers = new PlanDetails(
                    d.thesis(),
                    d.confluences(),
                    d.htfContext(),
                    d.rationale(),
                    d.invalidation(),
                    d.confidence(),
                    d.emotionsBefore(),
                    d.emotionBeforeIntensity(),
                    answers.getOrDefault(tradeId, List.of()));
            return new TradePlan(tradeId, userId, withAnswers, createdAt, updatedAt);
        }
    }
}
