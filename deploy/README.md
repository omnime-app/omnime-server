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
그 일을 `.github/workflows/deploy.yml`이 한다 — **손으로 시작하고**(`workflow_dispatch`) 이미지
태그를 인자로 받는다.

**브랜치가 환경을 정한다.**

```
develop  →  dev   (아직 서버가 없다)
main     →  prod
```

지금은 dev 환경을 두지 않기로 해서 실제로 갈 곳이 prod 하나뿐이다. dev VM이 생기는 날 `push`
트리거를 붙이고 위 대응을 그대로 쓴다.

**아직 돌지 않는다.** GCP 프로젝트와 Workload Identity Federation이 있어야 인증이 된다. 필요한
저장소 변수는 `GCP_PROJECT_ID`, `GCP_ZONE`, `GCP_WORKLOAD_IDENTITY_PROVIDER`,
`GCP_DEPLOY_SERVICE_ACCOUNT`이고, **키 파일은 하나도 없다** — GitHub이 발급한 OIDC 토큰을 GCP가
검증해 짧은 수명의 자격을 내준다. 서비스 계정 키를 시크릿에 넣으면 유출됐을 때 회전 말고는 답이
없고, 회전은 아무도 하지 않는다.

순서가 있다: **db·redis → app → (readiness 대기) → nginx.** 앱은 뜨면서 마이그레이션을 돌리므로
DB가 먼저 서 있어야 하고, nginx는 앱이 준비된 뒤에 트래픽을 받아야 한다.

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

## 백업

`pg_dump` → **R2**. db VM의 systemd 타이머가 **주 1회** 돈다 — 월요일 새벽 4시(한국)
(`deploy/db/omnime-backup.*`).

**주 단위라는 것은 최악의 경우 이레치를 잃는다는 뜻이다.** 지금은 사용자가 한 명이고 쌓이는 것이
적어 그 거래가 맞다. 사람이 늘면 이 값이 가장 먼저 다시 볼 곳이고, 바꾸는 것은 타이머 한 줄이다.

**R2인 이유는 공짜여야 하기 때문이다.** GCS의 무료 5GB는 미국 리전에만 붙어서 서울 버킷은 첫
바이트부터 과금이고, 미국에 두면 리전 간 트래픽이 붙는다. R2는 저장 10GB/월이 무료이고 **이그레스가
0이라 되돌리는 날에도 돈이 들지 않는다.** 디스크 스냅샷은 무료 구간 자체가 없어 쓰지 않는다.

백업하지 않는 것:

- **Redis.** 설계가 "Redis는 속도, DB는 진실"이다. 통째로 날아가도 잡은 DB의 `status`로 스윕이
  되살리고 토큰은 다시 로그인하면 된다.
- **R2의 사진.** DB에는 객체 키만 있어서 **DB를 복원해도 사진은 돌아오지 않는다.** 이건 별도 문제다.

### 자격

기동 스크립트가 Secret Manager의 `omnime-backup-r2`를 받아 `/srv/backup.env`에 그대로 놓는다.
**시크릿의 내용이 곧 env 파일이므로 이 네 줄이어야 한다.**

```
BACKUP_BUCKET=omnime-backups
BACKUP_ENDPOINT=https://<account-id>.r2.cloudflarestorage.com
BACKUP_ACCESS_KEY=...
BACKUP_SECRET_KEY=...
```

```bash
gcloud secrets versions add omnime-backup-r2 --data-file=secret/backup.env
```

**쓰기 전용으로 좁힌 R2 토큰을 쓴다** — 읽기까지 되는 토큰을 db VM에 두면 그 기계가 뚫렸을 때 과거의
모든 백업까지 함께 잃는다. 되돌릴 때는 사람이 자기 자격으로 받는다.

앱이 쓰는 R2 자격(`STORAGE_*`)과 **다른 토큰이어야 한다.** 같은 것을 쓰면 백업 버킷과 사용자 사진
버킷이 한 자격에 묶여, 나눠 둔 의미가 없어진다.

### 파일은 12개를 넘지 않는다

**지우지 않고 덮어쓴다.** 이 기계의 토큰은 쓰기 전용이라 옛 파일을 지울 수 없고, 지울 수 있는
토큰을 주면 그 기계가 뚫렸을 때 과거의 백업까지 함께 잃는다. 그래서 좁힌 쪽을 유지하고 **이름을
돌려 쓴다.**

```
omnime-w00.dump … omnime-w11.dump      ISO 주차 % 12
```

파일은 영원히 12개이고 가장 오래된 것이 12주 전이다. **삭제 권한도 수명 규칙도 필요 없고, 늘어날
방법 자체가 없다.** 개수를 바꾸려면 `BACKUP_SLOTS`를 준다.

이름에 날짜가 없는 대신 R2가 보여 주는 **수정 시각**으로 가린다 — 되돌릴 때 고르는 기준은 어차피
"사고 전 것"이고 그건 시각으로 판단한다.

### 복원

```bash
rclone copyto r2:<bucket>/omnime-w<NN>.dump ./omnime.dump
docker compose --project-directory /srv/deploy/db exec -T postgres \
  pg_restore --username omnime --dbname omnime --clean --if-exists < ./omnime.dump
```

**복원해 본 적 없는 백업은 백업이 아니다.** GCP가 준비되면 한 번은 실제로 돌려 보고, 그 결과를
여기 적는다.

### 버전 올릴 때

이미지 태그를 `pg17` → `pg18`로 바꾸면 **데이터 디렉터리가 호환되지 않아 컨테이너가 뜨지 않는다.**
태그 한 줄이 아니라 절차다 — 덤프를 뜨고, 새 버전으로 빈 데이터 디렉터리를 만들고, `pg_restore`로
넣는다. 논리 백업이 버전을 건너뛸 수 있는 유일한 수단인 것도 이 때문이다.
