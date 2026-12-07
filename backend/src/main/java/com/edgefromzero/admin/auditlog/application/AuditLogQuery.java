package com.edgefromzero.admin.auditlog.application;

import com.edgefromzero.admin.auditlog.domain.AuditRecord;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the audit log, newest first (ADM-02). */
@Service
public class AuditLogQuery {

    public static final int MAX_SIZE = 100;

    public record Page(List<AuditRecord> items, int page, int size, long total) {}

    private final AuditLogStore store;

    public AuditLogQuery(AuditLogStore store) {
        this.store = store;
    }

    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Transactional(readOnly = true)
    public Page search(AuditLogStore.Filter filter, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 100.");
        }
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "from must not be after to.");
        }
        return new Page(store.find(filter, page, size), page, size, store.count(filter));
    }
}
