package com.edgefromzero.forum.facade;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ForumDataExporterTest {

    @Test
    void export_anyMember_isTheEmptySectionWithoutFiles() {
        var exporter = new ForumDataExporter();

        var part = exporter.export(UUID.randomUUID());

        assertThat(exporter.section()).isEqualTo("forum");
        assertThat(part.data()).isEqualTo(Map.of("items", List.of()));
        assertThat(part.files()).isEmpty();
    }
}
