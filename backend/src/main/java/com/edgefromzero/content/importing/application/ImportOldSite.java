package com.edgefromzero.content.importing.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.common.storage.Area;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.ImageLimits;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.ProcessedImage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.ContentModuleConfig;
import com.edgefromzero.content.importing.application.ImportStore.LessonSource;
import com.edgefromzero.content.importing.domain.BundleImages;
import com.edgefromzero.content.importing.domain.ImportOutcome;
import com.edgefromzero.content.importing.domain.ImportRefusedException;
import com.edgefromzero.content.importing.domain.ImportedFrontmatter;
import com.edgefromzero.content.importing.domain.ImportedSeries;
import com.edgefromzero.content.importing.domain.OldSiteHtml;
import com.edgefromzero.content.importing.domain.SourceCredits;
import com.edgefromzero.content.importing.domain.SourceHash;
import com.edgefromzero.content.post.application.PostErrorCode;
import com.edgefromzero.content.post.application.PostEvents;
import com.edgefromzero.content.post.application.PostImageStore;
import com.edgefromzero.content.post.application.PostRevisionStore;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.SlugTakenException;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.post.domain.RevisionReason;
import com.edgefromzero.content.post.domain.Slugs;
import com.edgefromzero.content.series.application.SeriesStore;
import com.edgefromzero.content.series.domain.Series;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.content.topic.domain.Topic;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * MIG-01: an Administrator imports the old site's Series and posts from the Import bundle (ADR 0022 as refined by ADR
 * 0033), the Series first, then one request per post, each first as a dry run, which computes the same outcome and
 * stores nothing. A post is converted ({@link OldSiteHtml}, then the POST policy of the sanitizer), its images stored
 * once each through {@link ImageProcessor}, and its Source hash compared with the stored one: equal is
 * {@code UNCHANGED} with nothing written. A refusal is an outcome with its reasons, never an error, so the bundle's loop
 * goes on. The import never deletes, unpublishes or edits text (decisions 9–12, 24).
 */
@Service
public class ImportOldSite {

    /** The most Series in one request. */
    public static final int MAX_SERIES = 200;

    static final String POST_IMPORTED = "post.imported";
    static final String SERIES_IMPORTED = "series.imported";
    private static final String KEY_PREFIX = "content";
    private static final Pattern POST_SLUG = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
    private static final int ALT_MAX = 200;

    private final ImportStore store;
    private final PostStore posts;
    private final PostRevisionStore revisions;
    private final TopicStore topics;
    private final SeriesStore series;
    private final PostImageStore images;
    private final FileStorage storage;
    private final ImageProcessor processor;
    private final HtmlSanitizer sanitizer;
    private final AuditRecorder audit;
    private final OutboxPublisher outbox;
    private final MemberDirectory members;
    private final Clock clock;

    public ImportOldSite(
            ImportStore store,
            PostStore posts,
            PostRevisionStore revisions,
            TopicStore topics,
            SeriesStore series,
            PostImageStore images,
            FileStorage storage,
            ImageProcessor processor,
            HtmlSanitizer sanitizer,
            AuditRecorder audit,
            OutboxPublisher outbox,
            MemberDirectory members,
            Clock clock) {
        this.store = store;
        this.posts = posts;
        this.revisions = revisions;
        this.topics = topics;
        this.series = series;
        this.images = images;
        this.storage = storage;
        this.processor = processor;
        this.sanitizer = sanitizer;
        this.audit = audit;
        this.outbox = outbox;
        this.members = members;
        this.clock = clock;
    }

    // --- Series

    /**
     * Each Series created or updated by Slug from its YAML ({@code title}, {@code description}, {@code status}); the same
     * values are {@code UNCHANGED}; a field breaking CMS-04's rules is {@code REFUSED} naming it. At most
     * {@link #MAX_SERIES}.
     */
    @PreAuthorize("hasAuthority('POST_PUBLISH')")
    @Transactional
    public SeriesImportResult importOldSiteSeries(ImportActor actor, boolean dryRun, List<SeriesSource> sources) {
        if (sources == null || sources.size() > MAX_SERIES) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "series must hold at most 200 entries.");
        }
        var items = new ArrayList<SeriesImportItem>();
        for (var source : sources) {
            items.add(importSeries(actor, dryRun, source));
        }
        return new SeriesImportResult(items);
    }

    private SeriesImportItem importSeries(ImportActor actor, boolean dryRun, SeriesSource source) {
        ImportedSeries parsed;
        try {
            parsed = ImportedSeries.parse(source.slug(), source.yaml());
        } catch (ImportRefusedException refused) {
            return new SeriesImportItem(source.slug(), ImportOutcome.REFUSED, List.of(refused.getMessage()), List.of());
        }
        var now = clock.instant();
        var existing = series.findBySlug(parsed.slug());
        if (existing.isEmpty()) {
            if (!dryRun) {
                var created = new Series(
                        Ids.newId(),
                        parsed.slug(),
                        parsed.title(),
                        parsed.description(),
                        parsed.status(),
                        List.of(),
                        now,
                        now,
                        0);
                series.insert(created, actor.id().toString());
                record(actor, SERIES_IMPORTED, "series", created.id(), parsed.slug(), ImportOutcome.CREATED, now);
            }
            return new SeriesImportItem(parsed.slug(), ImportOutcome.CREATED, List.of(), parsed.warnings());
        }
        var found = existing.get();
        if (found.title().equals(parsed.title())
                && found.description().equals(parsed.description())
                && found.status() == parsed.status()) {
            return new SeriesImportItem(parsed.slug(), ImportOutcome.UNCHANGED, List.of(), parsed.warnings());
        }
        if (!dryRun) {
            var locked = series.lockById(found.id()).orElseThrow();
            series.update(
                    locked.edit(parsed.title(), parsed.description(), parsed.status(), now),
                    actor.id().toString());
            record(actor, SERIES_IMPORTED, "series", found.id(), parsed.slug(), ImportOutcome.UPDATED, now);
        }
        return new SeriesImportItem(parsed.slug(), ImportOutcome.UPDATED, List.of(), parsed.warnings());
    }

    // --- Posts

    /**
     * One post of the bundle; {@code files} holds the image files by name (empty on a dry run). The outcome is
     * {@code CREATED}, {@code UPDATED}, {@code UNCHANGED}, {@code DRAFTED} or {@code REFUSED} with its reasons.
     */
    @PreAuthorize("hasAuthority('POST_PUBLISH')")
    @Transactional
    public PostImportResult importOldSitePost(
            ImportActor actor, boolean dryRun, PostSource source, Map<String, byte[]> files) {
        var warnings = new ArrayList<String>();
        var slug = source.slug();
        if (slug == null
                || slug.length() > Slugs.POST_MAX
                || !POST_SLUG.matcher(slug).matches()) {
            return refused(slug, null, List.of(), "The folder name '" + slug + "' is not a valid Slug.", warnings);
        }
        ImportedFrontmatter frontmatter;
        try {
            frontmatter = ImportedFrontmatter.parse(source.frontmatter());
        } catch (ImportRefusedException refused) {
            return refused(slug, null, List.of(), refused.getMessage(), warnings);
        }
        warnings.addAll(frontmatter.warnings());
        var plannedTopics = frontmatter.topics().stream()
                .map(topic -> new ImportedTopic(topic.name(), topic.slug()))
                .toList();
        var existing = store.findBySlug(slug);
        var existingId = existing.map(found -> found.post().id()).orElse(null);
        Prepared prepared;
        try {
            prepared = prepare(slug, frontmatter, source, warnings);
        } catch (ImportRefusedException refused) {
            return refused(slug, existingId, plannedTopics, refused.getMessage(), warnings);
        }
        var plan = plan(slug, frontmatter, prepared, existing);
        if (plan.refusal() != null) {
            return refused(slug, existingId, plannedTopics, plan.refusal(), warnings);
        }
        if (plan.outcome() == ImportOutcome.UNCHANGED) {
            var stored = topics.topicsOf(List.of(existingId)).getOrDefault(existingId, List.of());
            return new PostImportResult(slug, ImportOutcome.UNCHANGED, existingId, List.of(), warnings, views(stored));
        }
        var seriesRefusal = checkSeries(frontmatter, existingId, dryRun, warnings);
        if (seriesRefusal != null) {
            return refused(slug, existingId, plannedTopics, seriesRefusal, warnings);
        }
        var reasons = prepared.credits().creditLines();
        if (dryRun) {
            return new PostImportResult(slug, plan.outcome(), existingId, reasons, warnings, plannedTopics);
        }
        Map<String, ProcessedImage> processed;
        try {
            processed = processImages(prepared, files == null ? Map.of() : files);
        } catch (ImportRefusedException refused) {
            return refused(slug, existingId, plannedTopics, refused.getMessage(), warnings);
        }
        var stored = write(actor, slug, frontmatter, prepared, plan, existing, processed);
        return new PostImportResult(slug, plan.outcome(), stored.postId(), reasons, warnings, views(stored.topics()));
    }

    /** The converted body (sanitized, image placeholders), the images it stores, the credit scan and the Source hash. */
    private record Prepared(
            String body,
            List<OldSiteHtml.ImageUse> uses,
            BundleImages.Image cover,
            SourceCredits.Scan credits,
            String hash) {}

    private Prepared prepare(String slug, ImportedFrontmatter frontmatter, PostSource source, List<String> warnings) {
        var bundle = new BundleImages(source.images());
        BundleImages.Image cover = null;
        if (frontmatter.coverPath() != null) {
            cover = bundle.resolve(frontmatter.coverPath());
            if (cover == null) {
                throw new ImportRefusedException("frontmatter cover: an outside image cannot be a cover.");
            }
        }
        var converted = OldSiteHtml.convert(source.html(), bundle);
        warnings.addAll(converted.warnings());
        var clean = sanitizer.sanitize(converted.html(), SanitizerPolicy.POST);
        warnings.addAll(OldSiteHtml.removedBySanitizer(converted.html(), clean.html()));
        for (var use : converted.images()) {
            if (use.alt().isEmpty()) {
                warnings.add(
                        "Image " + use.image().name() + " has no alt text; add it before the post is edited here.");
            }
        }
        var credits = SourceCredits.scan(clean.html());
        warnings.addAll(credits.warnings());
        var hash = SourceHash.of(slug, frontmatter, clean.html(), cover == null ? null : cover.sha256());
        return new Prepared(clean.html(), converted.images(), cover, credits, hash);
    }

    /** What the import does with the post: its outcome, or a refusal (decision 10). */
    private record Plan(ImportOutcome outcome, String refusal) {}

    private Plan plan(
            String slug,
            ImportedFrontmatter frontmatter,
            Prepared prepared,
            Optional<ImportStore.ImportedPost> existing) {
        var drafts = prepared.credits().drafts();
        if (existing.isEmpty()) {
            if (posts.slugUnavailable(slug, null)) {
                return new Plan(
                        ImportOutcome.REFUSED,
                        "The address /posts/" + slug + "/ is the source of a redirect; remove the redirect first.");
            }
            return new Plan(drafts ? ImportOutcome.DRAFTED : ImportOutcome.CREATED, null);
        }
        var found = existing.get();
        var post = found.post();
        if (found.sourceHash() == null) {
            return new Plan(
                    ImportOutcome.REFUSED,
                    "The Slug belongs to a post made on the platform, not imported; rename one of them.");
        }
        if (found.sourceHash().equals(prepared.hash())) {
            return new Plan(ImportOutcome.UNCHANGED, null);
        }
        if (post.status() == PostStatus.IN_REVIEW || post.status() == PostStatus.SCHEDULED) {
            return new Plan(
                    ImportOutcome.REFUSED, "The post is in review or scheduled here; send it back before importing.");
        }
        if (editedHere(post)) {
            return new Plan(
                    ImportOutcome.REFUSED,
                    "The post was edited on the platform since its last import (title, excerpt or body); keep one copy.");
        }
        if (post.status() == PostStatus.PUBLISHED && frontmatter.draft()) {
            return new Plan(
                    ImportOutcome.REFUSED,
                    "The post is published here but a draft in the source; the import never unpublishes.");
        }
        if (post.status() == PostStatus.PUBLISHED && drafts) {
            return new Plan(
                    ImportOutcome.REFUSED,
                    "The source now holds a source credit; the post is published here and the import never"
                            + " unpublishes.");
        }
        return new Plan(drafts ? ImportOutcome.DRAFTED : ImportOutcome.UPDATED, null);
    }

    /** True when the title, Excerpt or body differ from the newest {@code IMPORT} Revision (or there is none). */
    private boolean editedHere(Post post) {
        return store.newestImport(post.id())
                .map(revision -> !revision.title().equals(post.content().title())
                        || !revision.excerpt().equals(post.content().excerpt())
                        || !revision.bodyHtml().equals(post.body().html()))
                .orElse(true);
    }

    /**
     * The Series the frontmatter names must exist (on a dry run a warning: the Series request of the same run creates
     * it); a Post already a Lesson of another Series placed by hand is refused.
     */
    private String checkSeries(ImportedFrontmatter frontmatter, UUID postId, boolean dryRun, List<String> warnings) {
        if (frontmatter.series() == null) {
            return null;
        }
        var target = series.findBySlug(frontmatter.series());
        if (target.isEmpty()) {
            var message = "The series '" + frontmatter.series() + "' is not imported yet.";
            if (dryRun) {
                warnings.add(message + " The real import refuses the post unless the series import creates it.");
                return null;
            }
            return message + " Import content/series/" + frontmatter.series() + ".yaml first.";
        }
        if (postId != null) {
            var lesson = store.lessonOf(postId);
            if (lesson.isPresent()
                    && !lesson.get().seriesId().equals(target.get().id())
                    && !lesson.get().lesson().imported()) {
                return "The post is a lesson of another series placed on the platform; remove it there first.";
            }
        }
        return null;
    }

    /**
     * Every image the post stores (body and Cover), checked against the request before anything is written: the file is
     * there, its bytes match the {@code sha256}, and {@link ImageProcessor} accepts it (PNG or JPEG, size limits).
     */
    private Map<String, ProcessedImage> processImages(Prepared prepared, Map<String, byte[]> files) {
        var needed = new LinkedHashMap<String, BundleImages.Image>();
        for (var use : prepared.uses()) {
            needed.putIfAbsent(use.image().sha256(), use.image());
        }
        if (prepared.cover() != null) {
            needed.putIfAbsent(prepared.cover().sha256(), prepared.cover());
        }
        var processed = new LinkedHashMap<String, ProcessedImage>();
        for (var image : needed.values()) {
            var bytes = files.get(image.name());
            if (bytes == null) {
                throw new ImportRefusedException("image " + image.name() + " is missing from the request.");
            }
            if (!SourceHash.sha256(bytes).equals(image.sha256())) {
                throw new ImportRefusedException("image " + image.name() + " does not match its sha256.");
            }
            try {
                processed.put(
                        image.sha256(), processor.process(new ByteArrayInputStream(bytes), ImageLimits.standard()));
            } catch (BusinessException refused) {
                throw new ImportRefusedException(
                        "image " + image.name() + " cannot be imported: " + refused.getMessage());
            }
        }
        return processed;
    }

    /** The stored Post's id and Topics. */
    private record Stored(UUID postId, List<Topic> topics) {}

    private Stored write(
            ImportActor actor,
            String slug,
            ImportedFrontmatter frontmatter,
            Prepared prepared,
            Plan plan,
            Optional<ImportStore.ImportedPost> existing,
            Map<String, ProcessedImage> processed) {
        var now = clock.instant();
        var actorLabel = actor.id().toString();
        var keys = new LinkedHashMap<String, StorageKey>();
        processed.forEach((sha, image) -> keys.put(sha, store(image)));
        var html = prepared.body();
        for (var entry : keys.entrySet()) {
            html = html.replace(
                    BundleImages.PLACEHOLDER_PREFIX + entry.getKey() + ".png",
                    entry.getValue().publicUrl());
        }
        var clean = sanitizer.sanitize(html, SanitizerPolicy.POST);
        var source = frontmatter.content();
        var coverKey = prepared.cover() == null
                ? null
                : keys.get(prepared.cover().sha256()).value();
        var content = new PostContent(
                source.title(),
                source.excerpt(),
                source.kind(),
                source.errorText(),
                source.youtubeId(),
                source.repoRef(),
                coverKey,
                coverKey == null ? null : source.coverAlt());
        var body = new PostBody(clean.html(), clean.text());
        var publish = !frontmatter.draft() && plan.outcome() != ImportOutcome.DRAFTED;
        Post post;
        boolean newlyPublished;
        boolean firstPublication;
        if (existing.isEmpty()) {
            var status = publish ? PostStatus.PUBLISHED : PostStatus.DRAFT;
            post = new Post(
                    Ids.newId(),
                    slug,
                    content,
                    body,
                    status,
                    actor.id(),
                    publish ? frontmatter.publishedAt() : null,
                    null,
                    publish ? frontmatter.publishedAt() : null,
                    !frontmatter.draft(),
                    publish ? updatedContentAt(frontmatter) : null,
                    now,
                    now,
                    0);
            newlyPublished = publish;
            firstPublication = publish;
            try {
                store.insert(post, prepared.hash(), actorLabel);
            } catch (SlugTakenException taken) {
                throw new BusinessException(PostErrorCode.SLUG_TAKEN, "Another post took this Slug meanwhile.");
            }
        } else {
            var old = existing.get().post();
            var status = old.status();
            newlyPublished = false;
            firstPublication = false;
            if (status == PostStatus.DRAFT && publish) {
                status = PostStatus.PUBLISHED;
                newlyPublished = true;
                firstPublication = old.firstPublishedAt() == null;
            }
            var live = status == PostStatus.PUBLISHED;
            post = new Post(
                    old.id(),
                    slug,
                    content,
                    body,
                    status,
                    old.authorId(),
                    live ? frontmatter.publishedAt() : old.publishedAt(),
                    null,
                    live ? frontmatter.publishedAt() : old.firstPublishedAt(),
                    old.slugFrozen() || !frontmatter.draft(),
                    live ? updatedContentAt(frontmatter) : old.updatedContentAt(),
                    old.createdAt(),
                    now,
                    old.version());
            if (!store.update(post, old.version(), prepared.hash(), actorLabel)) {
                throw new BusinessException(
                        PostErrorCode.POST_VERSION_CONFLICT, "The post changed meanwhile; run the import again.");
            }
            post.stored();
        }
        insertImages(post.id(), prepared, source.coverAlt(), keys, processed, actorLabel, now);
        var found = topics.findOrCreate(frontmatter.topics(), actorLabel, now);
        topics.replaceForPost(post.id(), found.stream().map(Topic::id).toList(), now);
        revisions.append(post, RevisionReason.IMPORT, actorLabel, now);
        placeLesson(post, frontmatter, actorLabel, now);
        if (newlyPublished) {
            outbox.publish(
                    ContentModuleConfig.SCHEMA,
                    PostEvents.PUBLISHED,
                    PostEvents.VERSION,
                    new PostEvents.PostPublished(post.id(), post.slug(), firstPublication, post.publishedAt()));
        }
        record(actor, POST_IMPORTED, "post", post.id(), slug, plan.outcome(), now);
        return new Stored(post.id(), found);
    }

    /** {@code updatedAt} when it is later than the publication date, else null. */
    private static Instant updatedContentAt(ImportedFrontmatter frontmatter) {
        var updated = frontmatter.updatedAt();
        return updated != null && updated.isAfter(frontmatter.publishedAt()) ? updated : null;
    }

    /** Writes one processed image under {@code public/content/…}; a rolled-back transaction removes the file. */
    private StorageKey store(ProcessedImage image) {
        var key = StorageKey.newKey(Area.PUBLIC, KEY_PREFIX, image.format().extension(), clock);
        storage.put(key, new ByteArrayInputStream(image.bytes()), image.size());
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        storage.delete(key);
                    }
                }
            });
        }
        return key;
    }

    /** One {@code post_images} row per stored image, held by the Post, with the alt of its first use (or the Cover's). */
    private void insertImages(
            UUID postId,
            Prepared prepared,
            String coverAlt,
            Map<String, StorageKey> keys,
            Map<String, ProcessedImage> processed,
            String actor,
            Instant now) {
        var alts = new LinkedHashMap<String, String>();
        for (var use : prepared.uses()) {
            alts.putIfAbsent(use.image().sha256(), use.alt());
        }
        if (prepared.cover() != null) {
            alts.putIfAbsent(prepared.cover().sha256(), coverAlt);
        }
        for (var entry : keys.entrySet()) {
            var image = processed.get(entry.getKey());
            images.insert(new PostImageStore.PostImage(
                    Ids.newId(),
                    entry.getValue().value(),
                    alt(alts.get(entry.getKey())),
                    image.width(),
                    image.height(),
                    image.size(),
                    postId,
                    now,
                    actor));
        }
    }

    private static String alt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        var stripped = value.strip();
        return stripped.codePointCount(0, stripped.length()) <= ALT_MAX
                ? stripped
                : stripped.substring(0, stripped.offsetByCodePoints(0, ALT_MAX));
    }

    /**
     * The Post's Lesson place (decision 12): the Series' imported Lessons ordered by {@code seriesPosition}, then date,
     * then Slug, as positions 1…n, followed by the Lessons placed by hand in their order. A Post that left its Series in
     * the source leaves it here when the import had placed it.
     */
    private void placeLesson(Post post, ImportedFrontmatter frontmatter, String actor, Instant now) {
        var current = store.lessonOf(post.id());
        UUID targetId = frontmatter.series() == null
                ? null
                : series.findBySlug(frontmatter.series()).orElseThrow().id();
        var leaving = current.filter(
                lesson -> lesson.lesson().imported() && !lesson.seriesId().equals(targetId));
        var lockIds = new ArrayList<UUID>();
        leaving.ifPresent(lesson -> lockIds.add(lesson.seriesId()));
        if (targetId != null) {
            lockIds.add(targetId);
        }
        lockIds.sort(Comparator.naturalOrder());
        lockIds.forEach(id -> series.lockById(id).orElseThrow());
        if (leaving.isPresent()) {
            var rest = store.lessons(leaving.get().seriesId()).stream()
                    .filter(lesson -> !lesson.postId().equals(post.id()))
                    .toList();
            store.saveLessons(leaving.get().seriesId(), ordered(rest), actor, now);
        }
        if (targetId == null) {
            return;
        }
        var createdAt = current.filter(lesson -> lesson.seriesId().equals(targetId))
                .map(lesson -> lesson.lesson().createdAt())
                .orElse(now);
        var lessons = new ArrayList<>(store.lessons(targetId).stream()
                .filter(lesson -> !lesson.postId().equals(post.id()))
                .toList());
        lessons.add(new LessonSource(
                post.id(), 0, frontmatter.seriesPosition(), frontmatter.publishedAt(), post.slug(), createdAt));
        store.saveLessons(targetId, ordered(lessons), actor, now);
    }

    private static List<LessonSource> ordered(List<LessonSource> lessons) {
        var result = new ArrayList<LessonSource>();
        lessons.stream()
                .filter(LessonSource::imported)
                .sorted(Comparator.comparing(LessonSource::sourcePosition)
                        .thenComparing(LessonSource::sourceDate)
                        .thenComparing(LessonSource::slug))
                .forEach(result::add);
        lessons.stream()
                .filter(lesson -> !lesson.imported())
                .sorted(Comparator.comparingInt(LessonSource::position))
                .forEach(result::add);
        return result;
    }

    private PostImportResult refused(
            String slug, UUID postId, List<ImportedTopic> plannedTopics, String reason, List<String> warnings) {
        return new PostImportResult(slug, ImportOutcome.REFUSED, postId, List.of(reason), warnings, plannedTopics);
    }

    private static List<ImportedTopic> views(List<Topic> list) {
        return list.stream()
                .map(topic -> new ImportedTopic(topic.name(), topic.slug()))
                .toList();
    }

    private void record(
            ImportActor actor,
            String action,
            String targetType,
            UUID targetId,
            String slug,
            ImportOutcome outcome,
            Instant at) {
        var after = new LinkedHashMap<String, Object>();
        after.put("slug", slug);
        after.put("outcome", outcome.name());
        var member = members.find(Set.of(actor.id())).get(actor.id());
        audit.record(
                ContentModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        member == null ? actor.id().toString() : member.handle(),
                        action,
                        targetType,
                        targetId.toString(),
                        actor.ip(),
                        null,
                        after,
                        at));
    }
}
