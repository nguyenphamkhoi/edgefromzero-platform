package com.edgefromzero.content.review.api;

import com.edgefromzero.content.review.application.ReviewItemView;
import com.edgefromzero.content.review.application.ReviewQueue;
import com.edgefromzero.content.review.application.ReviewQueuePage;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * ADM-07: the Review queue under {@code /api/v1/admin/review-queue}, reads only. {@code POST_PUBLISH} is checked on the
 * application methods; the actions are CMS-02's {@code /api/v1/posts/{id}/approve} and {@code /send-back}.
 */
@RestController
@RequestMapping("/api/v1/admin/review-queue")
class ReviewQueueController {

    private final ReviewQueue queue;

    ReviewQueueController(ReviewQueue queue) {
        this.queue = queue;
    }

    @GetMapping
    ReviewQueuePage listReviewQueue(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return queue.listReviewQueue(page, size);
    }

    @GetMapping("/{postId}")
    ReviewItemView viewReviewItem(@PathVariable UUID postId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return queue.viewReviewItem(postId);
    }
}
