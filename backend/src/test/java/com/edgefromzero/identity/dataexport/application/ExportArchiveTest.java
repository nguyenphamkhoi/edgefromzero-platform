package com.edgefromzero.identity.dataexport.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExportArchiveTest {

    private static final UUID USER = UUID.randomUUID();

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @TempDir
    Path dir;

    private static PersonalDataExporter exporter(String section, ExportPart part) {
        return new PersonalDataExporter() {
            @Override
            public String section() {
                return section;
            }

            @Override
            public ExportPart export(UUID userId) {
                return part;
            }
        };
    }

    @Test
    void write_sectionsAndUploads_becomeJsonFilesAndFilesEntries() throws IOException {
        var storage = new LocalDiskFileStorage(dir.resolve("root"));
        var avatar = new StorageKey("public/identity/avatars/2026/a1.png");
        storage.put(avatar, new ByteArrayInputStream("png".getBytes(StandardCharsets.UTF_8)), 3);
        var archive = new ExportArchive(
                List.of(
                        exporter("notification", ExportPart.of(Map.of("emailDeliveries", List.of()))),
                        exporter("identity", new ExportPart(Map.of("account", "ada"), List.of(avatar, avatar))),
                        exporter("journal", ExportPart.empty())),
                storage,
                mapper);
        var target = dir.resolve("out.zip");

        archive.write(target, USER);

        try (var zip = new ZipFile(target.toFile())) {
            var names = zip.stream().map(e -> e.getName()).toList();
            assertThat(names)
                    .containsExactly(
                            "identity.json", "files/identity/avatars/2026/a1.png", "journal.json", "notification.json");
            assertThat(new String(
                            zip.getInputStream(zip.getEntry("identity.json")).readAllBytes(), StandardCharsets.UTF_8))
                    .contains("\"account\"")
                    .contains("ada");
            assertThat(new String(
                                    zip.getInputStream(zip.getEntry("journal.json"))
                                            .readAllBytes(),
                                    StandardCharsets.UTF_8)
                            .replaceAll("\\s", ""))
                    .isEqualTo("{\"items\":[]}");
            assertThat(zip.getInputStream(zip.getEntry("files/identity/avatars/2026/a1.png"))
                            .readAllBytes())
                    .isEqualTo("png".getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void write_missingUpload_isSkippedAndTheRestIsWritten() throws IOException {
        var storage = new LocalDiskFileStorage(dir.resolve("root"));
        var missing = new StorageKey("public/identity/avatars/2026/gone.png");
        var archive = new ExportArchive(
                List.of(exporter("identity", new ExportPart(new HashMap<>(), List.of(missing)))), storage, mapper);
        var target = dir.resolve("out.zip");

        archive.write(target, USER);

        try (var zip = new ZipFile(target.toFile())) {
            assertThat(zip.stream().map(e -> e.getName())).containsExactly("identity.json");
        }
    }

    @Test
    void constructor_twoExportersWithOneSection_isRefused() {
        var storage = new LocalDiskFileStorage(dir.resolve("root"));

        assertThatThrownBy(() -> new ExportArchive(
                        List.of(exporter("forum", ExportPart.empty()), exporter("forum", ExportPart.empty())),
                        storage,
                        mapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("forum");
    }
}
