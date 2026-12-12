package com.edgefromzero.journal.image.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.image.application.ChartReaderStatusView;
import com.edgefromzero.journal.image.application.ChartReadingView;
import com.edgefromzero.journal.image.application.ChartReadings;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-07: whether the server reads chart images, and the reading of one of the signed-in Member's screenshots.
 * {@code JOURNAL_USE} and the owner check are on the application methods. A reading is answered {@code private,
 * no-store} and never stored.
 */
@RestController
@RequestMapping("/api/v1/journal")
class ChartReaderController {

    private final ChartReadings readings;

    ChartReaderController(ChartReadings readings) {
        this.readings = readings;
    }

    @GetMapping("/chart-reader")
    ChartReaderStatusView getChartReaderStatus() {
        return readings.getChartReaderStatus();
    }

    @PostMapping("/images/{id}/reading")
    ChartReadingView readTradeImage(
            Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        return readings.readTradeImage(member(authentication), id);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
