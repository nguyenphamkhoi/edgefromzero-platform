package com.edgefromzero.forum.thread.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The member's Threads for their data export (IDN-12, decision 33): number, title, Category, body text, creation. */
@Service
public class ThreadExport {

    private final ThreadStore threads;

    public ThreadExport(ThreadStore threads) {
        this.threads = threads;
    }

    @Transactional(readOnly = true)
    public List<ThreadStore.ExportedThread> threadsOf(UUID userId) {
        return threads.authoredBy(userId);
    }
}
