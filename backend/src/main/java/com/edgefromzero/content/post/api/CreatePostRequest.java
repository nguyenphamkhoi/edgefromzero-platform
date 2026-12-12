package com.edgefromzero.content.post.api;

import com.edgefromzero.content.post.application.PostCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * A new Post. The limits here are the API's contract; the domain checks them again (trimmed, in characters) together with
 * the rules between fields (a Gotcha's Error text, a Cover's alt text, 1–5 distinct Topics).
 */
public record CreatePostRequest(
        @NotBlank @Size(max = 70) String title,
        @NotNull @Size(min = 50, max = 160) String excerpt,

        @NotNull @Schema(allowableValues = {"article", "show-notes", "gotcha"})
        String kind,

        @Nullable @Size(max = 200) String errorText,
        @NotNull @Size(max = 300_000) String bodyHtml,
        @NotNull @Size(min = 1, max = 5) List<@NotNull @Size(max = 50) String> topics,
        @Nullable @Size(max = 255) String coverKey,
        @Nullable @Size(max = 200) String coverAlt,
        @Nullable @Pattern(regexp = "[A-Za-z0-9_-]{11}") String youtubeId,

        @Nullable @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._/-]+")
        String repoRef) {

    PostCommand toCommand() {
        return new PostCommand(
                title, excerpt, kind, errorText, bodyHtml, topics, coverKey, coverAlt, youtubeId, repoRef);
    }
}
