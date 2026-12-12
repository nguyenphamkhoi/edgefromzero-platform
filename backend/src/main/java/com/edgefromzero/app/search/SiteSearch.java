package com.edgefromzero.app.search;

import com.edgefromzero.app.search.SiteSearchResult.SearchPostHit;
import com.edgefromzero.app.search.SiteSearchResult.SearchPostSection;
import com.edgefromzero.app.search.SiteSearchResult.SearchThreadHit;
import com.edgefromzero.app.search.SiteSearchResult.SearchThreadSection;
import com.edgefromzero.app.search.SiteSearchResult.SearchThreadTag;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.facade.PostSearch;
import com.edgefromzero.forum.facade.ThreadSearch;
import com.edgefromzero.forum.facade.ThreadSearchRequest;
import com.edgefromzero.forum.facade.ThreadSearchRequest.Solved;
import java.util.Locale;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * CMS-09, plan decision 24: the site search composed from {@link PostSearch} and {@link ThreadSearch}; each module runs
 * its own SQL. {@code scope=all} answers the best {@code size} of each section and ignores {@code page}; {@code posts}
 * and {@code forum} page their one section. The query is never logged. The forum filters (FRM-11) narrow the forum
 * section only, so they are refused with {@code scope=posts}.
 */
@Service
public class SiteSearch {

    static final int MIN_QUERY = 2;
    static final int MAX_QUERY = 100;
    static final int MAX_SIZE = 100;

    /** What a search covers. */
    enum Scope {
        POSTS,
        FORUM,
        ALL
    }

    /**
     * The forum filters of FRM-11 as the request gave them; a blank value counts as absent.
     *
     * @param category a Category slug
     * @param tag a Tag slug
     * @param solved {@code only} or {@code first}
     */
    public record ForumFilters(
            @Nullable String category,
            @Nullable String tag,
            @Nullable String solved) {}

    private final PostSearch posts;
    private final ThreadSearch threads;

    public SiteSearch(PostSearch posts, ThreadSearch threads) {
        this.posts = posts;
        this.threads = threads;
    }

    /** The sections of {@code scope}; {@code 400 VALIDATION_FAILED} for a bad query, scope or paging. */
    public SiteSearchResult searchSite(String q, String scope, int page, int size, ForumFilters filters) {
        var query = q == null ? "" : q.strip();
        var length = query.codePointCount(0, query.length());
        if (length < MIN_QUERY || length > MAX_QUERY) {
            throw invalid("q must be 2 to 100 characters.");
        }
        var chosen = scope(scope);
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to 100.");
        }
        var categorySlug = present(filters.category());
        var tagSlug = present(filters.tag());
        var solved = solved(present(filters.solved()));
        if (chosen == Scope.POSTS && (categorySlug != null || tagSlug != null || solved != Solved.ANY)) {
            throw invalid("category, tag and solved filter the forum and need scope forum or all.");
        }
        var sectionPage = chosen == Scope.ALL ? 0 : page;
        var postSection = chosen == Scope.FORUM ? null : posts(query, sectionPage, size);
        var threadSection = chosen == Scope.POSTS
                ? null
                : threads(new ThreadSearchRequest(query, categorySlug, tagSlug, solved), sectionPage, size);
        return new SiteSearchResult(query, postSection, threadSection);
    }

    private SearchPostSection posts(String query, int page, int size) {
        var hits = posts.search(query, page, size);
        var items = hits.items().stream()
                .map(hit -> new SearchPostHit(
                        hit.slug(), hit.displayTitle(), hit.kind(), hit.excerpt(), hit.publishedAt(), hit.snippet()))
                .toList();
        return new SearchPostSection(items, hits.total());
    }

    private SearchThreadSection threads(ThreadSearchRequest request, int page, int size) {
        var hits = threads.search(request, page, size);
        var items = hits.items().stream()
                .map(hit -> new SearchThreadHit(
                        hit.number(),
                        hit.slug(),
                        hit.title(),
                        hit.categorySlug(),
                        hit.categoryName(),
                        hit.replyCount(),
                        hit.solved(),
                        hit.lastReplyAt(),
                        hit.snippet(),
                        hit.tags().stream()
                                .map(tag -> new SearchThreadTag(tag.slug(), tag.name()))
                                .toList()))
                .toList();
        return new SearchThreadSection(items, hits.total());
    }

    private static @Nullable String present(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static Solved solved(@Nullable String solved) {
        if (solved == null) {
            return Solved.ANY;
        }
        return switch (solved.toLowerCase(Locale.ROOT)) {
            case "only" -> Solved.ONLY;
            case "first" -> Solved.FIRST;
            default -> throw invalid("solved must be only or first.");
        };
    }

    private static Scope scope(String scope) {
        if (scope == null) {
            return Scope.ALL;
        }
        return switch (scope.toLowerCase(Locale.ROOT)) {
            case "posts" -> Scope.POSTS;
            case "forum" -> Scope.FORUM;
            case "all" -> Scope.ALL;
            default -> throw invalid("scope must be posts, forum or all.");
        };
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
