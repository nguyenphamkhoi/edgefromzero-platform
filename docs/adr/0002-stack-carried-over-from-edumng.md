# 0002. The technology stack is carried over from EduMng

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-01

## Context

The owner already builds EduMng with a stack, a set of patterns and a workflow that work. A second project on a different
stack would double what has to be learned and kept up to date.

## Decision

The stack of ARCHITECTURE §2, taken from EduMng:

- **Backend:** Java 21, Spring Boot 3.5, PostgreSQL 16 + Flyway, Spring Security with JWT RS256 issued in-house
  (ADR 0005), MapStruct, Bean Validation, jsoup (sanitizer, ADR 0009) and TipTap (editor), a `FileStorage` port
  (ADR 0010), Spring Mail + the Thymeleaf engine for email templates only (ADR 0011), ShedLock, Testcontainers, ArchUnit,
  JaCoCo.
- **Frontend:** React 18, Vite, TanStack Query, Zustand, React Router, react-hook-form + zod, Ant Design; Vitest and
  Playwright.
- **Carried with them**, because the parts above use them in EduMng: springdoc-openapi and openapi-typescript (generated
  API types), axios (the API client with its refresh interceptor), dayjs (Ant Design's date pickers), Spotless, ESLint and
  Prettier, pnpm through corepack, Mailpit as the local SMTP server.
- **Not carried:** Lombok (records and explicit constructors are enough for new code), OpenFeign and Resilience4j (no
  service calls), Apache POI and Flying Saucer (no Excel or PDF), Redis, RabbitMQ, Azure Blob (ADR 0003).

Thymeleaf renders email templates only; no page is rendered on the server (ADR 0013).

## Consequences

- EduMng's patterns (outbox, inbox, token service, sanitizer, upload checks, mail delivery job) can be re-written here
  from known designs, adapted to one process.
- A library outside this list needs the owner's approval: until then the feature takes the option that needs none, and the
  question goes to `docs/WAITING_ON_USER.md`.
