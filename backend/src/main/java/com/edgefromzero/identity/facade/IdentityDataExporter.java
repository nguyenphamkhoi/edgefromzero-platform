package com.edgefromzero.identity.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.dataexport.application.AccountDataReader;
import com.edgefromzero.identity.dataexport.application.DataExportEvents;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The identity section of a data export (IDN-12): the account's fields, roles, sessions with IP and device, the earlier
 * export requests and the avatar file. Never a password hash, token, TOTP secret or recovery code.
 */
@Component
public class IdentityDataExporter implements PersonalDataExporter {

    public static final String SECTION = "identity";

    private final AccountDataReader reader;

    IdentityDataExporter(AccountDataReader reader) {
        this.reader = reader;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        var read = reader.read(userId).orElse(null);
        if (read == null) {
            return ExportPart.empty();
        }
        var files = read.avatarKey() == null
                ? List.<StorageKey>of()
                : List.of(StorageKey.parse(read.avatarKey(), DataExportEvents.KEY_PREFIX));
        return new ExportPart(read.data(), files);
    }
}
