-- MIG-01 (Phase 4 decision 12): the place the old site gave an imported Lesson. The import adds one Post at a time and
-- a re-import reorders, so every imported Lesson keeps its frontmatter seriesPosition and date: the import orders a
-- Series' imported Lessons by (source_position, source_date, post Slug), then the Lessons placed by hand in their order.
-- Both are NULL for a Lesson placed by hand (CMS-04). Expand only: the previous image never reads or writes them.

ALTER TABLE content.series_lessons
    ADD COLUMN source_position INTEGER,
    ADD COLUMN source_date     TIMESTAMPTZ,
    ADD CONSTRAINT series_lessons_source_chk
        CHECK ((source_position IS NULL) = (source_date IS NULL) AND (source_position IS NULL OR source_position >= 1));
