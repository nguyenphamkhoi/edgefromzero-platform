package com.edgefromzero.content.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class SourceHashTest {

    private static final String FRONTMATTER = "title: A title\n"
            + "description: An excerpt that is long enough to pass the fifty character rule.\n"
            + "kind: article\ntopics: [Python]\npublishedAt: 2024-03-01\n";

    @Test
    void of_sameImport_givesTheSameHash_andAnyFieldChangesIt() {
        var frontmatter = ImportedFrontmatter.parse(FRONTMATTER);
        var hash = SourceHash.of("a-title", frontmatter, "<p>Body</p>", null);

        assertThat(hash).matches("[0-9a-f]{64}");
        assertThat(SourceHash.of("a-title", ImportedFrontmatter.parse(FRONTMATTER), "<p>Body</p>", null))
                .isEqualTo(hash);
        assertThat(SourceHash.of("a-title", frontmatter, "<p>Body!</p>", null)).isNotEqualTo(hash);
        assertThat(SourceHash.of("a-title", frontmatter, "<p>Body</p>", "c".repeat(64)))
                .isNotEqualTo(hash);
        assertThat(SourceHash.of("other", frontmatter, "<p>Body</p>", null)).isNotEqualTo(hash);
        assertThat(SourceHash.of(
                        "a-title", ImportedFrontmatter.parse(FRONTMATTER + "draft: true\n"), "<p>Body</p>", null))
                .isNotEqualTo(hash);
        assertThat(SourceHash.of(
                        "a-title",
                        ImportedFrontmatter.parse(FRONTMATTER + "updatedAt: 2024-04-01\n"),
                        "<p>Body</p>",
                        null))
                .isNotEqualTo(hash);
    }

    @Test
    void json_escapesAndKeepsKeyOrder() {
        var map = new LinkedHashMap<String, Object>();
        map.put("b", "q\"\\\n\r\t\u0001");
        map.put("a", List.of(1, true));
        map.put("n", null);

        assertThat(SourceHash.json(map)).isEqualTo("{\"b\":\"q\\\"\\\\\\n\\r\\t\\u0001\",\"a\":[1,true],\"n\":null}");
    }

    @Test
    void sha256_ofKnownBytes() {
        assertThat(SourceHash.sha256(new byte[0]))
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }
}
