# 배포 산출물

> 빈 프로젝트에서 도는 서버까지의 **명령 순서**는 `RUNBOOK.md`에 있다.

VM 위에서 무엇이 도는지. **설치하는 것은 docker 하나뿐이고**(기동 스크립트가 한다) 나머지는 전부
컨테이너다.

```
nginx VM    deploy/nginx    nginx:1.27-alpine + 관리 콘솔 정적 번들
app VM      deploy/app      우리 이미지 (Docker Hub)
db VM       deploy/db       pgvector/pgvector:pg17
redis VM    deploy/redis    redis:7-alpine
```

**nginx는 이름 둘을 연다.**

```
api.omnime.p-e.kr   모바일 앱 API   /v1/**                       → app VM
omnime.p-e.kr       관리 콘솔       /admin/       (정적 파일)
                    관리 API        /admin/v1/**                 → app VM
```

두 표면을 한 이름에 얹지 않는 이유는 관리 세션 쿠키다. 서버가 심는 쿠키가
`HttpOnly; Secure; SameSite=Strict; Path=/admin`이라 콘솔이 관리 API와 **같은 오리진**이 아니면
브라우저가 아예 싣지 않는다. 그래서 콘솔은 서브도메인이 아니라 apex의 `/admin` 경로에 있다.
반대로 각 이름에서 상대편 경로는 404다 — 앱 API 이름에서 관리 표면이 보이지 않아야
"`Path=/admin` 쿠키가 앱 요청에 실려 나가지 않는다"가 실제로 참이 된다.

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

`Image` 워크플로가 굽고 올린다. **굽는 자리와 올리는 자리가 같은 잡이라, 반쯤 구운 것이 올라갈
방법이 없다.**

**검증(`Verify`)과는 이어져 있지 않다.** 이으면 검증을 끄는 순간 배포할 이미지가 사라지기 때문이다.
검증이 성했는지는 **배포하는 자리**가 마지막에 본다 — `Deploy`가 같은 커밋의 `Verify` 실행을 찾아,
실패였으면 배포하지 않는다. 실행이 아예 없으면 배포한다(검증이 쉬는 중이라는 뜻이고, 그때 검증은
사람이 로컬에서 하고 나온다).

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
| 콘솔 이미지 태그 | 배포가 넘긴다(`console_tag`) | CD |
| 주소 `APP_HOST` `DB_HOST` `REDIS_HOST` | terraform 출력(`internal_ips`) | CD |
| 도메인 이름 | `deploy/nginx/prod.env` — 저장소에 있다 | 배포 |
| `TLS_PHASE` | 인증서가 있는지 보고 정한다 | `select-tls-phase.sh` (VM에서) |
| **앱 설정 전부** `/srv/omnime.env` | Secret Manager `omnime-app-secrets` | 기동 스크립트 |
| APNs 개인키 `/srv/secrets/apns.p8` | Secret Manager `omnime-apns-key` | 기동 스크립트 |
| DB 비밀번호 `/srv/db.env` | Secret Manager `omnime-db-password` | 기동 스크립트 |

**`deploy/app/prod.env`는 없앴다.** 값을 "비밀인가"로 갈랐더니 `SLACK_ENABLED`는 저장소에
`SLACK_CLIENT_ID`는 시크릿에 있는 꼴이 되어, 제공자 하나를 켜는 데 두 곳을 고쳐야 했다. 앱이 읽는
설정은 전부 `omnime-app-secrets` 하나에서 온다. 환경마다 다르지만 인스턴스와 무관한 값(버킷 이름,
APNs 환경, 스키마 공개 여부)만 `application-prod.yml`에 남아 이미지와 함께 버전이 남는다.

**주소는 비밀이 아니라 배치의 결과다.** 그래서 값의 자리를 목적지로 나눠 두었다 —
`env-example/README.md`에 무엇이 어디로 가는지 표가 있고, 올릴 때 **파일을 그대로 주므로 고를 것이
없다.** 고르는 판단이 남아 있으면 언젠가 `DB_URL=localhost`가 운영으로 올라간다.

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
- **콘솔 location에는 `add_header`를 쓰지 않는다.** location에 하나라도 두면 그 location은 위에서
  내려오던 `add_header`를 통째로 잃는다 — HSTS가 정적 파일에서만 조용히 빠진다. 캐시 지시는
  다른 모듈인 `expires`로 준다.
- **콘솔은 `current` 심링크의 부모를 마운트한다.** 심링크 자체를 마운트하면 그 시점의 대상이
  고정되어, 배포가 갈아 끼워도 컨테이너가 옛 릴리스를 계속 준다.
- **`/actuator/`는 바깥에 내주지 않는다.** 인증 없이 열려 있는 것은 컨테이너와 로드밸런서가
  부르라고 연 것이다.

## 관리 콘솔

`omnime-admin` 저장소가 자기 CI에서 정적 번들을 이미지로 굽고, 배포가 그 이미지를 nginx VM에서 푼다.

```
<계정>/omnime-console:sha-<커밋 12자>   ← 배포가 가리키는 것
/srv/omnime-admin/releases/sha-<...>/   ← 푼 자리. 디렉터리 이름이 곧 답이다
/srv/omnime-admin/current               ← 심링크. nginx가 읽는 것
```

**배포할 때 빌드하지 않는다.** 그러면 무엇이 올라갔는지 나중에 말할 수 없다. API 이미지와 같은
이유로 같은 모양(`sha-<커밋>`)을 쓰고, **둘은 따로 판올림된다** — 배포가 태그 둘을 각각 고르고,
콘솔 태그를 비우면 콘솔은 건드리지 않는다.

지금 무엇이 도는지는 세 곳에서 같은 답이 나온다: 배포의 step summary, VM의
`readlink /srv/omnime-admin/current`, 그리고 콘솔 자신의 `https://omnime.p-e.kr/admin/version.txt`.

**되돌리는 것은 심링크 한 줄이다.** 직전 릴리스 다섯 벌이 남아 있다.

```bash
cd /srv/omnime-admin && sudo ln -sfn releases/<옛 태그> current.new && sudo mv -T current.new current
```

`omnime-admin`의 CI는 레지스트리까지만 간다. VM에 붙는 자격은 이 저장소의 배포 워크플로 하나만
갖는다 — 자동 배포를 콘솔 쪽에 붙이지 않는 것이 그 저장소의 결정이고, 레지스트리에 올리는 것은
배포가 아니다.

## TLS

**단계가 둘이다.** certbot의 HTTP-01 검증은 80번에서 답하는 nginx가 있어야 하고, nginx는 아직 없는
인증서를 가리키는 `listen 443 ssl`로는 뜨지 않는다.

envsubst에는 조건이 없다. 그래서 템플릿 안에서 분기하지 않고 **파일 선택**으로 푼다 —
`TLS_PHASE`가 `deploy/nginx/tls/http`와 `tls/https` 중 하나를 `/etc/nginx/tls`에 놓는다.
변수가 들어가는 뼈대(`templates/`)와 두 이름이 공유하는 location(`snippets/`)은 그대로다.

**단계를 정하는 것은 러너가 아니라 그 기계다.** 인증서는 데이터 디스크에 있어 VM보다 오래 살고,
GitHub 러너는 그 디스크를 볼 수 없다. `select-tls-phase.sh`가 VM에서 인증서를 보고 `.env`에 적으므로,
인증서를 받은 다음 배포가 저절로 https로 넘어가고 **인증서가 이미 있는 디스크에 새 VM을 붙여도
손대지 않고 https로 뜬다.** 절차는 `RUNBOOK.md` 8단계.

## 아직 없는 것

- **인증서 갱신 타이머.** 발급과 켜기는 자동이지만 90일 갱신은 아직 사람이 돌린다
  (`RUNBOOK.md` 8-4). db VM의 백업 타이머와 같은 모양의 systemd 타이머를 붙이는 것이 다음 할 일이다.
- **콘솔 접근 제어.** 지금은 관리자 JWT 하나뿐이다. nginx의 CIDR 허용을 함께 걸면 로그인 화면이
  인터넷에 노출되지 않는다 — 다만 그것은 운영자의 접속 지점이 정해진 뒤에 할 일이다.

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
