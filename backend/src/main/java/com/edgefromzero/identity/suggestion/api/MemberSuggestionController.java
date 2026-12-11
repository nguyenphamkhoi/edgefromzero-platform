package com.edgefromzero.identity.suggestion.api;

import com.edgefromzero.identity.suggestion.application.MemberSuggestion;
import com.edgefromzero.identity.suggestion.application.MemberSuggestions;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** FRM-05: the {@code @} autocomplete of the forum composer; public, never cached. */
@RestController
class MemberSuggestionController {

    private final MemberSuggestions suggestions;

    MemberSuggestionController(MemberSuggestions suggestions) {
        this.suggestions = suggestions;
    }

    @GetMapping("/api/v1/public/members")
    ResponseEntity<List<MemberSuggestion>> suggestMembers(@RequestParam String prefix) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(suggestions.suggest(prefix));
    }
}
