package com.edgefromzero.forum.category;

import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The identity facade as a boundary fake: the Members it knows. */
public class FakeMemberDirectory implements MemberDirectory {

    private final Map<UUID, Member> members = new HashMap<>();

    public void add(UUID id, String handle) {
        members.put(id, new Member(id, handle, "Name " + handle, null, 0, Set.of("MEMBER", "ADMIN"), null));
    }

    public void put(Member member) {
        members.put(member.id(), member);
    }

    /** How many times {@link #find} was called. */
    public int calls;

    @Override
    public Map<UUID, Member> find(Set<UUID> ids) {
        calls++;
        var result = new HashMap<UUID, Member>();
        ids.stream().filter(members::containsKey).forEach(id -> result.put(id, members.get(id)));
        return result;
    }

    /** How many times {@link #findByHandles} was called, and the handles of the last call. */
    public int handleCalls;

    public Set<String> lastHandles = Set.of();

    @Override
    public Map<String, Member> findByHandles(Set<String> handles) {
        handleCalls++;
        lastHandles = Set.copyOf(handles);
        if (handles.size() > MAX_IDS) {
            throw new IllegalArgumentException("too many handles");
        }
        var result = new HashMap<String, Member>();
        members.values().stream()
                .filter(member -> handles.contains(member.handle()))
                .forEach(member -> result.put(member.handle(), member));
        return result;
    }

    @Override
    public Set<UUID> staffWith(String role) {
        var staff = new java.util.HashSet<UUID>();
        members.values().stream()
                .filter(member -> member.roles().contains(role))
                .forEach(member -> staff.add(member.id()));
        return staff;
    }
}
