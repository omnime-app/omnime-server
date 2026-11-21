# GCP 배포 런북

빈 GCP 프로젝트에서 도는 서버까지. **명령 순서가 곧 의존 순서다** — 앞 단계를 건너뛰면 뒤가 실패한다.

**운영 중인 서버를 다른 계정·프로젝트·클라우드로 옮길 때는 `MIGRATION.md`를 따른다** — 이 런북으로 새 쪽을 세우고, 그 위에 잇기·복제·넘기기를 얹는다.

`왜 이렇게 생겼는지`는 여기 없다. `terraform/README.md`(구성과 근거), `deploy/README.md`(VM 위에서
무엇이 도는지), `env-example/README.md`(값의 자리)에 있다.

```bash
export PROJECT=omnime-507612
export ZONE=asia-northeast3-a
export REGION=asia-northeast3
```

---

## 0. 로컬 도구

```bash
brew install --cask google-cloud-sdk
brew install terraform
```

## 1. 인증 — **두 번 한다**

```bash
gcloud auth login                        # gcloud CLI용
gcloud auth application-default login    # Terraform용 (ADC). 이것 없으면 plan이 실패한다
gcloud config set project "$PROJECT"
gcloud auth application-default set-quota-project "$PROJECT"   # 없으면 ADC가 옛/다른 프로젝트 쿼터로 불려 403이 난다
```

> `gcloud auth login`만 하고 `terraform plan`을 돌리면
> `could not find default credentials`가 난다. **둘은 다른 자격이다.**

확인:
```bash
gcloud projects describe "$PROJECT" --format='value(projectId,lifecycleState)'
gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)'   # True 여야 한다
```

## 2. API 활성화

```bash
gcloud services enable \
  compute.googleapis.com \
  secretmanager.googleapis.com \
  iap.googleapis.com \
  logging.googleapis.com \
  monitoring.googleapis.com \
  iamcredentials.googleapis.com \
  sts.googleapis.com \
  iam.googleapis.com \
  cloudresourcemanager.googleapis.com
```

`iam`·`cloudresourcemanager`는 Terraform이 서비스 계정과 프로젝트 권한을 만들 때 쓴다 — 빠지면 6단계에서
`SERVICE_DISABLED`로 멈춘다(2026-11 이관에서 겪음). `iamcredentials`·`sts`는 9단계 WIF에서 쓴다. 지금 같이 켜 두면 그때 막히지 않는다.
활성화 자체는 무료이고 리소스를 만들지 않는다.

## 3. state 버킷 — 딱 한 번

```bash
terraform -chdir=terraform/bootstrap init
terraform -chdir=terraform/bootstrap apply -var project_id="$PROJECT"
```

→ `backend_bucket = "<PROJECT>-tfstate"`. **1 added.**
이 단계만 로컬 state다(state를 둘 곳을 만드는 코드는 state를 둘 곳이 없다).

## 4. VPC · 방화벽 · 시크릿 그릇

```bash
terraform -chdir=terraform/envs/shared init -backend-config="bucket=${PROJECT}-tfstate"
terraform -chdir=terraform/envs/shared apply -var project_id="$PROJECT"
```

→ **14 added.** VPC 1 · 서브넷 1 · Cloud Router 1 · Cloud NAT 1 · 방화벽 5 · 시크릿 그릇 5.

> **여기서 과금이 시작된다.** Cloud NAT는 VM이 한 대도 없어도 시간당 요금이 붙는다.
> VPC·서브넷·방화벽·시크릿 그릇은 무료다.

확인:
```bash
gcloud compute networks subnets describe omnime-prod --region "$REGION" \
  --format='value(ipCidrRange,privateIpGoogleAccess)'      # 10.0.1.0/24  True
gcloud compute firewall-rules list --format='table(name,sourceRanges.list(),targetTags.list())'
```

## 5. 시크릿에 값 넣기

그릇만 생겼고 값은 비어 있다. **`prod`를 올리기 전에 채운다** — 비어 있으면 VM이 부팅해도
기동 스크립트가 아무것도 못 받는다.

**`omnime-app-secrets`가 앱 설정 전부를 든다.** 키 목록과 각 키가 비었을 때 무엇이 안 되는지는
`env-example/app-secrets.env`에 있다. 저장소에 있던 `deploy/app/prod.env`는 없앴다 — 값을
"비밀인가"로 갈랐더니 `SLACK_ENABLED`는 저장소에 `SLACK_CLIENT_ID`는 시크릿에 있는 꼴이 되었다.

```bash
gcloud secrets versions add omnime-app-secrets --data-file=secret/.env.app
gcloud secrets versions add omnime-apns-key    --data-file=secret/AuthKey_*.p8
gcloud secrets versions add omnime-backup-r2   --data-file=secret/.env.backup   # R2 만든 뒤 (12단계)
```

**`omnime-db-password`는 파일이 아니라 값 하나다.** 기동 스크립트가 `POSTGRES_PASSWORD=%s` 줄을
직접 만들어 쓰므로, `KEY=value` 형태로 넣으면 `/srv/db.env`가
`POSTGRES_PASSWORD=POSTGRES_PASSWORD=...`가 되고 **앱이 DB에 못 붙는다.**

```bash
grep -m1 '^POSTGRES_PASSWORD=' secret/.env.db | cut -d= -f2- | tr -d '\n' \
  | gcloud secrets versions add omnime-db-password --data-file=-

printf '%s' '<dockerhub access token>' | gcloud secrets versions add dockerhub-token --data-file=-
```

Docker Hub는 **계정 비밀번호가 아니라 access token**이다.

확인 — 값을 화면에 띄우지 않고 형식만 본다:
```bash
gcloud secrets versions access latest --secret=omnime-db-password | grep -q '^POSTGRES_PASSWORD=' \
  && echo '❌ 접두어가 붙어 있다' || echo '✅ 값만 들어 있다'

for s in omnime-app-secrets omnime-apns-key omnime-db-password omnime-backup-r2 dockerhub-token; do
  printf '%-22s ' "$s"; gcloud secrets versions list "$s" --filter='state=ENABLED' --format='value(name)' | tr '\n' ' '; echo
done
```

## 6. VM 4대

```bash
terraform -chdir=terraform/envs/prod init -backend-config="bucket=${PROJECT}-tfstate"
terraform -chdir=terraform/envs/prod apply \
  -var project_id="$PROJECT" -var dockerhub_username='<계정>'
```

→ **28 added.** VM 4 · 서비스 계정 4 · 데이터 디스크 4 · 고정 주소 1 · IAM 16.

`dockerhub_username`을 비우면 기동 스크립트가 레지스트리 로그인을 건너뛴다(public 이미지 전용).

```bash
terraform -chdir=terraform/envs/prod output edge_ip        # DNS가 가리킬 주소
terraform -chdir=terraform/envs/prod output internal_ips
```

기동 스크립트가 끝났는지 확인 — 부팅 후 1~2분 걸린다:
```bash
gcloud compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo journalctl -u google-startup-scripts --no-pager | tail -30'
```
`data disk mounted at /srv` · `wrote /srv/omnime.env` · `done`이 보여야 한다.

## 7. 예산 알림 — **첫날 건다**

크레딧은 자동으로 멈추지 않고 90일 뒤 그냥 청구로 넘어간다.

> **금액은 결제 계정 통화로 쓴다.** 원화 결제 계정에 `60USD`를 넣으면 거절된다(`--budget-amount=80000KRW`처럼).
> 무료 크레딧만 쓰는 동안은 건너뛰어도 되지만, 크레딧이 끝나는 날을 달력에 적어 둔다.

```bash
gcloud billing budgets create \
  --billing-account="$(gcloud billing projects describe "$PROJECT" --format='value(billingAccountName)' | sed 's|.*/||')" \
  --display-name='omnime prod' \
  --budget-amount=60USD \
  --threshold-rule=percent=0.5 --threshold-rule=percent=0.9 --threshold-rule=percent=1.0
```

## 8. DNS · TLS — **두 단계다**

이름 둘이 같은 nginx VM을 가리킨다.

```
api.omnime.p-e.kr   모바일 앱 API   /v1/**
omnime.p-e.kr       관리 콘솔       /admin/ (정적) + /admin/v1/** (프록시)
```

콘솔이 서브도메인이 아니라 apex의 `/admin` 경로인 이유는 관리 세션 쿠키다. 서버가 심는 쿠키가
`HttpOnly; Secure; SameSite=Strict; Path=/admin`이라 콘솔과 관리 API가 **같은 오리진**이어야 실린다.

**닭과 달걀이 있다.** certbot의 HTTP-01 검증은 80번에서 답하는 nginx가 있어야 하고, nginx는 아직 없는
인증서를 가리키는 `listen 443 ssl`로는 뜨지 않는다. 그래서 80으로 먼저 띄우고, 인증서를 받고, 켠다.

### 8-1. A 레코드 둘

```bash
terraform -chdir=terraform/envs/prod output -raw edge_ip
```

**두 이름 모두** 그 주소로 A 레코드를 건다. 전파를 확인한 **뒤에** 인증서를 받는다 —
Let's Encrypt는 주당 발급 한도가 있어서 실패를 반복하면 잠긴다.

```bash
dig +short omnime.p-e.kr api.omnime.p-e.kr    # 둘 다 edge_ip와 같아야 한다
curl -fsS http://api.omnime.p-e.kr/healthz    # 10단계 배포 뒤. 80단계 nginx가 답한다
```

> 이 단계에서는 **콘솔에 로그인할 수 없다.** 세션 쿠키가 `Secure`라 평문 연결에 실리지 않는다.

### 8-2. 인증서 — **이름 둘을 한 장에**

```bash
gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap
# nginx VM 안에서
sudo docker run --rm -v /srv/letsencrypt:/etc/letsencrypt -v /srv/nginx/acme:/var/www/certbot \
  certbot/certbot certonly --webroot -w /var/www/certbot \
  --cert-name omnime -d omnime.p-e.kr -d api.omnime.p-e.kr \
  --agree-tos -m <이메일> -n
```

**`--cert-name omnime`을 빠뜨리지 않는다.** nginx 설정이 `/etc/letsencrypt/live/omnime/`을 고정
경로로 읽는다 — 이름을 도메인에서 따오면 그 경로가 `tls/https/listen.inc`에 변수로 들어가야 하는데,
그 디렉터리는 envsubst를 지나지 않는다(단계를 파일 선택으로 고르기 때문이다).

인증서는 `/srv/letsencrypt`(데이터 디스크)에 남아 VM을 갈아끼워도 살아남는다.

### 8-3. TLS 켜기 — **한 줄이다**

```bash
# nginx VM 안에서
cd /srv/deploy/nginx && sudo sh select-tls-phase.sh && sudo docker compose up -d
```

`select-tls-phase.sh`가 인증서가 있는지 보고 `.env`에 `TLS_PHASE=https`를 적는다. compose가 그 값으로
`tls/http`와 `tls/https` 중 하나를 `/etc/nginx/tls`에 놓는다 — envsubst에는 조건이 없으므로 단계를
템플릿 안에서 분기하지 않고 **파일 선택**으로 고른다.

**배포 워크플로가 매번 같은 두 줄을 돌린다.** 그래서 이 명령을 직접 치는 것은 지금 한 번뿐이고,
다음부터는 배포가 알아서 맞춘다. 인증서가 이미 있는 데이터 디스크에 새 VM을 붙여도 마찬가지다 —
판단이 러너가 아니라 그 기계에서 일어나기 때문이다.

확인:
```bash
curl -fsS https://omnime.p-e.kr/admin/ -o /dev/null -w '%{http_code}\n'         # 200
curl -fsS https://omnime.p-e.kr/admin/users/x -o /dev/null -w '%{http_code}\n'  # 200 (SPA 폴백)
curl -s https://api.omnime.p-e.kr/admin/v1/overview -o /dev/null -w '%{http_code}\n'  # 404
curl -s https://omnime.p-e.kr/v1/schedule-interpretations -o /dev/null -w '%{http_code}\n'  # 404
curl -sI http://api.omnime.p-e.kr/v1/x | head -2                                # 308
```

### 8-4. 갱신 — **아직 자동이 아니다**

인증서는 90일짜리다. **타이머가 없으므로 지금은 사람이 돌려야 한다.**

```bash
sudo docker run --rm -v /srv/letsencrypt:/etc/letsencrypt -v /srv/nginx/acme:/var/www/certbot \
  certbot/certbot renew --webroot -w /var/www/certbot
cd /srv/deploy/nginx && sudo docker compose exec nginx nginx -s reload
```

ACME 경로는 https 단계에서도 리다이렉트하지 않는다(`snippets/edge.inc`). 갱신에 설정 변경이 필요 없는
이유다. db VM의 백업 타이머와 같은 모양의 systemd 타이머를 붙이는 것이 다음 할 일이다.

## 9. Workload Identity Federation — GitHub에 키를 두지 않는다

```bash
PROJECT_NUMBER="$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')"
REPO=omnime-app/omnime-server

gcloud iam service-accounts create omnime-deploy --display-name='GitHub Actions deploy'
SA="omnime-deploy@${PROJECT}.iam.gserviceaccount.com"

gcloud iam workload-identity-pools create github --location=global --display-name=GitHub

gcloud iam workload-identity-pools providers create-oidc github \
  --location=global --workload-identity-pool=github \
  --issuer-uri='https://token.actions.githubusercontent.com' \
  --attribute-mapping='google.subject=assertion.sub,attribute.repository=assertion.repository' \
  --attribute-condition="assertion.repository=='${REPO}'"
```

> **`--attribute-condition`을 빼지 않는다.** 없으면 *어느* GitHub 저장소든 이 서비스 계정을
> 빌릴 수 있다.

배포가 실제로 하는 일은 `instances describe` + IAP 터널로 `ssh`/`scp` + `sudo docker compose`다.
거기에 필요한 것만 준다:

```bash
for role in roles/compute.viewer roles/iap.tunnelResourceAccessor \
            roles/compute.osAdminLogin roles/iam.serviceAccountUser; do
  gcloud projects add-iam-policy-binding "$PROJECT" --member="serviceAccount:${SA}" --role="$role"
done

gcloud iam service-accounts add-iam-policy-binding "$SA" \
  --role=roles/iam.workloadIdentityUser \
  --member="principalSet://iam.googleapis.com/projects/${PROJECT_NUMBER}/locations/global/workloadIdentityPools/github/attribute.repository/${REPO}"
```

`osAdminLogin`인 이유는 배포가 `sudo`를 쓰기 때문이다. `osLogin`만으로는 sudo가 안 된다.

GitHub 저장소 변수:
```bash
gh variable set GCP_PROJECT_ID --body "$PROJECT"
gh variable set GCP_ZONE       --body "$ZONE"
gh variable set GCP_DEPLOY_SERVICE_ACCOUNT --body "$SA"
gh variable set GCP_WORKLOAD_IDENTITY_PROVIDER \
  --body "projects/${PROJECT_NUMBER}/locations/global/workloadIdentityPools/github/providers/github"

# 관리 콘솔 이미지가 사는 곳. omnime-admin의 CI가 여기에 올리고 배포가 여기서 당긴다.
gh variable set DOCKERHUB_CONSOLE_REPOSITORY --body '<계정>/omnime-console'
```

**VM에 붙는 저장소는 셋이다.** 서버(위) 말고도 랜딩(`omnime-landing`)과 관리 콘솔(`omnime-admin`)이 nginx에
직접 파일을 올린다. 둘은 nginx 한 대에만 들어가면 되므로 권한을 좁게 준다:
```bash
for sa in omnime-landing-deploy omnime-console-deploy; do
  gcloud iam service-accounts create $sa --display-name="GitHub Actions deploy ($sa)"
  M="serviceAccount:$sa@${PROJECT}.iam.gserviceaccount.com"
  for role in roles/compute.viewer roles/iap.tunnelResourceAccessor; do
    gcloud projects add-iam-policy-binding "$PROJECT" --member="$M" --role="$role" --condition=None
  done
  # sudo는 nginx 한 대에서만, 그 VM의 서비스 계정 사용도 그 한 대 것만
  gcloud compute instances add-iam-policy-binding omnime-prod-nginx --zone "$ZONE" --member="$M" --role=roles/compute.osAdminLogin
  gcloud iam service-accounts add-iam-policy-binding "omnime-prod-nginx-sa@${PROJECT}.iam.gserviceaccount.com" \
    --member="$M" --role=roles/iam.serviceAccountUser
done
gcloud iam service-accounts add-iam-policy-binding "omnime-landing-deploy@${PROJECT}.iam.gserviceaccount.com" --role=roles/iam.workloadIdentityUser \
  --member="principalSet://iam.googleapis.com/projects/${PROJECT_NUMBER}/locations/global/workloadIdentityPools/github/attribute.repository/omnime-app/omnime-landing"
gcloud iam service-accounts add-iam-policy-binding "omnime-console-deploy@${PROJECT}.iam.gserviceaccount.com" --role=roles/iam.workloadIdentityUser \
  --member="principalSet://iam.googleapis.com/projects/${PROJECT_NUMBER}/locations/global/workloadIdentityPools/github/attribute.repository/omnime-app/omnime-admin"
```
저장소 변수 — 이름이 저장소마다 조금 다르다:

| 저장소 | `GCP_PROJECT_ID` · `GCP_ZONE` · `GCP_WORKLOAD_IDENTITY_PROVIDER` | 서비스 계정 변수 |
|---|---|---|
| omnime-server | 위와 같음 | `GCP_DEPLOY_SERVICE_ACCOUNT` = `omnime-deploy@…` |
| omnime-landing | 위와 같음 | `GCP_DEPLOY_SERVICE_ACCOUNT` = `omnime-landing-deploy@…` |
| omnime-admin | 위와 같음 | `GCP_CONSOLE_DEPLOY_SERVICE_ACCOUNT` = `omnime-console-deploy@…` |

> 제공자 조건은 저장소 하나(`assertion.repository==…`)로 걸어도 되고, 세 저장소를 쓰면 조직 단위
> (`assertion.repository_owner_id=='<조직 숫자 ID>'`)로 걸고 저장소는 서비스 계정 바인딩에서 가른다. 지금은 후자다.

콘솔 이미지를 굽는 쪽(`omnime-admin` 저장소)에도 `DOCKERHUB_USERNAME`·`DOCKERHUB_TOKEN` 시크릿과
`DOCKERHUB_REPOSITORY` 변수가 필요하다. 그 저장소의 GCP 자격(`omnime-console-deploy`)은 위 표대로 nginx 한 대에만
닿는다 — app·db·redis에 붙는 자격은 서버 저장소의 `omnime-deploy` 하나뿐이다.

## 10. 배포

**평소에는 부를 일이 없다.** `main`에 머지되면 `Image`가 이미지를 굽고, 그것이 성공하면 배포가 이어서
돈다. 자동 배포는 **API만** 옮긴다.

배포 직전에 같은 커밋의 `Verify`를 한 번 더 본다. 검증이 실패했으면 배포하지 않고, 검증 실행이 아예
없으면(쉬는 중이면) 그대로 간다.

**자동으로 나가는 곳은 prod 하나다.** dev 서버가 없어서 `develop`은 트리거에 걸지 않았다 — 갈 곳이
없는 배포는 실패만 쌓는다. 생기는 날 `deploy.yml`의 `workflow_run.branches`에 `develop` 한 줄을
더하면 된다(`main → prod`, `develop → dev` 대응표는 `resolve` 잡에 이미 있다).

손으로 부르는 자리는 둘이다.

```bash
# 되돌리기 — 지난 커밋의 태그를 그대로 넣는다
gh workflow run deploy.yml -f environment=prod -f image_tag="sha-<되돌릴 커밋 12자>"

# 콘솔만 옮기기 — API 태그는 지금 도는 것을 그대로 적는다
gh workflow run deploy.yml -f environment=prod \
  -f image_tag="sha-$(git rev-parse --short=12 origin/main)" \
  -f console_tag="sha-<omnime-admin의 커밋 12자>"
gh run watch
```

**태그 둘을 각각 고른다.** API와 콘솔은 따로 판올림된다 — `console_tag`를 비우면 콘솔은 건드리지
않고 VM에 있던 릴리스가 그대로 산다. 콘솔 태그는 `omnime-admin`의 CI가 step summary에 찍어 준다.

**무중단이 아니다.** 앱 VM이 한 대라 컨테이너를 recreate하는 동안 nginx는 502를 낸다 — upstream이
하나뿐이라 뺄 곳이 없다. 받아 둔 요청은 graceful shutdown이 지키지만, 그 사이 새로 오는 요청은
막지 못한다.

순서는 워크플로가 지킨다: **db·redis → app → readiness 대기 → nginx.**
nginx 단계가 콘솔을 풀고 `select-tls-phase.sh`로 단계를 정한 뒤 띄운다.

확인 — **8단계 전에는 http, 그 뒤에는 https다.**
```bash
curl -fsS http://api.omnime.p-e.kr/healthz            # nginx가 답한다(앱을 거치지 않는다)
gcloud compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap \
  --command 'curl -fsS http://localhost:8080/actuator/health/readiness'   # actuator는 밖에 열려 있지 않다
gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap \
  --command 'readlink /srv/omnime-admin/current'      # 지금 어느 콘솔 릴리스가 도나
```

## 11. 운영 중 자주 쓰는 것

```bash
# 접속 (bastion 없음 — IAP가 그 일을 한다)
gcloud compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap

# 로컬에서 psql / redis-cli
gcloud compute start-iap-tunnel omnime-prod-db 5432 --zone "$ZONE" --local-host-port=localhost:5432
gcloud compute start-iap-tunnel omnime-prod-redis 6379 --zone "$ZONE" --local-host-port=localhost:6379

# 앱 로그 (데이터 디스크에 있다)
gcloud compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo tail -100 /srv/log/omnime.log'

# 사양 변경 — envs/prod/main.tf의 instances 표 한 줄을 고치고
terraform -chdir=terraform/envs/prod apply -var project_id="$PROJECT"   # 재부팅으로 끝난다

# 콘솔 되돌리기 — 심링크 한 줄이다. 직전 릴리스 다섯 벌이 남아 있다
gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap --command '
  ls -1t /srv/omnime-admin/releases
  cd /srv/omnime-admin && sudo ln -sfn releases/<옛 태그> current.new && sudo mv -T current.new current'

# 시크릿 갱신 — 새 버전을 넣고 컨테이너를 다시 띄운다 (기동할 때 한 번 읽는다)
gcloud secrets versions add omnime-app-secrets --data-file=secret/.env.app
gcloud compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo systemctl restart google-startup-scripts && cd /srv/deploy/app && sudo docker compose up -d --force-recreate'
```

### 시험 계정 표시 — 지금은 SQL로만 한다

내부 시험 계정은 `users.is_test`로 표시한다. 관리 콘솔 지표(퍼널·사용량·리텐션·탭·탭별 행동·가져오기
결과)에서 `excludeTestUsers=true`를 켜면 이 값이 참인 계정이 빠진다. **켜고 끄는 화면은 없다** — 쓰는
일이 실제로 생기면 감사 로그와 함께 만든다. 그때까지는 아래 절차만 쓴다.

1. **운영자가 한다.** 먼저 어느 계정을 왜 바꾸는지 PR이나 이슈에 적는다 — 누가, 언제, 어느 `id`,
   켜는지 끄는지, 이유. 화면이 없어 감사 로그가 남지 않으므로 그 기록이 감사 기록이다.
2. 위 IAP 터널로 psql에 붙어 `id`로만 바꾼다. 이메일·닉네임으로 고르지 않는다.

```sql
BEGIN;
UPDATE users SET is_test = true  WHERE id = '<user-uuid>';   -- 표시
-- UPDATE users SET is_test = false WHERE id = '<user-uuid>'; -- 해제
SELECT id, is_test FROM users WHERE id = '<user-uuid>';      -- 한 행인지 보고
COMMIT;
```

3. 결과(바뀐 행 수)를 1의 PR/이슈에 덧붙인다. 지표는 조회할 때 계산하므로 다음 조회부터 반영된다.

### 회차 예외 릴리스와 앱 최소 버전 — 1.8.0 출시 날에 한 번

반복 일정의 "이번 회차만"(회차 예외, 하위 작업 회차 체크, AI 제안 THIS)은 서버가 먼저 나가고 앱 1.8.0이 뒤따른다.
서버에 새로 생긴 칸은 더하기만이라 옛 앱은 그대로 돈다. 다만 **옛 앱(1.7.x) 달력은 회차 예외를 모른다** — 새 앱에서
지운 회차가 같은 사람의 옛 앱 달력에는 보인다. 그래서 1.8.0이 나가는 날 최소 버전을 함께 올린다(결정 Q1·Q-D).

1. **서버 릴리스 전** — `V20260925_0223__schedule_step_checks`의 되채움이 옮길 건수를 센다. 조회문은 읽기 전용이고
   위 IAP 터널의 psql로 운영자가 돌린다(반복 일정의 체크된 단계 수, 손대지 않는 반복 아닌 체크 수).
2. **앱 1.8.0 심사 제출 때 단계적 출시를 끈다.** 켜 두면 아직 받지 못한 사람이 업데이트 화면에 갇힌다.
3. **1.8.0이 모두에게 받을 수 있게 된 뒤** 관리 콘솔(또는 `PUT /admin/v1/app-versions/ios`)에서 두 값을 함께 올린다.
   서버 재시작 없이 다음 요청부터 적용된다. 1.7.0 미만은 정책을 읽지 않아 막히지 않는다.

```json
{ "minimumVersion": "1.8.0", "latestVersion": "1.8.0" }
```

## 12. 백업 (R2)

**버킷만으로는 안 된다 — 네 값이 필요하다.** Cloudflare 대시보드에서:

1. R2 → 버킷 생성 (`omnime-backups`)
2. **Manage R2 API Tokens** → `Object Read & Write`, `Apply to specific buckets only`로 그 버킷만
3. 계정 ID → `BACKUP_ENDPOINT=https://<account-id>.r2.cloudflarestorage.com`

```bash
cat > secret/.env.backup <<'EOF'
BACKUP_BUCKET=omnime-backups
BACKUP_ENDPOINT=https://<account-id>.r2.cloudflarestorage.com
BACKUP_ACCESS_KEY=...
BACKUP_SECRET_KEY=...
EOF
chmod 600 secret/.env.backup
gcloud secrets versions add omnime-backup-r2 --data-file=secret/.env.backup
```

> **R2에는 쓰기 전용 권한이 없다.** `Object Read & Write`와 `Object Read only` 둘뿐이라, db VM의
> 토큰은 필연적으로 읽기와 삭제가 된다. 버킷 스코프로 피해 범위는 그 버킷 하나로 묶이지만
> "뚫려도 과거 백업은 안전하다"는 성립하지 않는다.

```bash
# 타이머 확인 — 월요일 04:00 KST 주 1회
gcloud compute ssh omnime-prod-db --zone "$ZONE" --tunnel-through-iap \
  --command 'systemctl list-timers omnime-backup --all'

# 즉시 한 번 돌려 본다
gcloud compute ssh omnime-prod-db --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo systemctl start omnime-backup.service && journalctl -u omnime-backup --no-pager -n 20'
```

**복원해 본 적 없는 백업은 백업이 아니다.** 복원 절차는 `deploy/README.md`에 있다.

### 백업이 안 돌 때 볼 곳 — 2026-09-22에 겪은 것

`0 timers listed`가 나오면 타이머가 아예 서 있지 않은 것이다. 두 자리를 본다.

```bash
# ① 유닛이 설치됐나 (배포의 "Install the backup timer"가 하는 일)
gcloud compute ssh omnime-prod-db --zone "$ZONE" --tunnel-through-iap \
  --command 'ls -la /etc/systemd/system/omnime-backup*'

# ② R2 자격을 읽었나 (db VM 서비스 계정에 omnime-backup-r2 읽기 권한이 필요하다)
gcloud compute ssh omnime-prod-db --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo test -f /srv/backup.env && echo 있음 || echo 없음'

# 기동 때 무엇이 실패했는지
gcloud compute ssh omnime-prod-db --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo journalctl -u google-startup-scripts --no-pager | grep -i "backup\|secret"'
```

**2026-09-04 VM을 세운 뒤로 한 번도 돌지 않았다.** 둘이 동시에 비어 있었다 — terraform의
`secret_readers`에 `omnime-backup-r2`가 없어 자격을 못 읽었고(`could not read secret … (non-fatal)`),
유닛은 첫 부팅에 파일이 없어 건너뛴 뒤(`no backup unit yet, skipping timer`) 아무도 설치하지 않았다.
둘 다 고쳤다. **`non-fatal`로 넘어가는 것들은 이렇게 조용히 쌓인다.**

---

## 13. 데이터 암호화 열쇠 — **잃으면 일정이 사라진다**

일정 제목·설명·장소 같은 글은 앱이 잠가서 넣는다. **열쇠는 DB 밖에 있다** — 그것이 이 방식의 전부다.
디스크 암호화도 TDE도 *DB에 들어온* 공격자와 *밖으로 나간 `pg_dump`* 를 막지 못한다.

뒤집어 말하면 **열쇠를 잃으면 백업이 있어도 못 푼다.** 그래서 이 절이 암호화 코드보다 먼저 있다.

### 13-1. 만들기

```sh
openssl rand -base64 32          # 32바이트. 이 출력이 열쇠 하나다
```

Secret Manager의 `omnime-app-secrets`에 넣는다(5절과 같은 방법). 키 이름:

```
OMNIME_DATA_KEY_CURRENT=1        # 지금 **잠글 때** 쓸 번호
OMNIME_DATA_KEY_V1=<위 출력>
OMNIME_DATA_KEY_V2=              # 회전 전까지 빈칸
```

**빈 항목은 없는 것으로 읽는다.** 그래야 회전 첫 걸음("자리를 만들어 두고 값은 나중에")이 된다.

### 13-2. 바깥 한 벌 — **이걸 먼저 한다**

GCP 계정 하나가 잠기면 Secret Manager도 같이 잠긴다. 열쇠는 **그 바깥에도** 있어야 한다.

- 오프라인에 한 벌 (암호 관리자, 종이, 어디든)
- **백업과 같은 곳에 두지 않는다.** 같이 새면 나눈 뜻이 없다 — R2에 열쇠를 올리지 않는다
- 넣어 둔 뒤 **한 번 꺼내 본다.** 해 보지 않은 절차는 절차가 아니다

### 13-3. 복구 연습 (한 번은 한다)

```sh
# 1. 백업 한 벌을 일회용 컨테이너에 되살린다 (12절 참고, 공유 DB에 하지 않는다)
# 2. 바깥에 둔 열쇠만 넣고 앱을 띄운다
# 3. 일정 하나를 열어 제목이 읽히는지 본다
```

읽히면 절차가 성립한 것이다. 안 읽히면 **지금** 고친다.

### 13-3-1. 백업 열쇠는 **따로다**

덤프도 잠가서 올린다(12절). 그 열쇠는 `BACKUP_ENCRYPTION_PASSWORD`이고,
**`OMNIME_DATA_KEY_V1`과 달라야 한다** — 같으면 백업 하나로 둘 다 열려 나눠 둔 뜻이 사라진다.

```sh
openssl rand -base64 32          # 데이터 열쇠와 **다른** 값
```

`secret/.env.backup`에 넣고 Secret Manager로 올린다:

```sh
gcloud secrets versions add omnime-backup-r2 --data-file=secret/.env.backup
```

**이 열쇠를 R2에 올리지 않는다.** 덤프와 같은 곳에 있으면 잠근 값이 없다.

되돌릴 때는 rclone이 같은 열쇠로 풀어 준다:

```sh
docker run --rm -v "$PWD:/out" \
  -e RCLONE_CONFIG_SEALED_TYPE=crypt \
  -e RCLONE_CONFIG_SEALED_REMOTE="r2:omnime-backups" \
  -e RCLONE_CONFIG_SEALED_PASSWORD="$(docker run --rm rclone/rclone:1 obscure "$BACKUP_ENCRYPTION_PASSWORD")" \
  -e RCLONE_CONFIG_SEALED_FILENAME_ENCRYPTION=off \
  -e RCLONE_CONFIG_SEALED_DIRECTORY_NAME_ENCRYPTION=false \
  ... rclone/rclone:1 copyto "sealed:omnime-w03.dump" /out/omnime-w03.dump
```

**열쇠 없이 받은 파일은 `pg_restore`가 읽지 못한다.** 그게 잠근 까닭이다.

### 13-4. 열쇠 갈기 — **순서를 지킨다**

| | 무엇 | 이때 DB는 |
|---|---|---|
| ① | `OMNIME_DATA_KEY_V2`에 새 열쇠를 넣는다. `CURRENT`는 아직 `1` | 전부 v1 |
| ② | 배포. 앱이 v1·v2를 **둘 다 들고** 뜬다 | 전부 v1 |
| ③ | `OMNIME_DATA_KEY_CURRENT=2`로 바꾸고 배포. **새로 쓰는 것만** v2 | 섞여 있다 |
| ④ | 다시 쓰기 배치를 돌린다. 끊어서, 재개할 수 있게 | v1이 줄어든다 |
| ⑤ | **v1이 0건인지 세어 본다** | 전부 v2 |
| ⑥ | 그때서야 `OMNIME_DATA_KEY_V1`을 지운다 | 전부 v2 |

**⑤를 건너뛰지 않는다.** 세어 보지 않고 옛 열쇠를 지우면 그 순간 못 푸는 행이 생기는데,
그걸 알게 되는 것은 **사용자가 일정을 열 때**다.

세는 질의는 **복호화 없이** 된다 — 열쇠 번호가 암호문 두 번째 바이트에 적혀 있다:

```sql
SELECT count(*) FROM schedules WHERE get_byte(title_enc, 1) = 1;
```

### 13-5. 못 푼다고 할 때

로그의 `failed to decrypt: <이유>`를 본다. 이유가 넷이고 **대응이 다르다**.

| 이유 | 무엇 | 어떻게 |
|---|---|---|
| `UNKNOWN_KEY` | 그 번호 열쇠를 안 들고 있다 | **설정 문제다.** 열쇠를 넣으면 되돌아온다. ⑥을 너무 일찍 한 경우가 대부분 |
| `UNKNOWN_FORMAT` | 봉투 판을 모른다 | 옛 앱이 새 형식을 만났다. 롤백했는지 본다 |
| `NOT_AN_ENVELOPE` | 평문이 들어 있다 | 옮기는 중에 빠진 행이다. 백필을 다시 돌린다 |
| `TAMPERED` | 열쇠는 맞는데 내용이 깨졌다 | **되돌아오지 않는다.** 백업에서 그 행을 가져온다 |

앞의 셋은 **열쇠를 넣으면 돌아오고**, 마지막 하나만 데이터 사고다.

## 잘 막히는 곳

| 증상 | 원인 |
|---|---|
| `could not find default credentials` | `gcloud auth application-default login`을 안 했다 (1단계) |
| `shared` apply 후 `prod`가 서브넷을 못 찾음 | `shared`를 먼저 적용해야 한다. `prod`는 이름으로 찾는다 |
| 앱이 DB 인증 실패 | `omnime-db-password`에 `POSTGRES_PASSWORD=` 접두어가 붙었다 (5단계) |
| VM이 이미지를 못 당김 | `dockerhub_username` 미설정, 또는 토큰이 아니라 비밀번호를 넣었다 |
| 배포가 `Permission denied (publickey)` | 배포 SA에 `roles/compute.osAdminLogin`이 없다 (9단계) |
| 배포가 어느 저장소에서든 됨 | WIF provider에 `--attribute-condition`이 없다 (9단계) |
| certbot이 rate limit | A 레코드 전파를 확인하기 전에 여러 번 시도했다 (8단계) |
| nginx가 `TLS_PHASE` 없이 못 뜬다 | `select-tls-phase.sh`를 먼저 돌려야 한다. 배포는 매번 돌린다 (8-3) |
| 인증서를 받았는데 계속 http | `--cert-name omnime`을 빠뜨렸다. `/srv/letsencrypt/live/omnime/`을 본다 (8-2) |
| `/admin/`은 되는데 깊은 경로만 404 | 콘솔이 풀리지 않았다. `readlink /srv/omnime-admin/current` (10단계) |
| 콘솔 로그인이 200인데 세션이 안 남는다 | 아직 http 단계다. 세션 쿠키가 `Secure`라 평문에 실리지 않는다 (8-1) |
| 연동 콜백이 `redirect_uri_mismatch` | 제공자 콘솔의 redirect URI가 옛 주소다. 서버 설정만으로는 안 된다 |
| 로그인이 전부 실패 | `KAKAO_CLIENT_IDS`가 시크릿에 없다 (5단계) |

## 14. 운영자 터널 — **/admin은 등록한 기기에서만 열린다**

nginx VM에 WireGuard(`deploy/nginx/wireguard/`)가 있다. 터널을 탄 기기(10.8.0.0/24)만 `/admin`에 닿고,
그 밖은 404다(`snippets/operator-only.inc`). 랜딩·정책·초대 링크·앱 API는 누구나 그대로다.
터널이 고장 나도 IAP SSH는 그대로라 VM에 들어가 고칠 수 있다 — 따로 비상구를 두지 않은 이유다.

### 14-1. 처음 켤 때 — **nginx 막기보다 터널이 먼저다**

순서를 뒤집으면 막기가 먼저 나가 콘솔에 아무도 못 들어간다.

```bash
# ① 방화벽(UDP 51820)과 기동 스크립트(wireguard-tools 설치·유닛 세우기)
terraform -chdir=terraform/envs/shared apply -var project_id="$PROJECT"
terraform -chdir=terraform/envs/prod apply -var project_id="$PROJECT"   # 메타데이터만 바뀐다. 재부팅 없음

# ② 터널 파일만 먼저 올리고 기동 스크립트를 다시 돌린다
#    /srv/deploy는 배포 계정 것이라 사람 계정으로는 바로 못 쓴다. /tmp에 올려 sudo로 옮긴다
gcloud compute scp --recurse deploy/nginx/wireguard omnime-prod-nginx:/tmp/ \
  --zone "$ZONE" --tunnel-through-iap
gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap --command '
  sudo install -d /srv/deploy/nginx/wireguard
  sudo install -m 644 /tmp/wireguard/* /srv/deploy/nginx/wireguard/ && rm -rf /tmp/wireguard
  sudo systemctl restart google-startup-scripts && sudo systemctl is-active omnime-wireguard'

# ③ 기기를 등록하고(14-2) 터널을 켠 채 콘솔을 한 번 연다. 접근 로그에 10.8.0.x가 찍히면 된다
gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap \
  --command 'cd /srv/deploy/nginx && sudo docker compose logs --tail 20 nginx | grep /admin'

# ④ 그다음 nginx 막기가 든 커밋을 배포한다(10단계). 터널을 끄면 404, 켜면 열리는지 본다
```

### 14-2. 기기 등록·빼기

기기에서: WireGuard 앱(App Store·Mac App Store) → **빈 터널 추가** → 앱이 만든 **공개 키**를 복사한다.
비밀 키는 기기에 그대로 둔다.

```bash
# 등록 — 기기 앱에 넣을 값(주소·서버 공개 키·Endpoint·AllowedIPs)을 찍어 준다
gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo bash /srv/deploy/nginx/wireguard/wireguard.sh add my-iphone <기기 공개 키>'

# 목록과 마지막 접속
gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo bash /srv/deploy/nginx/wireguard/wireguard.sh list'

# 빼기 — 기기를 잃어버렸으면 바로
gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo bash /srv/deploy/nginx/wireguard/wireguard.sh remove my-iphone'
```

기기의 **AllowedIPs가 우리 공개 주소 하나뿐**이라 터널을 타는 것은 우리 서버로 가는 통신뿐이다. 켜 둔 채
지내도 다른 인터넷에는 영향이 없다. 켜 둔 동안에는 그 기기의 앱 API 요청도 터널로 와서, 감사 로그의
주소가 공인 IP가 아니라 10.8.0.x로 남는다.

**열쇠는 데이터 디스크(`/srv/wireguard`)에 있다.** VM을 갈아 끼워도 기기를 다시 등록하지 않는다.
`server.key`를 지우면 모든 기기가 끊긴다.
