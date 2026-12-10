package com.edgefromzero.forum.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The forum section of a data export (IDN-12): empty until the phase that stores the member's forum data fills it. */
@Component
public class ForumDataExporter implements PersonalDataExporter {

    public static final String SECTION = "forum";

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.empty();
    }
}
