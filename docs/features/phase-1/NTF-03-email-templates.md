# NTF-03 — Email templates

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | notification |
| Status | Done |
| Depends on | NTF-02 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, NTF-03 |

## 1. Goal

Every account email has a template in the database, rendered with only its listed variables, so identity's events turn
into finished emails without code changes per wording.

## 2. API

No HTTP endpoint (the editor is NTF-08, Phase 2). Inside notification: `EmailTemplateRenderer.render(code, Map<String,
Object> variables)` → subject, HTML, text; used by `EmailDeliveryService` (NTF-02).

## 3. Rules and acceptance criteria

- [x] `notification.email_templates` seeded for the account emails (verify, reset, already registered, email change, export
      ready, deletion scheduled, invitation); rendered with the allowlist check; a seed that fails the check fails the build
- [x] Codes and variables (derived; `siteName` and `siteUrl` are always available):
      `ACCOUNT_VERIFY_EMAIL` (`displayName`, `link`, `expiresInHours`), `ACCOUNT_RESET_PASSWORD` (`displayName`, `link`,
      `expiresInMinutes`), `ACCOUNT_ALREADY_REGISTERED` (`displayName`, `loginUrl`, `resetUrl`),
      `ACCOUNT_EMAIL_CHANGE_CONFIRM` (`displayName`, `link`, `newEmail`), `ACCOUNT_EMAIL_CHANGE_NOTICE` (`displayName`,
      `newEmailMasked`), `ACCOUNT_EXPORT_READY` (`displayName`, `link`, `expiresInHours`), `ACCOUNT_DELETION_SCHEDULED`
      (`displayName`, `deletionDate`, `loginUrl`), `ACCOUNT_INVITATION` (`link`, `expiresInDays`)
- [x] Rendering: Thymeleaf `TemplateEngine` with a `StringTemplateResolver` only (no file, no Spring view); HTML mode for the
      body, TEXT mode for text and subject (derived, ADR 0011)
- [x] Allowlist check: only `th:text`, `th:href` and `[[${…}]]` inlined text; every expression is exactly `${name}` with
      `name` in the template's `variables` list; no `th:utext`, `th:attr`, `th:with`, `*{}`, `#{}`, `@{}`, `~{}`, `__…__`,
      method calls or `T(…)`; refusals are a `TemplateInvalidException` (`400 TEMPLATE_INVALID` once NTF-08 exposes it)
      (derived)
- [x] Rendering with a missing variable fails (no empty link in an email) (derived)
- [x] Seed source (plan decision 11): `src/main/resources/email-templates/<CODE>.subject.txt`, `<CODE>.html`,
      `<CODE>.txt`, `<CODE>.json` (the variable list); a Flyway Java migration `V202612070121__SeedAccountEmailTemplates`
      (in the notification module's migration package, added to its Flyway `locations`) inserts each code once
      (`ON CONFLICT (code) DO NOTHING`, so an Administrator's edit survives); `SeededTemplatesTest` (unit, no database)
      runs the check over every file set (derived)
- [x] English text, short, the site's tone; no tracking pixel, no remote image (derived)
- [x] ARCHITECTURE §4: the line `mail/ # nothing …` becomes `email-templates/ # seed source of
      notification.email_templates` (derived, gap 10)

## 4. Data and events

Migrations `V202612070120__notification_email_templates.sql` (`email_templates` (S, V): `code VARCHAR(64)`,
`subject VARCHAR(200)`, `body_html TEXT`, `body_text TEXT`, `variables JSONB`; `email_templates_code_uq`) and the Java
migration `V202612070121__SeedAccountEmailTemplates`. DATABASE §8 updated. No events.

## 5. Security

Variables are escaped by `th:text`; links are built by identity from `APP_PUBLIC_URL` only. A template can never reach
beans, static methods or files.

## 6. Frontend

—

## 7. Result

Built in `com.edgefromzero.notification.email`:

- `domain`: `EmailTemplate`, `TemplateCheck` (the allowlist: `th:text`, `th:href`, `[[${name}]]`, every expression exactly
  `${name}` of the template's variables plus `siteName`/`siteUrl`; `th:utext`, `th:attr`, `th:with`, `*{}`, `#{}`, `@{}`,
  `~{}`, `__`, `[(`, `[#`, method calls and `T(` refused), `TemplateInvalidException` (`TEMPLATE_INVALID`, 400),
  `SeedTemplates` (reads and checks `email-templates/<CODE>.{subject.txt,html,txt,json}`).
- `infrastructure`: `TemplateRendering` (two Thymeleaf engines over `StringTemplateResolver`, HTML and TEXT; checks again
  before each render; a missing variable throws `IllegalArgumentException`; the subject is collapsed to one line),
  `EmailTemplateRenderer` (implements NTF-02's `EmailRenderer` from `notification.email_templates`); the stand-in
  `UnavailableEmailRenderer` is deleted. `siteName` comes from `platform.site-name` (default `EdgeFromZero`), `siteUrl` from
  `platform.public-url` (default `APP_PUBLIC_URL`, then localhost); both are read with defaults, no new `application.yml` key.
- Migrations `V202612070120__notification_email_templates.sql` and the Java migration
  `db.migration.notification.V202612070121__SeedAccountEmailTemplates` (same classpath folder as the module's SQL, so no
  `locations` change). Eight seeds under `src/main/resources/email-templates/`, no images and no links beyond the variables.
- `org.thymeleaf:thymeleaf` added to `pom.xml` (version from Spring Boot; ARCHITECTURE section 2 lists Thymeleaf).

Deviations: the renderer class is `EmailTemplateRenderer`, implementing NTF-02's `EmailRenderer` port. The `__` token is
refused anywhere in a template, also in plain text.

Checks: `./mvnw clean verify -Dmodule=notification` green (59 unit and architecture tests, among them `TemplateCheckTest`,
`SeededTemplatesTest`, `TemplateRenderingTest`). `EmailTemplatesIT` (5 tests: seed inserted once, an edit survives,
rendering, unknown code, missing variable) is written but skipped, no Docker. On the work machine:
`(cd backend && ./mvnw clean verify -Dmodule=notification -Dit.requireDocker=true)`.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
