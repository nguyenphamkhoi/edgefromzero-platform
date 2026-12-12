package com.edgefromzero.journal.share.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.journal.image.application.ImageErrorCode;
import com.edgefromzero.journal.image.application.TradeImageStore;
import com.edgefromzero.journal.image.domain.ImageKind;
import com.edgefromzero.journal.image.domain.ImageStage;
import com.edgefromzero.journal.image.domain.TradeImage;
import com.edgefromzero.journal.plan.application.TradePlanStore;
import com.edgefromzero.journal.review.application.ReviewErrorCode;
import com.edgefromzero.journal.review.application.TradeReviewStore;
import com.edgefromzero.journal.share.domain.ShareField;
import com.edgefromzero.journal.share.domain.ShareRejectedException;
import com.edgefromzero.journal.share.domain.SharedTradePost;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import com.edgefromzero.journal.trade.application.TradeStore;
import com.edgefromzero.journal.trade.domain.Trade;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Renders the post of one of the owner's closed Trades (decisions 28 and 29): reads the Trade, its Plan and Review texts
 * and the chosen file images of the owner only, and builds the title and the sanitized body HTML without images. The
 * preview and the share both use it, so the preview is the post.
 */
@Component
class SharePostRenderer {

    private final TradeStore trades;
    private final TradePlanStore plans;
    private final TradeReviewStore reviews;
    private final TradeImageStore images;
    private final MemberTimeZones zones;
    private final HtmlSanitizer sanitizer;

    SharePostRenderer(
            TradeStore trades,
            TradePlanStore plans,
            TradeReviewStore reviews,
            TradeImageStore images,
            MemberTimeZones zones,
            HtmlSanitizer sanitizer) {
        this.trades = trades;
        this.plans = plans;
        this.reviews = reviews;
        this.images = images;
        this.zones = zones;
        this.sanitizer = sanitizer;
    }

    /** The rendered post: title, sanitized body HTML without images, and the chosen file images in the given order. */
    record Rendered(String title, String bodyHtml, List<TradeImage> images) {}

    /**
     * Errors: {@code 400 VALIDATION_FAILED} (an unknown or repeated field, more than 6 or repeated images, a link image),
     * {@code 404 TRADE_NOT_FOUND}, {@code 404 IMAGE_NOT_FOUND}, {@code 409 TRADE_NOT_CLOSED}.
     */
    Rendered render(UUID member, UUID tradeId, List<String> fieldValues, List<UUID> imageIds) {
        var fields = fields(fieldValues);
        var chosenIds = imageIds(imageIds);
        var trade = trades.findOwned(member, tradeId)
                .orElseThrow(() -> new BusinessException(TradeErrorCode.TRADE_NOT_FOUND, "Trade not found."));
        if (trade.status() != TradeStatus.CLOSED || trade.execution() == null || trade.closedAt() == null) {
            throw new BusinessException(ReviewErrorCode.TRADE_NOT_CLOSED, "Only a closed trade can be shared.");
        }
        var chosen = chosenImages(member, tradeId, chosenIds);
        var labels = trades.labelsOf(member, tradeId)
                .orElseThrow(() -> new BusinessException(TradeErrorCode.TRADE_NOT_FOUND, "Trade not found."));
        var zone = zone(member);
        var facts = new SharedTradePost.Facts(
                labels.symbol(),
                trade.terms().direction(),
                trade.terms().timeframe(),
                labels.setupName(),
                LocalDate.ofInstant(trade.execution().openedAt(), zone),
                LocalDate.ofInstant(trade.closedAt(), zone),
                trade.figures().rMultiple());
        var body = sanitizer.sanitize(SharedTradePost.body(facts, texts(member, trade, fields)), SanitizerPolicy.FORUM);
        return new Rendered(SharedTradePost.title(facts), body.html(), chosen);
    }

    /** The readable stage an image's {@code alt} names. */
    static String stageLabel(ImageStage stage) {
        return switch (stage) {
            case BEFORE_ENTRY -> "Before entry";
            case AT_ENTRY -> "At entry";
            case AT_EXIT -> "At exit";
            case REVIEW -> "Review";
        };
    }

    private Map<ShareField, List<String>> texts(UUID member, Trade trade, Set<ShareField> fields) {
        var texts = new EnumMap<ShareField, List<String>>(ShareField.class);
        if (fields.isEmpty()) {
            return texts;
        }
        plans.find(member, trade.id()).map(plan -> plan.details()).ifPresent(plan -> {
            put(texts, fields, ShareField.THESIS, one(plan.thesis()));
            put(texts, fields, ShareField.CONFLUENCES, plan.confluences() == null ? List.of() : plan.confluences());
            put(texts, fields, ShareField.HTF_CONTEXT, one(plan.htfContext()));
            put(texts, fields, ShareField.INVALIDATION, one(plan.invalidation()));
        });
        reviews.find(member, trade.id()).map(review -> review.details()).ifPresent(review -> {
            put(texts, fields, ShareField.WENT_WELL, one(review.wentWell()));
            put(texts, fields, ShareField.LESSON, one(review.lesson()));
        });
        return texts;
    }

    private static void put(
            Map<ShareField, List<String>> texts, Set<ShareField> ticked, ShareField field, List<String> values) {
        if (ticked.contains(field)) {
            texts.put(field, values);
        }
    }

    private static List<String> one(String text) {
        return text == null ? List.of() : List.of(text);
    }

    private List<TradeImage> chosenImages(UUID member, UUID tradeId, List<UUID> ids) {
        var chosen = new ArrayList<TradeImage>();
        for (var id : ids) {
            var image = images.findOwned(member, id)
                    .filter(found -> found.tradeId().equals(tradeId))
                    .orElseThrow(() -> new BusinessException(ImageErrorCode.IMAGE_NOT_FOUND, "Image not found."));
            if (image.kind() != ImageKind.FILE) {
                throw invalid("Only uploaded images can be shared, not TradingView links.");
            }
            chosen.add(image);
        }
        return chosen;
    }

    private ZoneId zone(UUID member) {
        return zones.of(Set.of(member)).getOrDefault(member, ZoneOffset.UTC);
    }

    private static Set<ShareField> fields(List<String> values) {
        try {
            return ShareField.of(values);
        } catch (ShareRejectedException rejected) {
            throw invalid(rejected.getMessage());
        }
    }

    private static List<UUID> imageIds(List<UUID> ids) {
        if (ids == null) {
            return List.of();
        }
        if (ids.size() > SharedTradePost.MAX_IMAGES) {
            throw invalid("A shared trade carries at most " + SharedTradePost.MAX_IMAGES + " images.");
        }
        if (ids.contains(null) || new HashSet<>(ids).size() != ids.size()) {
            throw invalid("imageIds must not repeat or hold null.");
        }
        return List.copyOf(ids);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
