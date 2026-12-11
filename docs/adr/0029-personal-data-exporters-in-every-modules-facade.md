# 0029. Personal-data exporters are one interface implemented in each module's facade

- Status: Accepted
- Date: 2026-12-10
- Feature: IDN-12 (plan decision 20)

## Context

The member's data export spans every module, but identity owns the request and the ZIP, and modules may not read each
other's schemas (B1) or call each other's application services (B2).

## Decision

`common.export.PersonalDataExporter` returns one named section as JSON plus the keys of files to include. Each module
implements it in its `facade` package; identity collects every bean and writes one ZIP (`identity.json`,
`notification.json`, `content.json`, `forum.json`, `journal.json`, the avatar) in the job `identity.exports`. Content, forum
and journal return an empty section until their phases, each of which adds its data to its definition of done.

## Consequences

- A new module data store is exported by adding an implementation, with no change to identity.
- The interface holds no business logic, so it fits `common` (B5); the journal's data still leaves the module only through
  the owner's own export (B7).
