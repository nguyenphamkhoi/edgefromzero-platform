package com.edgefromzero.notification;

import com.edgefromzero.identity.facade.MemberContacts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** The identity facade, faked for unit tests: {@code emailsOf} by the given function, {@code verifiedMembers} a list. */
public final class FakeMemberContacts implements MemberContacts {

    /** What {@link #verifiedMembers} pages over. */
    public final List<Contact> verified = new ArrayList<>();

    private final Function<Set<UUID>, Map<UUID, String>> emails;

    private FakeMemberContacts(Function<Set<UUID>, Map<UUID, String>> emails) {
        this.emails = emails;
    }

    public static FakeMemberContacts of(Function<Set<UUID>, Map<UUID, String>> emails) {
        return new FakeMemberContacts(emails);
    }

    @Override
    public Map<UUID, String> emailsOf(Set<UUID> ids) {
        return emails.apply(ids);
    }

    @Override
    public List<Contact> verifiedMembers(UUID afterId, int limit) {
        return verified.stream()
                .sorted(Comparator.comparing(Contact::id))
                .filter(contact -> afterId == null || contact.id().compareTo(afterId) > 0)
                .limit(limit)
                .toList();
    }
}
