package com.edgefromzero.common.storage;

import java.util.UUID;

/** Implemented by each module that stores files: the bytes one member already uses in that module. */
public interface StorageQuota {

    long used(UUID userId, String module);
}
