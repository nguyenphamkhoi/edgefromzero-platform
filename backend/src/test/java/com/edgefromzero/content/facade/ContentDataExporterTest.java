package com.edgefromzero.content.facade;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ContentDataExporterTest {

    @Test
    void export_anyMember_isTheEmptySectionWithoutFiles() {
        var exporter = new ContentDataExporter();

        var part = exporter.export(UUID.randomUUID());

        assertThat(exporter.section()).isEqualTo("content");
        assertThat(part.data()).isEqualTo(Map.of("items", List.of()));
        assertThat(part.files()).isEmpty();
    }
}
