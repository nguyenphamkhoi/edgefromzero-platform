package com.edgefromzero.identity.role;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.role.application.RoleStore;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory {@link RoleStore} for tests that do not need PostgreSQL. */
public class FakeRoleStore implements RoleStore {

    private final Map<UUID, String> handles = new HashMap<>();
    private final Map<UUID, Set<Role>> roles = new HashMap<>();
    public int locks;

    public UUID add(String handle, Role... held) {
        var id = UUID.randomUUID();
        handles.put(id, handle);
        var set = EnumSet.noneOf(Role.class);
        set.addAll(Set.of(held));
        roles.put(id, set);
        return id;
    }

    public void clear() {
        handles.clear();
        roles.clear();
        locks = 0;
    }

    public Set<Role> held(UUID id) {
        return roles.get(id);
    }

    @Override
    public Optional<LiveAccount> findLive(UUID userId) {
        return handles.containsKey(userId)
                ? Optional.of(new LiveAccount(userId, handles.get(userId)))
                : Optional.empty();
    }

    @Override
    public Set<Role> rolesOf(UUID userId) {
        var copy = EnumSet.noneOf(Role.class);
        copy.addAll(roles.get(userId));
        return copy;
    }

    @Override
    public void lockAdministratorRows() {
        locks++;
    }

    @Override
    public int countLiveAdministrators() {
        return (int) roles.values().stream().filter(r -> r.contains(Role.ADMIN)).count();
    }

    @Override
    public void replaceRoles(UUID userId, Set<Role> from, Set<Role> to, String actor) {
        var copy = EnumSet.noneOf(Role.class);
        copy.addAll(to);
        roles.put(userId, copy);
    }
}
