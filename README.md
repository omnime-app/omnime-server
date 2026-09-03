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
- `domain:asset`: image/document metadata domain (audio is roadmap only, not implemented)
- `infrastructure:ai`: OpenRouter primary + OpenAI availability fallback
- `infrastructure:persistence`: PostgreSQL/JPA/Flyway boundary
- `infrastructure:storage`: future S3 presigned upload adapter
- `infrastructure:security`: security boundary; Apple/JWT intentionally left for next step
- `infrastructure:integration`: messenger integration adapters (OAuth/webhook), one sub-package per provider
- `support:common`: tiny cross-cutting primitives only
- `support:test`: shared Testcontainers/JUnit fixtures

## Documentation

- 사람용: 이 파일과 아래 구조 설명
- AI coding agent용: [`AGENTS.md`](AGENTS.md) → [`.agent/README.md`](.agent/README.md)

AI coding agent를 사용할 경우 `.agent/README.md`부터 읽으세요.

```bash
scripts/check-architecture.sh    # 의존 규칙 + 설정 레이아웃 검사
./gradlew spotlessApply          # 커밋 전 포맷
```

## AI fallback policy

OpenRouter is the primary gateway. OpenAI is used only when OpenRouter fails with an availability-type error (timeout, 408, 409, 429, or 5xx). Contract/authentication errors do not silently fall back.

## Run

```bash
docker compose up -d
# 값의 자리는 목적지로 나뉘어 있다. env-example/README.md를 본다.
for f in app-secrets db backup local; do cp env-example/$f.env secret/.env.${f%-secrets}; done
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
