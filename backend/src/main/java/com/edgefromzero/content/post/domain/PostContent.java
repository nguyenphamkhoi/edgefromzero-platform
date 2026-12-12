package com.edgefromzero.content.post.domain;

import java.util.regex.Pattern;

/**
 * The fields of a Post besides its body, Topics and Slug, checked by the old blog's frontmatter rules (CMS-01): title
 * 1–70 characters and not blank, Excerpt 50–160, Error text at most 200 and required for a Gotcha (cleared for any other
 * Kind), YouTube id 11 characters of {@code [A-Za-z0-9_-]}, Repo tag at most 100 of {@code [A-Za-z0-9._/-]}, Cover alt
 * text at most 200 and required with a Cover. Lengths count characters (code points), as PostgreSQL does. The cover key's
 * own check (a stored key under {@code public/content/}) is the application's.
 */
public record PostContent(
        String title,
        String excerpt,
        PostKind kind,
        String errorText,
        String youtubeId,
        String repoRef,
        String coverKey,
        String coverAlt) {

    public static final int TITLE_MAX = 70;
    public static final int EXCERPT_MIN = 50;
    public static final int EXCERPT_MAX = 160;
    public static final int ERROR_TEXT_MAX = 200;
    public static final int REPO_REF_MAX = 100;
    public static final int COVER_ALT_MAX = 200;

    private static final Pattern YOUTUBE_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern REPO_REF = Pattern.compile("[A-Za-z0-9._/-]+");

    /** Trims every field, turns blank optional fields into null and checks the rules; throws on the first broken one. */
    public static PostContent of(
            String title,
            String excerpt,
            String kind,
            String errorText,
            String youtubeId,
            String repoRef,
            String coverKey,
            String coverAlt) {
        var cleanTitle = strip(title);
        if (cleanTitle == null || length(cleanTitle) > TITLE_MAX) {
            throw new PostRejectedException("title must be 1 to 70 characters.");
        }
        var cleanExcerpt = strip(excerpt);
        if (cleanExcerpt == null || length(cleanExcerpt) < EXCERPT_MIN || length(cleanExcerpt) > EXCERPT_MAX) {
            throw new PostRejectedException("excerpt must be 50 to 160 characters.");
        }
        var cleanKind = PostKind.of(kind);
        var cleanError = cleanKind == PostKind.GOTCHA ? strip(errorText) : null;
        if (cleanKind == PostKind.GOTCHA && cleanError == null) {
            throw new PostRejectedException("A gotcha needs its errorText.");
        }
        if (cleanError != null && length(cleanError) > ERROR_TEXT_MAX) {
            throw new PostRejectedException("errorText must be at most 200 characters.");
        }
        var cleanYoutube = strip(youtubeId);
        if (cleanYoutube != null && !YOUTUBE_ID.matcher(cleanYoutube).matches()) {
            throw new PostRejectedException("youtubeId must be 11 characters of letters, digits, - and _.");
        }
        var cleanRepo = strip(repoRef);
        if (cleanRepo != null
                && (cleanRepo.length() > REPO_REF_MAX
                        || !REPO_REF.matcher(cleanRepo).matches())) {
            throw new PostRejectedException("repoRef must be at most 100 characters of letters, digits, . _ / and -.");
        }
        var cleanCover = strip(coverKey);
        var cleanAlt = strip(coverAlt);
        if (cleanCover != null && cleanAlt == null) {
            throw new PostRejectedException("A cover needs its alt text.");
        }
        if (cleanAlt != null && length(cleanAlt) > COVER_ALT_MAX) {
            throw new PostRejectedException("coverAlt must be at most 200 characters.");
        }
        return new PostContent(
                cleanTitle,
                cleanExcerpt,
                cleanKind,
                cleanError,
                cleanYoutube,
                cleanRepo,
                cleanCover,
                cleanCover == null ? null : cleanAlt);
    }

    /** The title lists and pages show (CMS-12): the Error text of a Gotcha, the title for every other Kind. */
    public String displayTitle() {
        return kind == PostKind.GOTCHA && errorText != null ? errorText : title;
    }

    private static String strip(String value) {
        if (value == null) {
            return null;
        }
        var stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    private static int length(String value) {
        return value.codePointCount(0, value.length());
    }
}
