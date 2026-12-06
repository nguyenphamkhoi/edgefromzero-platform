# OPS-06 — File storage and images

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | common |
| Status | Done |
| Depends on | OPS-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-06 |

## 1. Goal

Modules store uploads through one port on the local disk, and every uploaded image is checked from its header and
re-encoded so no metadata survives.

## 2. API

No HTTP endpoint of its own (modules expose uploads). Java API:

| Type (`com.edgefromzero.common.storage`) | Use |
|---|---|
| `FileStorage` (`put(StorageKey, InputStream, long size)`, `open`, `size`, `exists`, `delete`) | Port; `LocalDiskFileStorage` adapter rooted at `FILE_STORAGE_ROOT` |
| `StorageKey.newKey(Area area, String modulePrefix, String ext)` | `public`/`private` + `<prefix>/<yyyy>/<uuid>.<ext>`; `StorageKey.parse(String, expectedPrefix)` refuses another prefix |
| `ImageProcessor.process(InputStream, ImageLimits)` → `ProcessedImage` (bytes, format, width, height) | Header check, decode, re-encode; optional `cropSquare(int size)` (IDN-11) |
| `StorageQuota` port (`used(userId, module)`) checked by `QuotaGuard.check(used, adding, limit)` | Per-user quota; each module counts its own usage |

## 3. Rules and acceptance criteria

- [ ] `FileStorage` port with the local-disk adapter (ADR 0010); PNG and JPEG only, ≤ 10 MB, ≤ 40 MP checked from the header
      before decoding; re-encoded without EXIF (a test image with GPS EXIF comes out without it); keys generated with the
      module prefix; path traversal refused; per-user quota; public files under `/media/`
- [ ] Format by magic bytes, not by name or `Content-Type`; dimensions from `ImageReader.getWidth/getHeight` before
      `read` (derived)
- [ ] Re-encode: PNG → PNG, JPEG → JPEG quality 0.9 (`ImageWriteParam`), colour model normalised to RGB/ARGB (derived,
      ADR 0010)
- [ ] Errors: `400 IMAGE_INVALID` (not PNG/JPEG, undecodable), `413 IMAGE_TOO_LARGE` (bytes or megapixels),
      `409 QUOTA_EXCEEDED` (derived)
- [ ] Multipart limit `spring.servlet.multipart.max-file-size=10MB`, `max-request-size=11MB`; a larger request →
      `413 IMAGE_TOO_LARGE` as `ProblemDetail` (derived)
- [ ] Path safety: the resolved path is normalised and must start with the root; keys only `[a-z0-9/-]+\.(png|jpg|zip)`;
      a test with `../`, absolute paths and encoded separators (derived)
- [ ] Writes go to a temporary file in the same directory, then an atomic move; a replaced or deleted file is removed after
      the commit (`TransactionSynchronization.afterCommit`) (derived, ADR 0010 point 5)
- [ ] Locally (plan decision 33): the `local` profile maps `GET /media/**` to `FILE_STORAGE_ROOT/public/` (read-only,
      `Cache-Control: public, max-age=31536000, immutable`); production serves `/media` from Caddy (OPS-07) (derived)
- [ ] `FILE_STORAGE_ROOT` in LOCAL_DEVELOPMENT.md and `.env.example` (derived)
- [ ] Tests (unit, temporary directory): EXIF/GPS JPEG in → no `APP1` segment out; PNG text chunks dropped; a 50 MP header
      refused before decoding; a GIF and a renamed text file refused; traversal refused; prefix mismatch refused; quota

## 4. Data and events

No migration, no event (quota usage is counted by each module: avatars in identity, IDN-11).

## 5. Security

Keys are never taken from the client. Private files are only streamed by a module after its owner check. The decoder
never sees an image over the limits.

## 6. Frontend

—

## 7. Result

Built in `com.edgefromzero.common.storage`: `FileStorage` + `LocalDiskFileStorage` (temp file in the target directory,
atomic move, declared size checked), `StorageKey` (`newKey(area, prefix, ext, clock)`, `parse(value, prefix)`, key pattern
`(public|private)/[a-z0-9-]+(/[a-z0-9-]+)+\.(png|jpg|zip)`, `publicUrl()`), `ImageProcessor` (magic bytes, header
dimensions before decoding, re-encode with no metadata, `ImageLimits.cropSquare(size)`), `StorageQuota` + `QuotaGuard`,
`AfterCommitDeletion`, `StorageErrorCode` (`IMAGE_INVALID`, `IMAGE_TOO_LARGE`, `QUOTA_EXCEEDED`, `STORAGE_KEY_INVALID`),
`StorageConfig` (adapter bean; `local` profile maps `GET /media/**` to `<root>/public/`, one year, `immutable`).
`GlobalExceptionHandler` answers `MaxUploadSizeExceededException` as `413 IMAGE_TOO_LARGE`; `application.yml` has the
multipart limits and `platform.storage.root: ${FILE_STORAGE_ROOT:./uploads}`.

- `StorageKey.newKey` takes a `Clock` (rule: never `Instant.now()`), so the spec's three-argument form has a fourth argument.
- Only the local adapter exists (ADR 0010); no S3/R2 adapter, so no new row in WAITING_ON_USER.md.
- Tests (`./mvnw clean verify -Dmodule=common`: 100 unit tests green, ITs skipped without Docker, spotless clean): GPS EXIF
  JPEG out without APP1, PNG text chunk dropped, 50 MP header refused before decoding, GIF / text / truncated / empty
  refused, traversal and encoded separators refused, prefix mismatch, quota edge and overflow, atomic put, after-commit delete.
- Not covered by a test: the `local` `/media` resource mapping and the 413 handler need a Spring web context; the `local`
  profile file (OPS-04) must not override `platform.storage.root`, and the security rules must let `GET /media/**` through.
- Not done here because the files do not exist on this branch yet: the `FILE_STORAGE_ROOT` line in
  `docs/LOCAL_DEVELOPMENT.md` (OPS-04) and `deploy/prod/.env.example` (OPS-08/09).

