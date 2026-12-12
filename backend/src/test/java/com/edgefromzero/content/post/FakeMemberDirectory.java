package com.edgefromzero.content.post;

import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The identity facade as a boundary fake: the Members it knows, and how often it was asked. */
public class FakeMemberDirectory implements MemberDirectory {

    private final Map<UUID, Member> members = new HashMap<>();
    public int calls;

    public void add(UUID id, String handle) {
        members.put(id, new Member(id, handle, "Name " + handle, null, 0, Set.of("MEMBER", "AUTHOR"), null));
    }

    @Override
    public Map<UUID, Member> find(Set<UUID> ids) {
        calls++;
        var result = new HashMap<UUID, Member>();
        ids.forEach(id -> {
            if (members.containsKey(id)) {
                result.put(id, members.get(id));
            }
        });
        return result;
    }

    @Override
    public Map<String, Member> findByHandles(Set<String> handles) {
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
