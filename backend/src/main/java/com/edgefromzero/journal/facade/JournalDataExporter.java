package com.edgefromzero.journal.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The journal section of a data export (IDN-12): empty until the phase that stores the member's journal data fills it. */
@Component
public class JournalDataExporter implements PersonalDataExporter {

    public static final String SECTION = "journal";

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.empty();
    }
}
