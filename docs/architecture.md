# Architecture

## Dependency rule

```text
              app:api
                 |
       +---------+---------+
       v                   v
    domain:*         infrastructure:*
       ^                   |
       +-------------------+

Forbidden: domain:* -> infrastructure:*
```

`app:api` is the composition root. Domain modules expose business models, use cases, and ports. Infrastructure modules implement those ports.

## AI availability strategy

```text
InterpretationService
       |
    AiGateway
       |
FallbackAiGateway
   |        |
primary   fallback
   |        |
OpenRouter OpenAI
```

The fallback is deliberately narrow. Timeout / connection failures / HTTP 408, 409, 429 and 5xx may fall back. Authentication, authorization and malformed-request errors do not.

OpenRouter can internally route/fail over providers. The direct OpenAI adapter is an application-level escape hatch for OpenRouter availability incidents, not a second model-routing system.

## Multimodal boundary

The domain sees `AiRequest(text, imageUrls)` rather than OpenAI/OpenRouter DTOs. Audio/document support can be added to this request contract when its concrete API flow is implemented.

## Deferred vector search

PostgreSQL is the system of record. `pgvector` should be introduced only when semantic schedule retrieval is implemented. Keep embedding lifecycle separate from `schedules` so re-embedding/versioning does not modify the schedule aggregate.
