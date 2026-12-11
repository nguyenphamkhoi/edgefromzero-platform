# NTF-08 — Template editor

| | |
|---|---|
| Phase | 2 — Community |
| Module | notification (+ frontend) |
| Status | Planned |
| Depends on | NTF-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, NTF-08 |

Slices: A notification · C frontend

## 1. Goal

An Administrator edits the wording of any email template in the admin area, sees which variables it may use, previews it with sample
values, and cannot save anything that breaks the allowlist.

## 2. API

All `TEMPLATE_EDIT` (staff token, `mfa: true`), under `/api/v1/admin/email-templates`.

| Method | Path | Request | Success | Errors (`code`) |
|---|---|---|---|---|
| GET | `` (`listEmailTemplates`) | — | `200 [{code, subject, variables, edited, updatedAt}]` | `403` |
| GET | `/{code}` (`getEmailTemplate`) | — | `200 {code, subject, bodyHtml, bodyText, variables, version}` | `403`, `404 NOT_FOUND` |
| PUT | `/{code}` (`updateEmailTemplate`) | `{subject, bodyHtml, bodyText, version}` | `200` the template | `400 TEMPLATE_INVALID`, `400 VALIDATION_FAILED`, `403`, `404`, `409 TEMPLATE_VERSION_CONFLICT` |
| POST | `/{code}/preview` (`previewEmailTemplate`) | `{subject, bodyHtml, bodyText}` (unsaved) | `200 {subject, html, text}` | `400 TEMPLATE_INVALID`, `403`, `404` |

## 3. Rules and acceptance criteria

- [ ] Administrators edit email templates with the variable list, a preview with sample values and the allowlist check (`400 TEMPLATE_INVALID`)
- [ ] The list shows every code of `SeedTemplates.CODES`, the account templates of NTF-03 and the `NOTIFY_*`, `NOTIFY_DIGEST`, `NEWSLETTER_CONFIRM` and `NEWSLETTER_ISSUE` templates of NTF-04 to NTF-07 (a test compares the list with `CODES`); `edited` is true when subject or bodies differ from the seed files (derived)
- [ ] The variable list is read-only (it names what the code fills in); a save runs `TemplateCheck` (NTF-03, as extended by NTF-05 for `th:each` and NTF-07 for `bodyHtml`) on the subject, the HTML and the text and a refusal is `TemplateInvalidException` → `400 TEMPLATE_INVALID` with a `detail` that names the construct, never an internal class (derived)
- [ ] Beyond the allowlist: a template that declares `link` or `unsubscribeUrl` must use it in both bodies (a verification email without its link is refused); `<script>`, `<iframe>`, `<object>`, `<embed>`, `<form>`, attributes `on*` and `javascript:` addresses are refused; subject at most 200 characters, each body at most 100 kB, a subject is one line (derived)
- [ ] An attack table is tested and refused: `th:utext` on any variable but `bodyHtml`, `th:attr`, `th:with`, `th:replace`, `th:insert`, `th:inline`, `[(…)]`, `*{…}`, `#{…}`, `@{…}`, `~{…}`, `__${…}__`, `${#ctx}`, `T(java.lang.Runtime)`, method calls, a variable that is not declared (derived)
- [ ] Preview renders the unsaved text with sample values per variable name (`displayName` "Alex", links `<siteUrl>/example`, numbers, two list items, a short paragraph for `bodyHtml`, anything else `sample <name>`), through the real renderer, and sends nothing; a preview of an invalid text is `400 TEMPLATE_INVALID` (derived)
- [ ] Save writes `email_templates.subject`, `body_html`, `body_text` with optimistic locking (`version`); a stale version → `409 TEMPLATE_VERSION_CONFLICT`; the next render uses the new text at once (no cache), and a failed save leaves the old text untouched; an edit survives a restart because the seeds insert `ON CONFLICT DO NOTHING` (derived)
- [ ] Audit `email-template.updated` (actor the Administrator, target `email-template`/code, `before`/`after` `{subject}` and `changed` listing the fields), no body text in the entry (derived)

## 4. Data and events

No migration (the table is NTF-03's; reserved file prefix `V2026121212`). `notification.email_templates` (`subject`, `body_html`, `body_text`, `version`, `variables` read-only). Events: publishes
`notification.audit.recorded` through `AuditRecorder`; none subscribed.

## 5. Security

`TEMPLATE_EDIT` on every method; every save and preview passes the allowlist, so a template cannot reach beans, static methods, files or the template engine's fragments (server-side template injection is the main risk of this feature).
Previews are HTML shown to the Administrator only inside a sandboxed iframe without scripts. Templates hold no secret. Account emails stay editable but keep their links (rule above). Audit `email-template.updated`.

## 6. Frontend

Admin group, menu item "Email templates" gated `<Can perm="TEMPLATE_EDIT">`: `/admin/email-templates` (table: code, subject, "edited", last change) and `/admin/email-templates/:code`
(`features/emailtemplates`): fields for subject, HTML and text in plain `<textarea>` (no editor library), a side list of variables with a button "Insert" that puts `[[${name}]]` at the caret,
"Preview" (HTML in `<iframe sandbox="" srcdoc>`, text in `<pre>`), "Save"; `TEMPLATE_INVALID` and the version conflict shown inline with the `detail`; unsaved-change guard. Labels and keyboard use; tests for insert, preview and error display.

## 7. Result
