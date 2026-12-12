package com.edgefromzero.forum.antispam.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Forum images a member uploaded (FRM-14), for their data export (IDN-12, Phase 2 decision 33): public address,
 * bytes, width, height and upload time, oldest first. The files themselves stay out, as the posts' bodies do.
 */
@Service
public class ForumImageExport {

    private final ForumImageStore store;

    public ForumImageExport(ForumImageStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ForumImageStore.ExportedImage> imagesOf(UUID userId) {
        return store.uploadedBy(userId);
    }
}
