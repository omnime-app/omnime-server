# AGENTS.md

Instructions for any AI coding agent working in this repository. Tool-specific entry points
(`CLAUDE.md`, and any equivalent for other agents) should point here rather than duplicate it.

## Project

Omnime — Spring Boot 3.5 / Java 21 multi-module backend for an AI-first multimodal scheduling service.
Group `com.jaeychoi`, base package `com.jaeychoi.omnime`. Every module's sources live under
`<module>/src/main/java/com/jaeychoi/omnime/...`.

## Build

Gradle wrapper (Gradle 9.3, Java 21 toolchain):

```bash
./gradlew build                  # compile + test + spotlessCheck, all modules
./gradlew :app:api:bootRun       # run the API
./gradlew spotlessApply          # fix formatting before committing
./gradlew :infrastructure:ai:test --tests FallbackAiGatewayTest
```

Formatting is enforced by Spotless (palantir-java-format) and `spotlessCheck` runs as part of
`build` — a formatting drift fails the build. Run `./gradlew spotlessApply` rather than hand-fixing.

Postgres must be running for anything that touches persistence: `docker compose up -d`.
Credentials default to `omnime/omnime` on db `omnime`; override via `DB_URL` / `DB_USERNAME` /
`DB_PASSWORD` (see `.env.example`).

## Module dependency rule — enforced

```text
app:api  ──>  domain:*   and   infrastructure:*
infrastructure:*  ──>  domain:*
domain:*  ──X──>  infrastructure:*     FORBIDDEN
```

`app:api` is the only composition root. Domain modules define models, use cases, and **ports**
(e.g. `AiGateway`, `ScheduleRepository`); infrastructure modules implement those ports and are wired
in `app/api/.../config/DomainConfig.java`.

A `domain/**` class must never import `com.jaeychoi.omnime.infrastructure.*`, and never depend on
Spring beyond `compileOnly 'org.springframework:spring-context'`. If a domain change seems to need
infrastructure, add a port to the domain module instead. Check this before writing the code, not after.

## AI provider policy

OpenRouter is primary; OpenAI is an availability escape hatch only. `FallbackAiGateway` falls back
**only** on `RetryableAiException` — timeouts, connection failures, HTTP 408/409/429/5xx. Auth,
authorization, and malformed-request errors must propagate, never silently fall back. Do not widen
this catch to `Exception`.

The domain sees `AiRequest(text, imageUrls)`, never provider DTOs. New modalities extend that
contract; provider JSON stays inside `infrastructure:ai`.

## Configuration layout

`app/api/src/main/resources/application.yml` holds only `spring.application.name` and a
`spring.config.import` list. Each concern lives in its own file under `resources/config/`:
`application-datasource.yml`, `application-jpa.yml`, `application-management.yml`,
`application-ai.yml`. Add a new concern as a new file plus one
import line — do not grow `application.yml`.

## Schema

Flyway with `ddl-auto: validate`. Schema changes are new `V<n>__*.sql` files in
`infrastructure/persistence/src/main/resources/db/migration/`; never edit an applied migration and
never rely on Hibernate to create tables.

## Deliberately deferred

Apple Sign In / JWT, S3 presigned upload, pgvector, Redis, Kafka, a separate AI worker. The security
chain currently permits `/v1/schedule-interpretations/**` with a TODO. Don't add these preemptively —
they land when a use case requires them.

## Conventions

Code style, naming, layering, logging, and test rules: [`docs/coding-convention.md`](docs/coding-convention.md).
Commit, branch, and PR rules: [`docs/commit-convention.md`](docs/commit-convention.md).
Follow both; do not invent a local style.

## Verification

`scripts/check-architecture.sh` is the agent-neutral checker for the rules above (dependency rule,
Spring leakage into domain, `application.yml` growth). Run it with no arguments to scan the repo, or
pass specific files to check only those:

```bash
scripts/check-architecture.sh                       # whole repo
scripts/check-architecture.sh domain/schedule/src/main/java/.../Schedule.java
./gradlew spotlessApply && ./gradlew build          # then the full build
```

It exits non-zero on a violation, so CI, editors, and agent hooks can all use the same source of
truth. `.claude/` holds only the Claude Code adapters that call it.

## Working style

For anything beyond a localized change, propose the approach before implementing it. State which
modules are touched and confirm the dependency rule above holds.
