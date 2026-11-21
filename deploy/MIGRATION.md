# 서버 이관 매뉴얼 — 다른 계정·프로젝트(·클라우드)로 통째로 옮기기

운영 중인 서버 전부(nginx·app·db·redis)를 **끊김 몇 분으로** 다른 곳에 옮기는 절차다. 2026-11 GCP 계정 이동
때 처음 썼고, 다음에도 그대로 따라 하도록 값은 맨 위 한 곳에서만 정한다. **처음부터 끝까지 순서대로 한다.**

새 쪽을 세우는 단계 자체는 `RUNBOOK.md`(빈 프로젝트 → 도는 서버)를 따른다. 이 문서는 그 위에 얹는 것 —
두 쪽을 잇고, 데이터를 따라가게 하고, 넘기고, 옛 쪽을 정리하는 것 — 만 적는다.

```
          ┌─────────────── 옛 쪽 (지금 운영) ───────────────┐          ┌──────────── 새 쪽 ────────────┐
 사용자 ─DNS─▶ nginx ─▶ app ─┬─▶ db (주)    ◀──┐                                    db (레플리카)    ·10.9.0.21
                            └─▶ redis (주) ◀──┤ data-relay(5432·6379)              redis (레플리카) ·10.9.0.22
                                    옛 nginx ·10.9.0.10 ══ wg1 ══▶ 새 nginx(중계) 10.9.0.1 ◀══ wg1 ══╝
 넘기는 날: 옛 app 멈춤 → 새 db·redis 승격 → 새 app → 옛 nginx는 새 nginx로 TCP 넘김 → DNS 변경
```

**왜 이 모양인가**
- **새 db·redis는 바깥 주소가 없다.** 그래서 바깥 주소가 있는 새 nginx를 WireGuard 중계로 두고, 손님들이 거기에
  *밖에서 안으로* 붙는다(`migration/tunnel.sh`, 이관 전용 wg1). 클라우드가 달라도 같은 절차다. (GCP↔GCP라면 VPC
  피어링도 되지만 대역이 겹치면 안 되고 GCP 밖에서는 안 된다 — 그래서 쓰지 않는다.)
- **옛 db·redis 기계에는 아무것도 깔지 않는다.** 옛 쪽에서 바깥 주소와 WireGuard가 이미 있는 것은 nginx뿐이라,
  옛 nginx가 손님이 되어 터널로 온 5432·6379를 옛 db·redis로 넘긴다(`migration/data-relay.sh`). 옛 db에서 바뀌는
  것은 복제 계정과 허용 한 줄뿐이다. 대가로 이관 기간에는 옛 방화벽에 nginx → db·redis 길이 열린다(7절에서 닫음).
- **운영자 터널 wg0과 섞지 않는다.** wg0 대역은 /admin이 열리는 "운영자 기기"라, 새 db를 거기 넣으면 관리자 화면에
  닿는다. 같은 도구로 wg1을 따로 띄운다.
- **넘기기 전에는 옛 db가 주 서버다.** 운영 쓰기가 옛 app → 옛 db로 들어오고, 복제는 쓰기를 받는 쪽에서 따라가는
  쪽으로만 흐른다. 새 쪽을 미리 주 서버로 만들면 운영 DB 요청이 전부 터널을 지나 느려지고 터널이 끊기면 운영이 선다.
  **주 서버는 넘기는 날 `promote` 한 번에 바뀐다.** 옛 쪽 재시작은 없다(`wal_level=replica`면).
- **레플리카에는 앱을 붙일 수 없다**(읽기 전용이라 Flyway부터 실패). 넘기기 전 확인은 레플리카 디스크 스냅샷으로
  만든 사본에서, 푸시·주기 작업을 끄고 한다(4절). 백업(R2)은 비상용이라 이관에 쓰지 않는다.

---

## 0. 값 정하기 — 이 블록만 고친다

```bash
export OLD_PROJECT=<옛 프로젝트 ID>
export NEW_PROJECT=<새 프로젝트 ID>
export OLD_ACCOUNT=<옛 계정 이메일>     # gcloud auth list 에 보이는 이름
export NEW_ACCOUNT=<새 계정 이메일>
export ZONE=asia-northeast3-a REGION=asia-northeast3

# 두 계정을 오가는 줄임말. **모든 명령은 이것으로 부른다** — 계정·프로젝트를 빠뜨리면 엉뚱한 쪽에 적용된다.
o() { gcloud --account "$OLD_ACCOUNT" --project "$OLD_PROJECT" "$@"; }
n() { gcloud --account "$NEW_ACCOUNT" --project "$NEW_PROJECT" "$@"; }
ossh() { o compute ssh "omnime-prod-$1" --zone "$ZONE" --tunnel-through-iap --command "$2"; }
nssh() { n compute ssh "omnime-prod-$1" --zone "$ZONE" --tunnel-through-iap --command "$2"; }
```

터널 주소(고정, 고치지 않는다): 중계(새 nginx) `10.9.0.1` · 옛 nginx `.10` · 새 db `.21` · 새 redis `.22`.

**사람이 하는 것**(에이전트에게 맡기지 않는다): 새 계정·프로젝트 만들기와 결제 연결, `gcloud auth login`·
`gcloud auth application-default login`(새 계정으로 한 번씩 — 비밀번호를 대화에 쓰지 않는다), DNS 바꾸기,
넘기는 날 정하기. **비밀값·인증서·복제 비밀번호는 화면에 띄우지 않는다** — 아래 명령은 전부 두 쪽을 파이프로 잇는다.

**이관 동안 서버 `main` 머지를 멈춘다.** 배포가 옛 쪽을 다시 띄우며 순서가 섞인다. 급한 고침은 넘긴 뒤에.

## 1. 새 쪽 세우기 — `RUNBOOK.md` 1~7을 `PROJECT=$NEW_PROJECT`로

다른 점만 적는다.

| 런북 | 이관 때 |
|---|---|
| 1 인증 | `gcloud auth login`·`gcloud auth application-default login`을 **새 계정**으로. 옛 계정 로그인은 그대로 둔다. 이어서 `gcloud auth application-default set-quota-project "$NEW_PROJECT"` — 안 하면 Terraform이 403으로 멈춘다 |
| 2 API | 런북 목록 그대로(`iam`·`cloudresourcemanager` 포함). 빠지면 6에서 `SERVICE_DISABLED` |
| 4 VPC | `apply -var project_id="$NEW_PROJECT" -var migration_tunnel=true` — 새 nginx에 UDP 51821이 열린다 |
| 5 시크릿 | 값을 새로 만들지 않고 **옛 쪽에서 그대로 옮긴다**(아래). DB 비밀번호가 다르면 넘긴 뒤 앱이 DB에 못 붙는다 |
| 6 VM | 그대로. `terraform output internal_ips`를 적어 둔다. **작은 VM은 기동 스크립트가 5분 넘게 걸린다**(Docker 설치) — `nssh <role> 'sudo journalctl -u google-startup-scripts -f'`로 끝난 것을 보고 2절로 간다 |
| 7 예산 | **첫날** 건다. 금액은 결제 계정 통화(원화면 `KRW`). 무료 크레딧만 쓰면 건너뛰어도 된다 |
| 8 DNS·TLS | **하지 않는다.** 2절에서 인증서를 통째 복사한다 |
| 9 WIF | **미리 만든다**(세 저장소 몫 — 런북 9). 만들기만 하면 옛 쪽에 영향이 없다. GitHub 변수 교체는 4-2절 |
| 10 배포 | 2절에서 손으로 한 번. 그 뒤로는 4-2절부터 GitHub 배포를 쓴다 |

시크릿 옮기기 — 값은 파이프 안에서만 지나간다:
```bash
for s in omnime-app-secrets omnime-apns-key omnime-db-password omnime-backup-r2 dockerhub-token; do
  o secrets versions access latest --secret="$s" | n secrets versions add "$s" --data-file=- >/dev/null \
    && echo "copied $s"
done
# 확인 — 값은 비교만 한다
for s in omnime-app-secrets omnime-apns-key omnime-db-password omnime-backup-r2 dockerhub-token; do
  cmp -s <(o secrets versions access latest --secret="$s") <(n secrets versions access latest --secret="$s") \
    && echo "same $s" || echo "DIFFERENT $s"
done
```
VM이 이미 떠 있었다면 시크릿을 다시 받게 기동 스크립트를 한 번 돌린다: `nssh <role> 'sudo google_metadata_script_runner startup'`.

## 2. 새 쪽에 파일·인증서 놓기

**nginx의 데이터 넷을 옮긴다** — 인증서(`letsencrypt`), 운영자 터널 열쇠(`wireguard`), 관리 콘솔(`omnime-admin`),
랜딩(`omnime-landing`). 인증서는 도메인에 묶여 있어 IP가 바뀌어도 그대로 쓰이고, **DNS가 옮기기 전에는 새로 발급할
수 없으므로 복사가 유일한 길이다.** 개인키가 들어 있으니 디스크에 풀지 않고 ssh 두 개를 잇는다.
```bash
ossh nginx 'sudo tar -C /srv -czf - letsencrypt wireguard omnime-admin omnime-landing' \
  | nssh nginx 'sudo tar -C /srv -xzf - && sudo ls /srv/letsencrypt/live'
# 인증서 남은 날 — 30일 아래면 옛 쪽에서 먼저 갱신(RUNBOOK 8-4)하고 다시 옮긴다
nssh nginx 'sudo openssl x509 -enddate -noout -in /srv/letsencrypt/live/omnime/fullchain.pem'
```

배포 파일 놓기 — 배포 워크플로가 하는 것을 손으로 한다(GitHub 변수가 아직 옛 쪽을 가리키므로):
```bash
APP_IP=$(n compute instances describe omnime-prod-app --zone "$ZONE" --format='value(networkInterfaces[0].networkIP)')
DB_IP=$(n compute instances describe omnime-prod-db --zone "$ZONE" --format='value(networkInterfaces[0].networkIP)')
REDIS_IP=$(n compute instances describe omnime-prod-redis --zone "$ZONE" --format='value(networkInterfaces[0].networkIP)')
printf 'OMNIME_IMAGE=%s\nDB_HOST=%s\nREDIS_HOST=%s\n' "<운영 중인 이미지:태그>" "$DB_IP" "$REDIS_IP" > deploy/app/.env
printf 'APP_HOST=%s\n' "$APP_IP" > deploy/nginx/.env
for role in db redis app nginx; do
  nssh "$role" 'sudo mkdir -p /srv/deploy && sudo chown -R $USER /srv/deploy'
  n compute scp --recurse "deploy/$role" deploy/migration "omnime-prod-$role:/srv/deploy/" --zone "$ZONE" --tunnel-through-iap
done
rm deploy/app/.env deploy/nginx/.env
```
`<운영 중인 이미지:태그>`는 옛 app의 것과 같게: `ossh app 'sudo cat /srv/deploy/app/.env' | grep OMNIME_IMAGE`.

띄우는 것은 **nginx와 redis만**이다. **db는 띄우지 않는다** — 빈 DB로 initdb가 돌면 3-2가 거절한다. app은 4절에서.
```bash
nssh nginx 'cd /srv/deploy/nginx && sudo sh select-tls-phase.sh && sudo docker compose up -d --wait'
nssh redis 'cd /srv/deploy/redis && sudo docker compose up -d --wait'
```
**db의 백업 타이머는 켜지 않는다.** 레플리카에서 돌면 옛 쪽과 같은 R2 자리에 겹쳐 쓴다. 넘긴 뒤 켠다(5절).

## 3. 잇고 따라가게 하기

### 3-1. 터널 (`migration/tunnel.sh`) — 옛 쪽은 nginx만
```bash
nssh nginx 'sudo bash /srv/deploy/migration/tunnel.sh hub up'          # 마지막 줄의 hub public key를 적는다
HUB_KEY=<위 값>
HUB_IP=$(n compute addresses list --format='value(address)' --filter='name~nginx')

# 옛 nginx에 스크립트를 놓는다(넘기는 날 edge-forward도 여기서 쓴다)
o compute scp --recurse deploy/migration omnime-prod-nginx:/srv/deploy/ --zone "$ZONE" --tunnel-through-iap

join() {  # join <o|n> <role> <이름> <터널 주소>
  local key; key=$(${1}ssh "$2" 'sudo bash /srv/deploy/migration/tunnel.sh guest key')
  nssh nginx "sudo bash /srv/deploy/migration/tunnel.sh hub add $3 $4 $key"
  ${1}ssh "$2" "sudo bash /srv/deploy/migration/tunnel.sh guest up $4 $HUB_IP $HUB_KEY"
}
join o nginx old-nginx 10.9.0.10
join n db new-db 10.9.0.21;  join n redis new-redis 10.9.0.22
```
확인 — 세 손님 모두 handshake 시각이 0이 아니어야 한다:
```bash
nssh nginx 'sudo bash /srv/deploy/migration/tunnel.sh hub list'
nssh db 'ping -c2 10.9.0.10'
```
안 되면: 0인 손님의 열쇠를 `hub list`와 대조 → 새 쪽 방화벽에 51821이 있는지(`n compute firewall-rules list`) →
그 VM이 밖으로 나갈 수 있는지(Cloud NAT).

### 3-2. 옛 nginx에서 옛 db·redis로 넘기기 (`migration/data-relay.sh`)
옛 방화벽에 이관 동안만 길 두 줄을 연다(옛 쪽 테라폼은 건드리지 않고, 7절에서 지운다):
```bash
o compute firewall-rules create omnime-migration-nginx-to-data --network omnime \
  --source-tags nginx --target-tags db,redis --allow tcp:5432,tcp:6379
OLD_DB_IP=$(o compute instances describe omnime-prod-db --zone "$ZONE" --format='value(networkInterfaces[0].networkIP)')
OLD_REDIS_IP=$(o compute instances describe omnime-prod-redis --zone "$ZONE" --format='value(networkInterfaces[0].networkIP)')
OLD_NGINX_IP=$(o compute instances describe omnime-prod-nginx --zone "$ZONE" --format='value(networkInterfaces[0].networkIP)')
ossh nginx "sudo bash /srv/deploy/migration/data-relay.sh on $OLD_DB_IP $OLD_REDIS_IP"
```
넘김은 옛 nginx의 터널 주소(10.9.0.10)에서만 듣는다 — 인터넷 쪽으로는 열리지 않는다.

### 3-3. Postgres — 물리 복제 (`migration/postgres.sh`)
옛 db가 보는 출발지는 옛 nginx의 내부 IP다(넘김을 거쳐 오므로).
```bash
o compute scp --recurse deploy/migration omnime-prod-db:/srv/deploy/ --zone "$ZONE" --tunnel-through-iap
ossh db "sudo bash /srv/deploy/migration/postgres.sh primary-allow $OLD_NGINX_IP"   # 복제 계정·허용 줄·슬롯(reload만)
# 복제 비밀번호를 옛 db → 새 db로(화면에 안 나온다)
ossh db 'sudo cat /srv/migration-pg/replication.pass' \
  | nssh db 'sudo install -d -m 700 /srv/migration-pg && sudo tee /srv/migration-pg/replication.pass >/dev/null && sudo chmod 600 /srv/migration-pg/replication.pass'
nssh db 'sudo bash /srv/deploy/migration/postgres.sh standby-init 10.9.0.10'    # 통째 복사 뒤 레플리카로 기동
```
통째 복사는 DB 크기만큼 걸린다(아래 기록). 끝나면:
```bash
ossh db 'sudo bash /srv/deploy/migration/postgres.sh primary-status'   # lag_bytes가 0 근처, slot active=t
nssh db 'sudo bash /srv/deploy/migration/postgres.sh standby-status'   # in_recovery=t, status=streaming
```
**옛 디스크 보호**: 레플리카가 멈춰도 옛 쪽 WAL은 4GB까지만 붙든다. 넘으면 슬롯이 버려지고(`wal_status=lost`)
레플리카는 `/srv/postgres`를 비우고 standby-init부터 다시 한다. 운영을 지키는 쪽을 골랐다.

### 3-3-1. Redis (`migration/redis.sh`)
```bash
nssh redis 'sudo bash /srv/deploy/migration/redis.sh follow 10.9.0.10'
nssh redis 'sudo bash /srv/deploy/migration/redis.sh status'   # role:slave, master_link_status:up (처음 몇 초는 down)
```
**재시작을 넘지 않는다.** 새 redis 컨테이너가 다시 떴으면 `role:master`로 보인다 — follow를 다시 한다.

### 3-4. 매일 한 번 보기(넘기는 날까지)
```bash
ossh db 'sudo bash /srv/deploy/migration/postgres.sh primary-status'
nssh redis 'sudo bash /srv/deploy/migration/redis.sh status'
nssh nginx 'sudo bash /srv/deploy/migration/tunnel.sh hub list'
```

## 4. 넘기기 전 확인 — 사본으로 새 앱 띄우기

말이 둘이라 헷갈린다 — **레플리카**는 새 db VM에서 옛 db를 실시간으로 따라가는 읽기 전용 DB(넘기는 날 승격할 것)이고,
**사본**은 그 레플리카 디스크를 스냅샷 떠서 새 app VM 안에 따로 띄운 DB(`check-db`, 그 시점에 멈춤, 쓰기 가능, 버릴 것)다.

레플리카 디스크를 스냅샷 → 디스크로 만들어 **새 app VM**에 붙이고, 그 위에서 앱을 푸시·주기 작업 없이 띄운다
(`migration/app-check.yml`이 끌 것을 다 끈다).
```bash
n compute disks snapshot omnime-prod-db-data --zone "$ZONE" --snapshot-names=migration-check
n compute disks create migration-check --zone "$ZONE" --source-snapshot=migration-check --type=pd-standard
n compute instances attach-disk omnime-prod-app --zone "$ZONE" --disk=migration-check --device-name=check
nssh app 'set -e; sudo mkdir -p /mnt/check && sudo mount /dev/disk/by-id/google-check /mnt/check
  sudo rm -f /mnt/check/postgres/standby.signal     # 사본은 레플리카가 아니라 혼자 서는 DB로 뜬다
  cd /srv/deploy/app && sudo docker compose -f docker-compose.yml -f /srv/deploy/migration/app-check.yml up -d'
nssh app 'for i in $(seq 1 60); do curl -fsS localhost:8080/actuator/health/readiness && exit 0; sleep 5; done; exit 1'
```
**덧씌우개를 기본으로 깐다** — `docker-compose.override.yml`은 compose가 자동으로 읽는다. 그래서 4-2절의 GitHub
배포(`docker compose up -d`)가 돌아도 앱은 사본에 붙고 푸시·정기 작업·봇은 꺼진 채로 뜬다:
```bash
nssh app 'cd /srv/deploy/app && sudo cp /srv/deploy/migration/app-check.yml docker-compose.override.yml && sudo docker compose up -d'
# 확인 — DB_URL이 check-db, 정기 작업·APNs가 false여야 한다
nssh app 'cd /srv/deploy/app && sudo docker compose config | grep -E "DB_URL|OMNIME_WORKER_ENABLED|APNS_ENABLED"'
```
> **덧씌우개 없이 진짜 설정으로 띄우면 안 된다.** 레플리카에 붙은 앱은 정기 작업이 쓰기에 실패하고, 못 보낸 푸시를
> 계속 다시 보내 옛 서버와 함께 **같은 사람에게 푸시가 두 번** 간다. 메신저 봇도 둘이 된다.

**실제로 써 보기**: 내 기기 hosts에 `<새 nginx IP> api.omnime.p-e.kr omnime.p-e.kr`를 넣고 로그인·달력·일정 만들기·
사진 해석·관리 콘솔(운영자 터널은 6절의 새 IP로)을 본다. 끝나면 hosts를 지운다.

### 4-1. 이 확인이 못 잡는 것
사본은 **푸시를 끄고** 뜬다. 그래서 APNs 열쇠를 못 읽는 문제는 여기서 안 보이고 넘기는 날 처음 드러난다(2026-11에
겪음 — 5절 4단계). 넘기기 전에 열쇠 파일과 **그 폴더** 주인이 컨테이너 사용자(1001)인지 본다:
```bash
nssh app 'sudo stat -c "%U %a %n" /srv/secrets /srv/secrets/apns.p8'   # 둘 다 1001(또는 그 이름)이어야 한다
o compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap --command 'sudo sha256sum /srv/secrets/apns.p8'
n compute ssh omnime-prod-app --zone "$ZONE" --tunnel-through-iap --command 'sudo sha256sum /srv/secrets/apns.p8'   # 옛과 같아야 한다
```

### 4-2. GitHub 배포를 새 쪽으로 돌려 한 번 돌려 보기
덧씌우개를 깐 뒤라면 넘기기 전에 바꿔도 안전하다 — 도메인이 옛 쪽이라 사용자에게 닿지 않는다. 배포 길(키 없는
로그인 → IAP → 파일 복사 → 기동 → 준비 확인)이 끝까지 도는지 넘기기 전에 본다.
1. 세 저장소의 GitHub 변수를 새 프로젝트로(런북 9 표).
2. 서버 `develop → main` release를 한 번 낸다(앱 코드가 그대로여도 된다) → Deploy가 초록이고 새 app 이미지 태그가 바뀌었는지.
3. 이때부터 **main 머지는 새 쪽으로만 간다.** 앱 코드를 바꾸는 release는 넘긴 뒤에 낸다(옛 쪽에 안 간다).
4. 배포가 새 db에 백업 타이머를 켠다. 레플리카도 같은 내용이라 R2의 같은 칸을 같은 내용으로 덮는다 — 둬도 된다.

치우기 — **넘기는 날 5절 4단계에서 한다.** 넘기지 않고 접을 때만 여기서:
```bash
nssh app 'cd /srv/deploy/app && sudo docker compose -f docker-compose.yml -f /srv/deploy/migration/app-check.yml down -v && sudo umount /mnt/check'
n compute instances detach-disk omnime-prod-app --zone "$ZONE" --disk=migration-check
n compute disks delete migration-check --zone "$ZONE" -q && n compute snapshots delete migration-check -q
```

## 5. 넘기는 날 (새벽, 끊김 5~10분)

**하루 전**: DNS TTL을 300초로 내린다(p-e.kr 관리 화면). 3-4 확인이 모두 정상인지 본다.

| 시각 | 할 일 | 명령 / 확인 |
|---|---|---|
| | 1. 옛 app 멈춤 — **여기서부터 끊김** | `ossh app 'cd /srv/deploy/app && sudo docker compose stop'` |
| | 2. 지연 0 확인 | `primary-status`의 lag_bytes=0 · redis는 **옛 쪽 `INFO replication` 한 번**에서 `slave0 … offset`과 `master_repl_offset`이 같음(아래 주의) |
| | 3. 새 db·redis 승격 | `nssh db 'sudo bash /srv/deploy/migration/postgres.sh promote'` · `nssh redis 'sudo bash /srv/deploy/migration/redis.sh promote'` |
| | 4. 새 app을 진짜 DB로 | 덧씌우개 치우고 기동: `nssh app 'cd /srv/deploy/app && sudo rm docker-compose.override.yml && sudo docker compose up -d --remove-orphans'` → `docker compose config`로 `DB_URL`이 새 db 내부 IP인지 → readiness. 이어서 사본 디스크·스냅샷 삭제(4절 치우기에서 `down -v` 뺀 셋) |
| | 5. 옛 nginx → 새 nginx 넘김 — **끊김 끝** | `ossh nginx "sudo bash /srv/deploy/migration/edge-forward.sh on $HUB_IP"` |
| | 6. DNS A 레코드 둘을 새 IP로 | `omnime.p-e.kr`, `api.omnime.p-e.kr` → `dig +short`로 확인 |
| | 7. GitHub 변수 | 4-2에서 바꿨으면 할 일 없음. 아니면 지금 세 저장소(런북 9 표) |
| | 8. 새 db 백업 타이머 | 4-2 배포가 켰으면 `systemctl list-timers omnime-backup.timer`로 확인만. 아니면 `enable --now` |
| | 9. 실제 요청 보기 | `nssh app 'cd /srv/deploy/app && sudo docker compose logs api --since 5m | grep RequestTraceFilter | tail'` — 사용자 요청이 200으로 들어오는지 |

**redis 지연을 두 기계에서 따로 읽지 않는다.** 옛 주 서버는 10초마다 PING을 복제 흐름에 실어 offset이 계속 오른다.
옛 쪽을 읽고 몇 초 뒤 새 쪽을 읽으면 수십 바이트 어긋나 보인다(2026-11에 39바이트 차이로 한 번 멈춤). 옛 쪽 한 번의
`INFO replication`에 든 `slave0:…offset=`과 `master_repl_offset`이 같으면 다 따라온 것이다.

**4단계에서 앱이 안 뜨면** 로그부터: `nssh app 'cd /srv/deploy/app && sudo docker compose logs api --since 5m | grep -E "Caused by|ERROR" | tail'`.
2026-11에는 `APNs private key is not a readable PKCS#8 EC key … Illegal base64 character 2e`였다 — 열쇠 내용은 같고
`/srv/secrets` 폴더가 root 0700이라 컨테이너가 못 들어간 것(앱은 못 읽은 경로 문자열을 키로 보고 디코드한다).
`sudo chown 1001 /srv/secrets && sudo docker compose restart api`로 풀렸고, 기동 스크립트는 고쳤다(#598).

**되돌리기**: 4에서 새 app이 안 뜨고 금방 못 고치면 — 새 db에 아직 아무 쓰기도 없다 — `ossh app '... docker compose up -d'`로
옛 app을 다시 켜고 끝(DNS·넘김 전이다. 새 db는 standby-init부터 다시). **5 뒤에는 되돌리지 않는다** — 새 db에 들어온
쓰기를 옛 db로 옮길 길이 없다. 문제는 새 쪽에서 고친다.

## 6. 운영자 기기 (/admin)

**먼저 새 nginx에 터널이 떠 있는지 본다.** 열쇠 파일을 옮겨도 터널은 저절로 서지 않는다 — 기동 스크립트는 첫
부팅에 유닛 파일이 없어 건너뛴다. 2026-11에는 이걸 안 봐서 넘긴 뒤 /admin에 아무도 못 들어갔다(지금은 배포가
세운다, #600). 손으로 세우기:
```bash
nssh nginx 'sudo install -m 644 /srv/deploy/nginx/wireguard/omnime-wireguard.service /etc/systemd/system/ \
  && sudo systemctl daemon-reload && sudo systemctl enable --now omnime-wireguard.service'
nssh nginx 'systemctl is-active omnime-wireguard; sudo wg show wg0 | grep -E "public key|listening|peer"'   # 서버 공개 키가 기기 설정의 PublicKey와 같아야 한다
nssh nginx 'cd /srv/deploy/nginx && sudo docker compose logs --since 5m nginx | grep " /admin" | tail -3'      # 기기를 붙인 뒤 10.8.0.x가 찍히면 된다
```

운영자 터널 열쇠는 2절에서 그대로 옮겨서 **기기를 다시 등록하지 않는다.** 다만 기기 설정의 `Endpoint`와
`AllowedIPs`가 nginx의 공개 IP로 적혀 있다 — 각 기기 WireGuard 앱에서 둘을 새 IP로 고친다. 넘기는 동안 옛 IP로
/admin을 열면 404다(넘김을 타면 출발지가 터널 대역이 아니다).

## 7. 옛 쪽 정리 (지켜본 뒤)

**순서 요약** — ① 넘긴 직후 복제·터널 장치를 걷는다 → ② 옛 IP로 오는 연결이 0이면 옛 VM을 **끄기만** 한다 → ③ 옛 쪽
종료일 전에 지운다. ①②는 되돌릴 수 있고 ③만 못 되돌린다.

옛 IP로 아직 오는지 — 0이면 끌 수 있다:
```bash
ossh nginx 'echo $(( $(sudo ss -tn state established "( sport = :443 or sport = :80 )" | wc -l) - 1 ))'
dig api.omnime.p-e.kr +noall +answer   # 둘째 칸(TTL)만큼은 옛 IP를 기억하는 기기가 있을 수 있다
```

1. 며칠 지켜본 뒤 옛 VM을 **끄기만** 한다(`o compute instances stop ...`) — 되살릴 자리.
2. 터널·넘김을 거둔다(넘긴 뒤 바로): 옛 nginx `data-relay.sh off`·`edge-forward.sh`는 DNS가 다 옮긴 뒤 off,
   `o compute firewall-rules delete omnime-migration-nginx-to-data`, 옛 db `postgres.sh primary-cleanup $OLD_NGINX_IP`,
   손님 셋 `tunnel.sh guest down`, 중계 `hub down`, 새 쪽 `apply -var migration_tunnel=false`,
   새 db의 `/srv/migration-pg`·각 VM의 `/srv/migration-tunnel` 삭제.
   새 쪽 `apply`는 `terraform/envs/shared`에서 `CLOUDSDK_CORE_ACCOUNT=$NEW_ACCOUNT terraform plan -var project_id=$NEW_PROJECT
   -var migration_tunnel=false -out=…` → 방화벽 한 줄 destroy만 나오는지 보고 apply.
3. 옛 쪽 종료일 전에 VM·디스크·고정 IP·NAT·시크릿을 지운다(`terraform destroy` — 디스크의 `prevent_destroy`를
   먼저 풀어야 한다). 옛 쪽 Terraform state가 옛 프로젝트 버킷에 있으므로 **그 버킷은 맨 마지막에** 지운다.
   옛 쪽 GitHub 배포 자격(WIF 풀·`omnime-*-deploy` 서비스 계정 셋)도 함께 지운다.
4. **지우지 않는 것: Google OAuth 클라이언트가 든 프로젝트와 그 계정.** Google 로그인·캘린더 연동이 거기 묶여 있어,
   지우면 연동한 사용자 전원이 다시 연결하고 앱 업데이트가 필요하다. 서버와는 무관해서 결제 없이도 돈다.

## 기록

### 2026-11 GCP 계정 이동 (옛 계정 프로젝트 → 새 계정의 새 프로젝트)
- 까닭: 옛 계정 프로젝트가 12월 초에 끝난다. 범위 전부(nginx·app·db·redis + 관리 콘솔·랜딩·인증서·운영자 터널).
- 크기: DB 79MB(회원 124), Redis 키 약 1,000개. Postgres 통째 복사(`standby-init`) **1분 안**.
- 새 nginx 고정 IP `34.64.56.157`(옛 `34.64.203.235`). 내부 nginx .2 · redis .3 · db .4 · app .5.

| 날짜·시각(KST) | 한 일 |
|---|---|
| 11-17 | 새 쪽 세우기(1절)·시크릿 5개·nginx 데이터 복사(2절)·터널·넘김·복제(3절). 사본으로 새 앱 확인(4절) 후 치움 |
| 11-17~21 | 레플리카 유지. 서버 main 머지 멈춤 |
| 11-21 낮 | 새 프로젝트에 WIF·배포 계정 셋(런북 9), GitHub 변수 세 저장소 교체. WireGuard 열쇠·기기 2대 해시 옛=새 확인 |
| 11-21 | 덧씌우개 깔고(4절) release #597 → **새 쪽으로 첫 GitHub 배포 성공** |
| 18:58 | 옛 app 멈춤 — **끊김 시작** |
| 18:59 | pg lag 0 · redis offset 같음(따로 읽어 39바이트 어긋나 보여 한 번 멈췄다 — 5절 주의) |
| 19:00 | 새 db·redis 승격 |
| 19:00~19:07 | 새 app이 APNs 열쇠 폴더 권한으로 기동 실패 → `chown` 후 UP(5절 4단계 주의) |
| 19:08 | 옛 nginx `edge-forward on` — **끊김 끝(약 10분)**. 사용자가 DNS 둘을 새 IP로(TTL 300) |
| 19:10~ | 실제 요청 200, 정기 작업·캘린더 가져오기 동작, 백업 타이머 확인. 사본 디스크·스냅샷 삭제 |
| 19:20~ | 7절 ①: data-relay off · 옛 방화벽 임시 규칙 삭제 · 옛 db 슬롯·복제 계정 정리 · 터널 손님 셋·중계 down · 새 쪽 `migration_tunnel=false` apply · 이관 파일 삭제 |
| 19:30~ | 7절 ②: 옛 app·db·redis 끔 → 옛 IP 연결 0 확인 후 옛 nginx도 끔 |

**걸린 곳 · 다음엔**
- APNs 열쇠 폴더 권한 — 사본 확인은 푸시를 꺼서 못 잡았다. 4-1에 확인 명령, 기동 스크립트 고침(#598).
- redis offset을 두 기계에서 따로 읽어 어긋나 보임 — 5절 주의.
- 배포 저장소가 서버 하나인 줄 알았는데 랜딩·관리 콘솔도 nginx에 직접 올린다 — 런북 9에 셋 다.
- 런북에 빠졌던 것: API `iam`·`cloudresourcemanager`, ADC 쿼터 프로젝트, 예산 통화. 런북 1·2·7에 넣음.
- 넘긴 뒤 운영자 터널(wg0)이 새 nginx에 없었다 — 열쇠 해시만 보고 터널이 떴는지 안 봐서 사용자가 처음 알렸다. 6절에 확인, 배포가 세우게(#600).
- 레플리카 상태로 GitHub 배포를 돌리면 진짜 설정으로 앱이 떠 푸시가 겹칠 뻔했다 — 덧씌우개를 `docker-compose.override.yml`로 깔아 막았다(4절).

**남은 것**
- 운영자 기기 WireGuard 앱의 `Endpoint`·`AllowedIPs`를 새 IP로(6절, 각 기기에서).
- 7절 ③ 옛 쪽 지우기 — 12월 초 종료 전. 옛 VM 넷은 꺼진 채 남아 있다. OAuth 클라이언트가 든 프로젝트는 지우지 않는다.
