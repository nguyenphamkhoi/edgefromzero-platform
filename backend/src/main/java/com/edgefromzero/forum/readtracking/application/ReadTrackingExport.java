package com.edgefromzero.forum.readtracking.application;

import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The member's read tracking for their data export (IDN-12, decision 33): Visit data ({@code activity}, null when they
 * never pinged a Thread) and Read positions ({@code readThreads}).
 */
@Service
public class ReadTrackingExport {

    private final ReadStateStore states;
    private final MemberActivityStore activity;

    public ReadTrackingExport(ReadStateStore states, MemberActivityStore activity) {
        this.states = states;
        this.activity = activity;
    }

    @Transactional(readOnly = true)
    @Nullable
    public MemberActivityStore.ExportedActivity activityOf(UUID userId) {
        return activity.find(userId).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<ReadStateStore.ExportedReadThread> readThreadsOf(UUID userId) {
        return states.readThreadsOf(userId);
    }
}
