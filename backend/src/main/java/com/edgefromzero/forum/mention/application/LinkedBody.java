package com.edgefromzero.forum.mention.application;

import java.util.List;
import java.util.UUID;

/**
 * A forum body after the Mention step: the HTML with its Mention links, its plain text, and the Members linked in
 * document order (at most 10, the author included when they named themselves).
 */
public record LinkedBody(String html, String text, List<UUID> linkedIds) {

    public LinkedBody {
        linkedIds = List.copyOf(linkedIds);
    }
}
