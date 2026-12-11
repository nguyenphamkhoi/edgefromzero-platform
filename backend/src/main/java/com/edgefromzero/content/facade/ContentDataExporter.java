package com.edgefromzero.content.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The content section of a data export (IDN-12): empty until the phase that stores the member's content data fills it. */
@Component
public class ContentDataExporter implements PersonalDataExporter {

    public static final String SECTION = "content";

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.empty();
    }
}
