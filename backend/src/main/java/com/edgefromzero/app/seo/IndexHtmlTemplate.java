package com.edgefromzero.app.seo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * OPS-12 (ADR 0013): the SPA's {@code index.html} of the same build, read once at start-up from
 * {@code platform.seo.index-html-path} ({@code OG_INDEX_HTML_PATH}). A missing or unreadable file, or one without
 * {@code </head>}, does not stop the application: one warning is logged and the Open Graph routes answer {@code 503}, so
 * local runs and tests without a frontend build still work.
 */
@Component
class IndexHtmlTemplate {

    private static final Logger log = LoggerFactory.getLogger(IndexHtmlTemplate.class);

    @Nullable
    private final String html;

    IndexHtmlTemplate(@Value("${platform.seo.index-html-path}") Path path) {
        this.html = read(path);
    }

    /** The file's text, unchanged; empty when it could not be read at start-up. */
    Optional<String> html() {
        return Optional.ofNullable(html);
    }

    @Nullable
    private static String read(Path path) {
        try {
            var text = Files.readString(path, StandardCharsets.UTF_8);
            if (OpenGraphTags.headEnd(text) < 0) {
                log.warn("The SPA template {} has no </head>; the Open Graph routes answer 503", path);
                return null;
            }
            return text;
        } catch (IOException e) {
            log.warn(
                    "The SPA template {} could not be read ({}); the Open Graph routes answer 503",
                    path,
                    e.getClass().getSimpleName());
            return null;
        }
    }
}
