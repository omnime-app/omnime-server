# GCP 배포 런북

빈 GCP 프로젝트에서 도는 서버까지. **명령 순서가 곧 의존 순서다** — 앞 단계를 건너뛰면 뒤가 실패한다.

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
  sts.googleapis.com
```

`iamcredentials`·`sts`는 9단계 WIF에서 쓴다. 지금 같이 켜 두면 그때 막히지 않는다.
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

```bash
gcloud billing budgets create \
  --billing-account="$(gcloud billing projects describe "$PROJECT" --format='value(billingAccountName)' | sed 's|.*/||')" \
  --display-name='omnime prod' \
  --budget-amount=60USD \
  --threshold-rule=percent=0.5 --threshold-rule=percent=0.9 --threshold-rule=percent=1.0
```

## 8. DNS · TLS

```bash
terraform -chdir=terraform/envs/prod output -raw edge_ip
```
그 주소로 A 레코드를 건다. 전파를 확인한 **뒤에** 인증서를 받는다 — Let's Encrypt는 주당 발급
한도가 있어서 실패를 반복하면 잠긴다.

```bash
dig +short <도메인>          # edge_ip와 같아야 한다

gcloud compute ssh omnime-prod-nginx --zone "$ZONE" --tunnel-through-iap
# nginx VM 안에서
sudo docker run --rm -v /srv/letsencrypt:/etc/letsencrypt -v /srv/nginx/acme:/var/www/certbot \
  certbot/certbot certonly --webroot -w /var/www/certbot -d <도메인> --agree-tos -m <이메일> -n
```

인증서는 `/srv/letsencrypt`(데이터 디스크)에 남아 VM을 갈아끼워도 살아남는다.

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
```

## 10. 첫 배포

```bash
gh workflow run deploy.yml -f image_tag="sha-$(git rev-parse --short=12 origin/main)" -f environment=prod
gh run watch
```

순서는 워크플로가 지킨다: **db·redis → app → readiness 대기 → nginx.**

확인:
```bash
curl -fsS https://<도메인>/actuator/health/readiness
gcloud compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo docker compose --project-directory /srv/deploy/app logs --tail 50'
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

# 시크릿 갱신 — 새 버전을 넣고 컨테이너를 다시 띄운다 (기동할 때 한 번 읽는다)
gcloud secrets versions add omnime-app-secrets --data-file=secret/.env.app
gcloud compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap \
  --command 'sudo systemctl restart google-startup-scripts && cd /srv/deploy/app && sudo docker compose up -d --force-recreate'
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

---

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
