package com.edgefromzero.app.seo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IndexHtmlTemplateTest {

    @TempDir
    private Path dir;

    @Test
    void html_readableFileWithHead_isTheFileUnchanged() throws Exception {
        var text = "<html><head><title>X</title></head><body>é</body></html>\n";
        var file = Files.writeString(dir.resolve("index.html"), text, StandardCharsets.UTF_8);

        assertThat(new IndexHtmlTemplate(file).html()).contains(text);
    }

    @Test
    void html_missingFile_isEmpty() {
        assertThat(new IndexHtmlTemplate(dir.resolve("missing.html")).html()).isEmpty();
    }

    @Test
    void html_fileWithoutHeadEnd_isEmpty() throws Exception {
        var file = Files.writeString(dir.resolve("index.html"), "<html><body></body></html>");

        assertThat(new IndexHtmlTemplate(file).html()).isEmpty();
    }

    @Test
    void html_fileThatIsNotUtf8_isEmpty() throws Exception {
        var file = Files.write(dir.resolve("index.html"), new byte[] {'<', (byte) 0xC3, (byte) 0x28, '>'});

        assertThat(new IndexHtmlTemplate(file).html()).isEmpty();
    }
}
