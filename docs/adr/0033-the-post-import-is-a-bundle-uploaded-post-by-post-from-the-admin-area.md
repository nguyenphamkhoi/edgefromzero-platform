# 0033. The post import is a bundle built by a script and uploaded post by post from the admin area

- Status: Accepted
- Date: 2026-12-12
- Feature: MIG-01

## Context

[ADR 0022](0022-posts-imported-from-the-static-site-html.md) decided that the old posts are imported from the static
site's built HTML and their MDX frontmatter, by a script that "calls the admin import endpoint". Three points stayed open:

- **Authentication.** The import endpoint is an Administrator's action, and staff tokens need a second factor (TOTP) and
  live 15 minutes in the browser's memory (ADR 0005). A script cannot log in with TOTP without holding the secret, and
  copying a short-lived token out of the browser is fragile.
- **Idempotency.** A hash of the built HTML changes whenever the old site is rebuilt (asset file names carry content
  hashes), so "skip unchanged posts" would mark every post changed.
- **Images.** Astro writes optimised copies of a post's images under `/_astro/<name>.<hash>.<ext>`, often as WebP, which
  the platform's image re-encoding (ImageIO, PNG and JPEG only, [ADR 0010](0010-local-disk-file-storage-and-re-encoded-images.md))
  cannot read.

| Option | Why not chosen |
|---|---|
| The script calls the API with a token | Needs a TOTP secret or a copied 15-minute token on the command line |
| A command inside the app container | No dry run to look at, a second Spring context next to the running app, and the owner must copy files to the VPS |
| One upload of the whole bundle | Exceeds the upload limits by far (images); one failure loses the whole run |

## Decision

1. `scripts/import-blog.sh <old-repo> <out-dir>` builds the old site in a temporary copy (as ADR 0022) and writes an
   **Import bundle**: `bundle.json` (`formatVersion` 1, `sourceCommit`, the series YAML texts, and per post its Slug, raw
   frontmatter text, built page HTML and image list with `sha256`) and the original image files of each post. It only
   collects; it parses nothing.
2. The Administrator opens `/admin/import/posts`, picks the bundle folder, and the SPA sends the series, then **one
   request per post** (`multipart`: the post's JSON part and its image files), first all with `dryRun=true`, then the
   real import of the posts the dry run would create or update. A request may reach 60 MB on this path only.
3. The server parses the frontmatter (SnakeYAML) and the page (jsoup), converts it as ADR 0022 says, stores the original
   images through `ImageProcessor`, and computes the **Source hash** over the canonical result (the mapped fields, the
   converted body with image references replaced by the images' `sha256`, the Cover's `sha256`): equal to the stored
   one → nothing is written. A post edited on the platform since its last import is refused rather than overwritten; the
   import never deletes or unpublishes.

## Consequences

- No token handling in scripts; the import is an ordinary TOTP-protected admin action with a dry run on screen and an
  audit entry per post.
- A re-run after a rebuild of the old site changes nothing unless the content changed.
- Images in another format than PNG or JPEG refuse their post until converted.
- The browser needs a folder picker (`webkitdirectory`, supported by current Chrome, Firefox, Safari and Edge).
