package com.edgefromzero.forum.report.application;

import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;

/** {@link MemberDirectory#find} over any number of ids, in calls of at most {@link MemberDirectory#MAX_IDS}. */
final class Members {

    private Members() {}

    static Map<UUID, MemberDirectory.Member> find(MemberDirectory directory, Collection<UUID> ids) {
        var unique = new ArrayList<>(new LinkedHashSet<>(ids));
        unique.removeIf(java.util.Objects::isNull);
        var found = new HashMap<UUID, MemberDirectory.Member>();
        for (var from = 0; from < unique.size(); from += MemberDirectory.MAX_IDS) {
            var chunk = unique.subList(from, Math.min(from + MemberDirectory.MAX_IDS, unique.size()));
            found.putAll(directory.find(java.util.Set.copyOf(chunk)));
        }
        return found;
    }
}
