package com.edgefromzero.journal.mistake.api;

import com.edgefromzero.journal.mistake.api.MistakeRequests.ReplaceTradeMistakesRequest;
import com.edgefromzero.journal.mistake.application.TradeMistakeView;
import com.edgefromzero.journal.mistake.application.TradeMistakes;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** JRN-09: the Mistakes marked on one of the signed-in Member's Trades, with their estimated cost in R. */
@RestController
@RequestMapping("/api/v1/journal/trades/{id}/mistakes")
class TradeMistakeController {

    private final TradeMistakes tradeMistakes;

    TradeMistakeController(TradeMistakes tradeMistakes) {
        this.tradeMistakes = tradeMistakes;
    }

    @GetMapping
    List<TradeMistakeView> listTradeMistakes(
            Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, MistakeController.PRIVATE_NO_STORE);
        return tradeMistakes.listTradeMistakes(MistakeController.member(authentication), id);
    }

    @PutMapping
    List<TradeMistakeView> replaceTradeMistakes(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody ReplaceTradeMistakesRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, MistakeController.PRIVATE_NO_STORE);
        return tradeMistakes.replace(MistakeController.member(authentication), id, request.toItems());
    }
}
