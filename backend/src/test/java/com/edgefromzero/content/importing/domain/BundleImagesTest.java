package com.edgefromzero.content.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BundleImagesTest {

    private static BundleImages.Image image(String name, String ref, char sha) {
        return new BundleImages.Image(name, ref, String.valueOf(sha).repeat(64), 1);
    }

    @Test
    void resolve_astroCopy_prefersTheImportableOriginal() {
        var images = new BundleImages(List.of(
                image("chart.webp", "chart.webp", 'a'),
                image("chart.png", "chart.png", 'b'),
                image("img-my-chart.jpg", "img/my chart.jpg", 'c')));

        assertThat(images.resolve("/_astro/chart.Bx-1_a.webp").name()).isEqualTo("chart.png");
        assertThat(images.resolve("/_astro/my%20chart.Zz9.avif#x").name()).isEqualTo("img-my-chart.jpg");
        assertThat(images.resolve("img/my chart.jpg").sha256()).isEqualTo("c".repeat(64));
        assertThat(images.resolve("data:image/png;base64,AAAA")).isNull();
        assertThat(images.resolve("//cdn.example.com/a.png")).isNull();
        assertThat(images.all()).hasSize(3);
    }

    @Test
    void resolve_otherFormatOrNothing_isRefused() {
        var images = new BundleImages(List.of(image("anim.gif", "anim.gif", 'a'), image("noext", "noext", 'b')));

        assertThatThrownBy(() -> images.resolve("anim.gif")).hasMessageContaining("anim.gif is GIF");
        assertThatThrownBy(() -> images.resolve("noext")).hasMessageContaining("without an extension");
        assertThatThrownBy(() -> images.resolve("")).hasMessageContaining("no address");
        assertThatThrownBy(() -> images.resolve("other.png")).hasMessageContaining("not in the post folder");
    }

    @Test
    void new_brokenDeclarations_areRefused() {
        assertThatThrownBy(() -> new BundleImages(List.of(image("../x.png", "x.png", 'a'))))
                .isInstanceOf(ImportRefusedException.class)
                .hasMessageContaining("plain file name");
        assertThatThrownBy(() -> new BundleImages(List.of(image("x.png", "x.png", 'a'), image("x.png", "y.png", 'b'))))
                .hasMessageContaining("declared twice");
        assertThatThrownBy(() -> new BundleImages(List.of(image("x.png", " ", 'a'))))
                .hasMessageContaining("no ref");
        assertThatThrownBy(() -> new BundleImages(List.of(new BundleImages.Image("x.png", "x.png", "XYZ", 1))))
                .hasMessageContaining("sha256");
        var many = new ArrayList<BundleImages.Image>();
        for (int i = 0; i <= BundleImages.MAX; i++) {
            many.add(image("i" + i + ".png", "i" + i + ".png", 'a'));
        }
        assertThatThrownBy(() -> new BundleImages(many)).hasMessageContaining("at most 50");
    }
}
