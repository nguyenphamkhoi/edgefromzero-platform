package com.edgefromzero.content.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.content.post.domain.PostKind;
import com.edgefromzero.content.topic.domain.TopicName;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ImportedFrontmatterTest {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    private static String base(String extra) {
        return "title: Backtesting without lookahead\n"
                + "description: " + EXCERPT + "\n"
                + "kind: article\n"
                + "topics: [Python, Backtesting]\n"
                + "publishedAt: 2024-03-01\n"
                + extra;
    }

    @Test
    void parse_fullFrontmatter_mapsEveryField() {
        var parsed = ImportedFrontmatter.parse("title: \"Fix: ModuleNotFoundError\"\n"
                + "description: " + EXCERPT + "\n"
                + "kind: gotcha\n"
                + "errorText: \"ModuleNotFoundError: No module named 'x'\"\n"
                + "topics:\n  - Python\n  - python\n  - Tooling\n"
                + "series: trading-basics\nseriesPosition: 2\n"
                + "youtubeId: dQw4w9WgXcQ\nrepoRef: lessons/02-fix\n"
                + "cover: {src: ./cover.png, alt: A cover}\n"
                + "pubDate: 2024-03-01T10:30:00+02:00\nupdatedDate: \"2024-04-02\"\n"
                + "draft: false\n");

        var content = parsed.content();
        assertThat(content.title()).isEqualTo("Fix: ModuleNotFoundError");
        assertThat(content.excerpt()).isEqualTo(EXCERPT);
        assertThat(content.kind()).isEqualTo(PostKind.GOTCHA);
        assertThat(content.errorText()).isEqualTo("ModuleNotFoundError: No module named 'x'");
        assertThat(content.youtubeId()).isEqualTo("dQw4w9WgXcQ");
        assertThat(content.repoRef()).isEqualTo("lessons/02-fix");
        assertThat(parsed.coverPath()).isEqualTo("./cover.png");
        assertThat(content.coverAlt()).isEqualTo("A cover");
        assertThat(parsed.topics()).extracting(TopicName::name).containsExactly("Python", "Tooling");
        assertThat(parsed.series()).isEqualTo("trading-basics");
        assertThat(parsed.seriesPosition()).isEqualTo(2);
        assertThat(parsed.publishedAt()).isEqualTo(Instant.parse("2024-03-01T08:30:00Z"));
        assertThat(parsed.updatedAt()).isEqualTo(Instant.parse("2024-04-02T00:00:00Z"));
        assertThat(parsed.draft()).isFalse();
        assertThat(parsed.warnings()).isEmpty();
    }

    @Test
    void parse_dateOnly_isMidnightUtc_andAliasesWork() {
        assertThat(ImportedFrontmatter.parse(base("")).publishedAt()).isEqualTo(Instant.parse("2024-03-01T00:00:00Z"));
        var aliased = ImportedFrontmatter.parse(base("").replace("publishedAt: 2024-03-01", "date: \"2024-05-06\""));
        assertThat(aliased.publishedAt()).isEqualTo(Instant.parse("2024-05-06T00:00:00Z"));
        var local = ImportedFrontmatter.parse(
                base("").replace("publishedAt: 2024-03-01", "pubDate: \"2024-05-06T07:08:09\""));
        assertThat(local.publishedAt()).isEqualTo(Instant.parse("2024-05-06T07:08:09Z"));
    }

    @Test
    void parse_coverAsPathWithCoverAlt_andDraftTrue() {
        var parsed = ImportedFrontmatter.parse(base("cover: /images/cover.jpg\ncoverAlt: Alt text\ndraft: true\n"));

        assertThat(parsed.coverPath()).isEqualTo("/images/cover.jpg");
        assertThat(parsed.content().coverAlt()).isEqualTo("Alt text");
        assertThat(parsed.draft()).isTrue();
    }

    @Test
    void parse_unknownKeysAndIgnoredFields_areWarnings() {
        var parsed = ImportedFrontmatter.parse(base("heroLayout: wide\nerrorText: Not a gotcha\nseriesPosition: 3\n"));

        assertThat(parsed.warnings())
                .containsExactly(
                        "Unknown frontmatter key 'heroLayout' is ignored.",
                        "errorText is ignored: only a gotcha has one.",
                        "seriesPosition is ignored: the post names no series.");
        assertThat(parsed.content().errorText()).isNull();
        assertThat(parsed.seriesPosition()).isNull();
    }

    @Test
    void parse_missingRequiredFields_areRefusedNamingThem() {
        assertThatThrownBy(
                        () -> ImportedFrontmatter.parse(base("").replace("title: Backtesting without lookahead\n", "")))
                .isInstanceOf(ImportRefusedException.class)
                .hasMessage("frontmatter: title is missing.");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace("description: " + EXCERPT + "\n", "")))
                .hasMessage("frontmatter: description is missing.");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace("kind: article\n", "")))
                .hasMessage("frontmatter: kind is missing.");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace("publishedAt: 2024-03-01\n", "")))
                .hasMessageContaining("publishedAt");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("series: basics\n")))
                .hasMessage("frontmatter: seriesPosition is missing.");
    }

    @Test
    void parse_valuesBreakingCms01Rules_areRefusedNamingTheField() {
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace(EXCERPT, "Too short")))
                .hasMessage("frontmatter: excerpt must be 50 to 160 characters.");
        assertThatThrownBy(() ->
                        ImportedFrontmatter.parse(base("").replace("Backtesting without lookahead", "x".repeat(71))))
                .hasMessageContaining("title must be 1 to 70");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace("kind: article", "kind: essay")))
                .hasMessageContaining("kind must be");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace("kind: article", "kind: gotcha")))
                .hasMessageContaining("errorText");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace("topics: [Python, Backtesting]\n", "")))
                .hasMessageContaining("topics");
        assertThatThrownBy(() ->
                        ImportedFrontmatter.parse(base("").replace("[Python, Backtesting]", "[a, b, c, d, e, f]")))
                .hasMessageContaining("1 to 5 topics");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("cover: ./cover.png\n")))
                .hasMessageContaining("cover needs its alt");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("cover: {alt: x}\n")))
                .hasMessageContaining("cover.src");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("youtubeId: short\n")))
                .hasMessageContaining("youtubeId");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("series: Not A Slug\nseriesPosition: 1\n")))
                .hasMessageContaining("frontmatter series");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("series: basics\nseriesPosition: 0\n")))
                .hasMessageContaining("seriesPosition must be");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("draft: maybe\n")))
                .hasMessageContaining("draft must be");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("updatedAt: yesterday\n")))
                .hasMessageContaining("updatedAt must be a date");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("updatedAt: [1]\n")))
                .hasMessageContaining("updatedAt must be a date");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace("[Python, Backtesting]", "{a: b}")))
                .hasMessageContaining("topics must be a list");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("").replace("[Python, Backtesting]", "[[a]]")))
                .hasMessageContaining("topics must be a list");
        assertThatThrownBy(() -> ImportedFrontmatter.parse(base("repoRef: {a: b}\n")))
                .hasMessageContaining("repoRef must be text");
    }

    @Test
    void parse_singleTopicString_isOneTopic() {
        var parsed = ImportedFrontmatter.parse(base("").replace("[Python, Backtesting]", "Python"));

        assertThat(parsed.topics()).extracting(TopicName::slug).containsExactly("python");
    }

    @Test
    void parse_unsafeOrBrokenYaml_isRefused() {
        assertThatThrownBy(() -> ImportedFrontmatter.parse("title: !!javax.script.ScriptEngineManager [x]\n"))
                .isInstanceOf(ImportRefusedException.class)
                .hasMessageContaining("not valid YAML");
        assertThatThrownBy(() -> ImportedFrontmatter.parse("title: a\ntitle: b\n"))
                .hasMessageContaining("not valid YAML");
        assertThatThrownBy(() -> ImportedFrontmatter.parse("- just\n- a list\n"))
                .hasMessageContaining("mapping");
        assertThatThrownBy(() -> ImportedFrontmatter.parse("a".repeat(ImportedFrontmatter.MAX_LENGTH + 1)))
                .hasMessageContaining("20000");
    }
}
