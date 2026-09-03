# 배포 산출물

VM 위에서 무엇이 도는지. **설치하는 것은 docker 하나뿐이고**(기동 스크립트가 한다) 나머지는 전부
컨테이너다.

```
nginx VM    deploy/nginx    nginx:1.27-alpine
app VM      deploy/app      우리 이미지 (Docker Hub)
db VM       deploy/db       pgvector/pgvector:pg17
redis VM    deploy/redis    redis:7-alpine
```

배포는 이 디렉터리를 VM의 `/srv/deploy`로 올리고 `docker compose up -d`를 부르는 것이 전부다.

## 이미지

CI가 테스트를 통과한 커밋에서만 굽고 올린다. **굽는 자리와 올리는 자리가 같은 잡이라, 테스트를
통과하지 않은 이미지가 올라갈 방법이 없다.**

```
<repo>:sha-<커밋 12자>   ← 배포가 가리키는 것. 커밋 하나에 묶여 움직이지 않는다
<repo>:main / :develop   ← 사람이 "지금 저기 뭐가 있나"를 볼 때 쓰는 별명
```

**움직이는 태그로 배포하지 않는다.** 인스턴스마다 당겨 오는 시점이 달라 서로 다른 이미지가 뜬다.
지금은 한 대라 안 드러나지만, 늘리는 날 원인을 찾기 가장 어려운 종류의 버그가 된다.

올리려면 저장소에 다음이 있어야 한다.

| 이름 | 종류 | 무엇 |
|---|---|---|
| `DOCKERHUB_USERNAME` | secret | Docker Hub 계정 |
| `DOCKERHUB_TOKEN` | secret | **access token**. 계정 비밀번호가 아니다 — 범위를 좁힐 수 있고 따로 폐기할 수 있다 |
| `DOCKERHUB_REPOSITORY` | variable | `<계정>/omnime-api` |

없으면 push 단계가 **명시적으로 실패한다.** 조용히 건너뛰면 "배포했는데 옛 이미지가 돈다"가 된다.

## 값이 오는 길

| 무엇 | 어디서 | 누가 넣나 |
|---|---|---|
| 이미지 태그 `OMNIME_IMAGE` | 배포가 넘긴다 | CD |
| 주소 `APP_HOST` `DB_HOST` `REDIS_HOST` | terraform 출력(`internal_ips`) | CD |
| 앱 비밀값 `/srv/omnime.env` | Secret Manager `omnime-app-secrets` | 기동 스크립트 |
| APNs 개인키 `/srv/secrets/apns.p8` | Secret Manager `omnime-apns-key` | 기동 스크립트 |
| DB 비밀번호 `/srv/db.env` | Secret Manager `omnime-db-password` | 기동 스크립트 |

**주소는 비밀이 아니라 배치의 결과다.** `.env`에는 둘이 섞여 있는데, 그대로 올리면 `DB_URL`이
`localhost`를 가리켜 틀린 값이 된다. Secret Manager로 가는 것은 `.env.example`의 다음 절이다 —
AI 키, 저장소 자격, `JWT_SECRET`, `INTEGRATION_ENCRYPTION_KEY`, 소셜/메신저의 `*_SECRET`과
`DISCORD_BOT_TOKEN`, `KASI_SERVICE_KEY`, `SLACK_ALERT_WEBHOOK_URL`. 나머지(주소·`*_ENABLED`·
`*_CLIENT_ID`·리다이렉트 URI)는 배포가 넣는다.

**바꾼 값은 다시 띄워야 반영된다.** 기동할 때 한 번 읽는다.

## 알아 둘 것

- **`pgvector` 이미지여야 한다.** 임베딩 선별이 `vector` 타입을 쓰므로 평범한 `postgres:17`로는
  마이그레이션이 통째로 실패한다.
- **Redis는 `noeviction`이다.** 캐시가 아니라 리프레시 토큰과 잡 큐를 든다. lru 계열로 두면
  가득 찼을 때 **큐에 든 잡과 로그인 세션이 조용히 사라진다.**
- **`stop_grace_period: 90s`.** docker의 기본 10초로는 앱의 두 단계 종료가 잘린다.
- **메모리 한도를 두지 않는다.** VM마다 컨테이너가 하나뿐이고, 한도를 두면 OS가 스왑으로 받아 낼
  상황에서 컨테이너만 먼저 죽는다.
- **nginx가 `X-Forwarded-For`를 덮어쓴다.** 이어 붙이면 클라이언트가 적어 보낸 값이 첫 번째가 되어
  감사 로그의 주소를 위조할 수 있다. `deploy/nginx/templates/forwarded.inc.template`에 이유가 있다.
- **`/v1/events`는 버퍼링을 끈다.** 켜 두면 사건이 제때 나가지 않고 스트림이 죽은 것처럼 보인다.
- **`/actuator/`는 바깥에 내주지 않는다.** 인증 없이 열려 있는 것은 컨테이너와 로드밸런서가
  부르라고 연 것이다.

## 아직 없는 것

- **TLS.** 도메인이 없다. 생기면 `edge_ip`로 A 레코드를 걸고 nginx VM에서 certbot으로 받는다.
  ACME 검증 자리(`/.well-known/acme-challenge/`)는 미리 열어 두었다.
- **백업.** `pg_dump` → GCS.
