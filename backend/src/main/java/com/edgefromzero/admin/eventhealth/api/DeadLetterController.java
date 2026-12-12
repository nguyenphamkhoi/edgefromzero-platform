package com.edgefromzero.admin.eventhealth.api;

import com.edgefromzero.admin.eventhealth.api.DeadLetterResponses.DeadLetterDetailView;
import com.edgefromzero.admin.eventhealth.api.DeadLetterResponses.DeadLetterListResponse;
import com.edgefromzero.admin.eventhealth.api.DeadLetterResponses.DeadLetterView;
import com.edgefromzero.admin.eventhealth.application.ManageDeadLetters;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * ADM-06: the Dead letters of the six modules. {@code EMAIL_HEALTH} is checked on the application methods; the module
 * and the status arrive as text and are checked there, so a wrong value is {@code 400 VALIDATION_FAILED} (a path module
 * {@code 404}).
 */
@RestController
@RequestMapping("/api/v1/admin/dead-letters")
class DeadLetterController {

    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {};

    private final ManageDeadLetters deadLetters;
    private final ClientIpResolver clientIps;
    private final ObjectMapper objectMapper;

    DeadLetterController(ManageDeadLetters deadLetters, ClientIpResolver clientIps, ObjectMapper objectMapper) {
        this.deadLetters = deadLetters;
        this.clientIps = clientIps;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    DeadLetterListResponse listDeadLetters(
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        var result = deadLetters.listDeadLetters(blankToNull(module), blankToNull(status), page, size);
        return new DeadLetterListResponse(
                result.items().stream().map(DeadLetterView::of).toList(), result.page(), result.size(), result.total());
    }

    @GetMapping("/{module}/{id}")
    DeadLetterDetailView viewDeadLetter(@PathVariable String module, @PathVariable UUID id) {
        var detail = deadLetters.viewDeadLetter(module, id);
        var item = detail.item();
        return new DeadLetterDetailView(
                item.id(),
                item.module(),
                item.eventId(),
                item.subscriber(),
                item.eventType(),
                item.status(),
                item.error(),
                item.sensitive(),
                item.createdAt(),
                item.redrivenAt(),
                envelope(detail.envelope()));
    }

    @PostMapping("/{module}/{id}/redrive")
    DeadLetterView redriveDeadLetter(
            Authentication authentication,
            @PathVariable String module,
            @PathVariable UUID id,
            HttpServletRequest http) {
        return DeadLetterView.of(deadLetters.redriveDeadLetter(actor(authentication, http), module, id));
    }

    @DeleteMapping("/{module}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void discardDeadLetter(
            Authentication authentication,
            @PathVariable String module,
            @PathVariable UUID id,
            HttpServletRequest http) {
        deadLetters.discardDeadLetter(actor(authentication, http), module, id);
    }

    private ManageDeadLetters.StaffActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new ManageDeadLetters.StaffActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }

    private Map<String, Object> envelope(@Nullable String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, OBJECT);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored envelope JSON is unreadable", e);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
