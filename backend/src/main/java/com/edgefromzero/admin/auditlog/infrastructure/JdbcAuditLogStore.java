package com.edgefromzero.admin.auditlog.infrastructure;

import com.edgefromzero.admin.auditlog.application.AuditLogStore;
import com.edgefromzero.admin.auditlog.domain.AuditRecord;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAuditLogStore implements AuditLogStore {

    private static final String COLUMNS =
            "id, event_id, occurred_at, actor_id, actor_label, action, target_type, target_id, ip,"
                    + " before::text AS before, after::text AS after, module";

    private final JdbcTemplate jdbc;

    JdbcAuditLogStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insertIfAbsent(AuditRecord r) {
        jdbc.update(
                "INSERT INTO admin.audit_log (id, event_id, occurred_at, actor_id, actor_label, action, target_type,"
                        + " target_id, ip, before, after, module)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?)"
                        + " ON CONFLICT ON CONSTRAINT audit_log_event_uq DO NOTHING",
                r.id(),
                r.eventId(),
                Timestamp.from(r.occurredAt()),
                r.actorId(),
                r.actorLabel(),
                r.action(),
                r.targetType(),
                r.targetId(),
                r.ip(),
                r.before(),
                r.after(),
                r.module());
    }

    @Override
    public List<AuditRecord> find(Filter filter, int page, int size) {
        var args = new ArrayList<Object>();
        var where = where(filter, args);
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM admin.audit_log" + where
                        + " ORDER BY occurred_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, row) -> new AuditRecord(
                        rs.getObject("id", UUID.class),
                        rs.getObject("event_id", UUID.class),
                        rs.getTimestamp("occurred_at").toInstant(),
                        rs.getObject("actor_id", UUID.class),
                        rs.getString("actor_label"),
                        rs.getString("action"),
                        rs.getString("target_type"),
                        rs.getString("target_id"),
                        rs.getString("ip"),
                        rs.getString("before"),
                        rs.getString("after"),
                        rs.getString("module")),
                args.toArray());
    }

    @Override
    public long count(Filter filter) {
        var args = new ArrayList<Object>();
        var where = where(filter, args);
        return jdbc.queryForObject("SELECT count(*) FROM admin.audit_log" + where, Long.class, args.toArray());
    }

    @Override
    public int deleteOlderThan(Instant cutoff, int batch) {
        return jdbc.update(
                "DELETE FROM admin.audit_log WHERE id IN"
                        + " (SELECT id FROM admin.audit_log WHERE occurred_at < ? LIMIT ?)",
                Timestamp.from(cutoff),
                batch);
    }

    private static String where(Filter f, List<Object> args) {
        var clauses = new ArrayList<String>();
        if (f.actorId() != null) {
            clauses.add("actor_id = ?");
            args.add(f.actorId());
        }
        if (f.action() != null) {
            clauses.add("action = ?");
            args.add(f.action());
        }
        if (f.targetType() != null) {
            clauses.add("target_type = ?");
            args.add(f.targetType());
        }
        if (f.targetId() != null) {
            clauses.add("target_id = ?");
            args.add(f.targetId());
        }
        if (f.from() != null) {
            clauses.add("occurred_at >= ?");
            args.add(Timestamp.from(f.from()));
        }
        if (f.to() != null) {
            clauses.add("occurred_at <= ?");
            args.add(Timestamp.from(f.to()));
        }
        return clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
    }
}
