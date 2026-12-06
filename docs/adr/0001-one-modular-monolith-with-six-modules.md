# 0001. One modular monolith with six modules, one schema each, boundaries tested by ArchUnit

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-01

## Context

The platform joins three products with different data and different privacy needs: a blog, a community forum and a
private trading journal. One person builds and runs it on a budget of about 5 USD a month. EduMng showed both ends: six
microservices that never reached production because of their cost, and a modular-monolith copy that fits a small VPS.

| Option | Why not chosen |
|---|---|
| Microservices | A JVM, a database and a broker per service: several times the RAM of a 4 GB VPS, and a network hop for every cross-feature read |
| A plain monolith without boundaries | The journal's private data would sit one `JOIN` away from forum code; nothing would stop the modules growing into one another |
| Spring Modulith | A new library; ArchUnit already does the checks in EduMng |
| One database per module | Six connection pools and six backups for one small server |

## Decision

One Spring Boot application, `backend/`, with the modules **identity, content, forum, journal, notification, admin**, plus
`common` (no business logic) and `app` (the application class and cross-module web concerns). One PostgreSQL database
`platform` with **one schema per module** and one Flyway history per schema. The boundary rules B1–B7 of ARCHITECTURE §3.1
hold, and three tests enforce them from Phase 1: `ModuleBoundaryTest` (ArchUnit: another module only through its
`facade` package of interfaces and records; `common` depends on no module; nothing depends on `app`), `ArchitectureTest`
per module (package by feature, a clean `domain`), and `ModuleSqlBoundaryTest` (a module's SQL and migrations name no other
module's schema). The connection's `search_path` is `public`, which holds no table, so an unqualified table name fails.

Unlike EduMng's copy, which kept snapshot tables to stay byte-identical with its microservices, data of another module that
a page shows is read through the owner's facade in one batched call per page (B4). A local copy fed by events is added only
when a query must filter or sort by the other module's data.

## Consequences

- One JVM, one image, one database, one backup: the whole platform fits the VPS with room to spare.
- A module can later be cut out into its own service along a line that already exists (its schema, its facade, its events).
- Facade calls are in-process and cannot fail by network; they still cost one query per call, so list pages batch them.
- The boundary tests make a wrong import or a cross-schema query fail the build, not a review.
