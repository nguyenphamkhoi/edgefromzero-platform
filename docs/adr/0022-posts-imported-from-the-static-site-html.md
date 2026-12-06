# 0022. Posts are imported from the static site's built HTML and the MDX frontmatter, without a Markdown library

- Status: Accepted
- Date: 2026-12-06
- Feature: MIG-01

## Context

The old posts are MDX files (`content/posts/<slug>/index.mdx`) with YAML frontmatter, rendered by Astro with its own
plugins: heading ids, `[t=m:ss]` timestamp markers turned into YouTube links, copy buttons, Shiki highlighting,
`> **Note:**` callouts. Re-rendering MDX in Java needs a Markdown library (outside the stack) and would never match Astro's
output exactly.

| Option | Why not chosen |
|---|---|
| A Java Markdown library (flexmark, commonmark-java) | Outside the stack; MDX features and Astro's plugins would be re-implemented and differ |
| Converting in the browser | The import must run in CI and be repeatable |

## Decision

1. The importer (`scripts/import-blog.sh`, Phase 4) builds the old site from a read-only checkout (`npm ci && npm run
   build` in a temporary copy of `../edgefromzero.dev`), then calls the admin import endpoint with, per post: the
   frontmatter (read from the MDX file with SnakeYAML, already in Spring Boot) and the rendered `<article>` of
   `dist/posts/<slug>/index.html`.
2. The content module converts that HTML with jsoup to the platform's allowlist (ADR 0009): Shiki `<pre>` back to
   `<pre><code class="language-x">` with plain text; `> **Note:**` blockquotes to `data-callout` blocks; the YouTube facade
   to `data-youtube-id`; timestamp links kept as links to `youtube.com/watch?v=<id>&t=<s>`; images copied into storage
   and re-pointed to `/media/`; then the sanitizer runs as for any post.
3. Slugs are the folder names, unchanged; `publishedAt`, `updatedAt`, `kind`, `topics`, `series`, `seriesPosition`,
   `youtubeId`, `repoRef`, `errorText`, `cover` map to columns; `draft: true` posts are imported as drafts.
4. The import is idempotent: a post whose source hash did not change is skipped; a changed one becomes a new revision.

## Consequences

- No new library; the imported HTML is what readers see today, minus colours.
- The importer needs Node and the old repository on the machine that runs it (the owner's machine or a CI job).
