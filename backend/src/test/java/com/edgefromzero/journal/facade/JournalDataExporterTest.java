package com.edgefromzero.journal.facade;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JournalDataExporterTest {

    @Test
    void export_anyMember_isTheEmptySectionWithoutFiles() {
        var exporter = new JournalDataExporter();

        var part = exporter.export(UUID.randomUUID());

        assertThat(exporter.section()).isEqualTo("journal");
        assertThat(part.data()).isEqualTo(Map.of("items", List.of()));
        assertThat(part.files()).isEmpty();
    }
}
