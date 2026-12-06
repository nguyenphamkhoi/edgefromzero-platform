# 0003. No RabbitMQ, Redis, Azure Blob, tracing export, API gateway or Kubernetes

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-01

## Context

EduMng's microservices ran RabbitMQ, Redis, Azure Blob Storage, Jaeger through OpenTelemetry, a Spring Cloud Gateway and a
Kubernetes design. The platform runs one process on a 4 GB VPS for about 5 USD a month: every extra container costs memory,
upgrades and attention.

## Decision

| Dropped | Replaced by |
|---|---|
| RabbitMQ | In-process delivery from a transactional outbox (ADR 0004) |
| Redis | PostgreSQL for refresh-token families, single-use tokens and attempt counters; memory for request rate limits (ADR 0006) |
| Azure Blob Storage | A `FileStorage` port with a local-disk adapter on a Docker volume; backups to Cloudflare R2 (ADR 0010, ADR 0018) |
| Jaeger / OpenTelemetry export | JSON logs with a request id; Micrometer metrics on the management port |
| API gateway | Caddy (TLS, static files, reverse proxy) and the app's own filters (rate limit, request id, CORS not needed: one origin) |
| Kubernetes | Docker Compose on one VPS (ADR 0016) |

## Consequences

- Three containers in production (Caddy, app, PostgreSQL) plus a backup job.
- Everything that Redis did must be correct in PostgreSQL under concurrency: row locks and single-statement upserts
  (ADR 0006).
- A second app instance is possible later (ShedLock, `SKIP LOCKED` relay), but the in-memory rate limits and the local
  disk would then need a shared store: a new ADR at that time.
