package com.edgefromzero.identity.dataexport.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.dataexport.domain.DataExport;
import com.edgefromzero.identity.dataexport.domain.ExportRules;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-12: a member asks for an export, or lists their own. The account is always the token's subject. The request
 * locks the account's row first, so two parallel requests cannot both pass the 24-hour check.
 */
@Service
public class RequestExport {

    static final int LIST_LIMIT = 10;

    /** What a request answers: the new row's id and its status. */
    public record Requested(UUID id, ExportStatus status) {}

    private final ExportStore store;
    private final Clock clock;

    public RequestExport(ExportStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Transactional
    public Requested request(UUID userId) {
        var now = clock.instant();
        if (!store.lockLiveAccount(userId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "Account not found.");
        }
        if (store.lastCountedRequestAt(userId)
                .filter(last -> ExportRules.tooSoon(last, now))
                .isPresent()) {
            throw new BusinessException(
                    ExportErrorCode.EXPORT_TOO_SOON, "You can request one data export every 24 hours.");
        }
        var id = Ids.newId();
        store.insertRequested(id, userId, now);
        return new Requested(id, ExportStatus.REQUESTED);
    }

    /** The account's own exports, newest first, at most ten. */
    @Transactional(readOnly = true)
    public List<DataExport> mine(UUID userId) {
        return store.newest(userId, LIST_LIMIT);
    }
}
