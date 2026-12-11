package com.edgefromzero.identity.dataexport.application;

import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes the export ZIP of one member into a file: {@code <section>.json} per exporter and the exporters' uploads under
 * {@code files/<storage key without its area>}. Streams entry by entry, so no section or upload is held whole in memory.
 */
final class ExportArchive {

    private static final Logger log = LoggerFactory.getLogger(ExportArchive.class);

    private final List<PersonalDataExporter> exporters;
    private final FileStorage storage;
    private final ObjectMapper mapper;

    ExportArchive(List<PersonalDataExporter> exporters, FileStorage storage, ObjectMapper mapper) {
        var sections = new HashSet<String>();
        for (var exporter : exporters) {
            if (!sections.add(exporter.section())) {
                throw new IllegalStateException("Two exporters write the section " + exporter.section());
            }
        }
        this.exporters = exporters.stream()
                .sorted(java.util.Comparator.comparing(PersonalDataExporter::section))
                .toList();
        this.storage = storage;
        this.mapper = mapper;
    }

    void write(Path target, UUID userId) throws IOException {
        var writer = mapper.writerWithDefaultPrettyPrinter().without(JsonGenerator.Feature.AUTO_CLOSE_TARGET);
        var names = new HashSet<String>();
        try (var out = new ZipOutputStream(Files.newOutputStream(target))) {
            for (var exporter : exporters) {
                var part = exporter.export(userId);
                out.putNextEntry(new ZipEntry(exporter.section() + ".json"));
                writer.writeValue((OutputStream) out, part.data());
                out.closeEntry();
                for (var key : part.files()) {
                    var name = "files/" + key.value().substring(key.value().indexOf('/') + 1);
                    if (!names.add(name)) {
                        continue;
                    }
                    copyUpload(out, name, key);
                }
            }
        }
    }

    private void copyUpload(ZipOutputStream out, String name, StorageKey key) throws IOException {
        if (!storage.exists(key)) {
            log.warn("Skipped an upload of an export: the file is missing ({})", name);
            return;
        }
        out.putNextEntry(new ZipEntry(name));
        try (var in = storage.open(key)) {
            in.transferTo(out);
        }
        out.closeEntry();
    }
}
