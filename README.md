# Omnime Server

Spring Boot multi-module starter for Omnime, an AI-first multimodal scheduling service.

## Architecture

```text
app:api
  ├─> domain:user
  ├─> domain:schedule
  ├─> domain:interpretation
  ├─> domain:asset
  └─> infrastructure:*

infrastructure:*
  └─> domain:*

domain:* -X-> infrastructure:*
```

## Modules

- `app:api`: executable Spring Boot/API composition root
- `domain:schedule`: schedule model and repository ports
- `domain:interpretation`: multimodal interpretation use case and AI port
- `domain:user`: user domain
- `domain:asset`: image/audio/document metadata domain
- `infrastructure:ai`: OpenRouter primary + OpenAI availability fallback
- `infrastructure:persistence`: PostgreSQL/JPA/Flyway boundary
- `infrastructure:storage`: future S3 presigned upload adapter
- `infrastructure:security`: security boundary; Apple/JWT intentionally left for next step
- `support:common`: tiny cross-cutting primitives only
- `support:test`: shared Testcontainers/JUnit fixtures

## Conventions

- [Coding convention](docs/coding-convention.md)
- [Commit convention](docs/commit-convention.md)
- [Architecture](docs/architecture.md)
- [AGENTS.md](AGENTS.md) — instructions for AI coding agents

```bash
scripts/check-architecture.sh    # dependency rule + config layout check
./gradlew spotlessApply          # formatting, before every commit
```

## AI fallback policy

OpenRouter is the primary gateway. OpenAI is used only when OpenRouter fails with an availability-type error (timeout, 408, 409, 429, or 5xx). Contract/authentication errors do not silently fall back.

## Run

```bash
docker compose up -d
cp .env.example .env
# export the values from .env or configure your IDE
# Requires Gradle 8.x locally; generate the wrapper once with: gradle wrapper
gradle :app:api:bootRun
```

Health check: `GET /actuator/health`

Interpretation API:

```http
POST /v1/schedule-interpretations
Content-Type: application/json

{
  "text": "내일 오후 3시에 치과",
  "imageUrls": []
}
```

## Intentionally deferred

- Apple Sign In / JWT implementation
- S3 presigned upload implementation
- pgvector and semantic search
- Redis / Kafka
- dedicated vector database
- separate AI worker

These should be added when the use case requires them rather than as starter complexity.
