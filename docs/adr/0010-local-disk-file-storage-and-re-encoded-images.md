# 0010. File storage port with a local-disk adapter; every image re-encoded to strip metadata

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-06, CMS-07, JRN-06

## Context

Uploads: post images, avatars, forum images, journal screenshots (private, often pasted from the clipboard), images of
shared trades, data exports. Azure Blob is dropped (ADR 0003). Journal screenshots may carry EXIF data (location, device)
that must never be kept. The VPS has 40 GB of disk, and the uploads are backed up to R2 every night (ADR 0018).

## Decision

1. `common.storage.FileStorage` (put a stream under a key, open, size, exists, delete) with one adapter,
   `LocalDiskFileStorage`, rooted at `FILE_STORAGE_ROOT` (the `uploads` volume). Two areas: `public/` served by Caddy at
   `/media/<key>` (immutable keys, long cache), `private/` served only through the app after the owner check.
2. Keys are generated, never taken from the client: `<module-prefix>/<yyyy>/<uuid>.<ext>`; a module accepts a key only with
   its own prefix. A path that normalises outside the root is refused.
3. Uploads go through the app (multipart, at most 10 MB): the size and the dimensions are read from the image header first
   (at most 40 megapixels), the image is decoded by the JDK's ImageIO and **re-encoded** (PNG stays PNG, JPEG becomes
   JPEG quality 0.9), which drops EXIF, XMP and ICC metadata. Only PNG and JPEG are accepted (ImageIO reads no WebP);
   a clipboard paste is PNG.
4. A per-user quota is checked before the write (journal: 500 MB; forum: 50 MB; settable in site settings).
5. A replaced or deleted file is removed after the commit; an orphan sweep (weekly) deletes files no row refers to.

## Consequences

- No outside storage, no new library; S3-compatible storage is one more adapter if the disk ever runs short.
- The app streams bytes it could hand to a CDN; Caddy serves the public area directly, so only private files pass the JVM.
- WebP and HEIC uploads are refused with a clear message; converting them needs a library (not planned).
