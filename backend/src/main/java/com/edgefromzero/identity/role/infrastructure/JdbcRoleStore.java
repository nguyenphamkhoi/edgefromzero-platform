package com.edgefromzero.identity.role.infrastructure;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.role.application.RoleStore;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRoleStore implements RoleStore {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    JdbcRoleStore(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public Optional<LiveAccount> findLive(UUID userId) {
        return jdbc
                .query(
                        "SELECT id, handle FROM identity.users WHERE id = ? AND status <> 'DELETED'",
                        (rs, row) -> new LiveAccount(rs.getObject("id", UUID.class), rs.getString("handle")),
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public Set<Role> rolesOf(UUID userId) {
        var roles = EnumSet.noneOf(Role.class);
        jdbc.query(
                "SELECT role FROM identity.user_roles WHERE user_id = ?",
                rs -> {
                    roles.add(Role.valueOf(rs.getString(1)));
                },
                userId);
        return roles;
    }

    @Override
    public void lockAdministratorRows() {
        jdbc.queryForList(
                "SELECT user_id FROM identity.user_roles WHERE role = 'ADMIN' ORDER BY user_id FOR UPDATE", UUID.class);
    }

    @Override
    public int countLiveAdministrators() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM identity.user_roles r JOIN identity.users u ON u.id = r.user_id"
                        + " WHERE r.role = 'ADMIN' AND u.status NOT IN ('DELETED', 'DELETION_SCHEDULED')",
                Integer.class);
    }

    @Override
    public void replaceRoles(UUID userId, Set<Role> from, Set<Role> to, String actor) {
        var now = Timestamp.from(clock.instant());
        for (var role : from) {
            if (!to.contains(role)) {
                jdbc.update("DELETE FROM identity.user_roles WHERE user_id = ? AND role = ?", userId, role.name());
            }
        }
        for (var role : to) {
            if (!from.contains(role)) {
                jdbc.update(
                        "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                        userId,
                        role.name(),
                        now);
            }
        }
        jdbc.update(
                "UPDATE identity.users SET updated_at = ?, updated_by = ?, version = version + 1 WHERE id = ?",
                now,
                actor,
                userId);
    }
}
