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
}
