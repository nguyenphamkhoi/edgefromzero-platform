package com.edgefromzero.content.progress.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Reading progress part of an account deletion (CMS-14, Phase 2 decision 33): the Member's rows are deleted. Runs in
 * the {@code content.account-deletion} subscriber's transaction with its inbox row, so a second delivery does nothing.
 */
@Service
public class ReadingProgressErasure {

    private final ReadingProgressStore store;

    public ReadingProgressErasure(ReadingProgressStore store) {
        this.store = store;
    }

    @Transactional
    public int eraseMember(UUID member) {
        return store.deleteOf(member);
    }
}
