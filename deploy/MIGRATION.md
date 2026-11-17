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
| 1 인증 | `gcloud auth login`·`gcloud auth application-default login`을 **새 계정**으로. 옛 계정 로그인은 그대로 둔다 |
| 4 VPC | `apply -var project_id="$NEW_PROJECT" -var migration_tunnel=true` — 새 nginx에 UDP 51821이 열린다 |
| 5 시크릿 | 값을 새로 만들지 않고 **옛 쪽에서 그대로 옮긴다**(아래). DB 비밀번호가 다르면 넘긴 뒤 앱이 DB에 못 붙는다 |
| 6 VM | 그대로. `terraform output internal_ips`를 적어 둔다 |
| 7 예산 | **첫날** 건다 |
| 8 DNS·TLS, 9 WIF, 10 배포 | **지금 하지 않는다.** 8은 2절에서 복사로, 9는 넘기는 날, 10은 2절에서 손으로 |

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
**실제로 써 보기**: 내 기기 hosts에 `<새 nginx IP> api.omnime.p-e.kr omnime.p-e.kr`를 넣고 로그인·달력·일정 만들기·
사진 해석·관리 콘솔(운영자 터널은 6절의 새 IP로)을 본다. 끝나면 hosts를 지운다.

치우기 — 사본은 남기지 않는다:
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
| | 2. 지연 0 확인 | `primary-status`의 lag_bytes=0, redis 두 쪽 `master_repl_offset`이 같음 |
| | 3. 새 db·redis 승격 | `nssh db 'sudo bash /srv/deploy/migration/postgres.sh promote'` · `nssh redis 'sudo bash /srv/deploy/migration/redis.sh promote'` |
| | 4. 새 app 기동 | `nssh app 'cd /srv/deploy/app && sudo docker compose up -d'` → readiness (4절 명령) |
| | 5. 옛 nginx → 새 nginx 넘김 — **끊김 끝** | `ossh nginx "sudo bash /srv/deploy/migration/edge-forward.sh on $HUB_IP"` |
| | 6. DNS A 레코드 둘을 새 IP로 | `omnime.p-e.kr`, `api.omnime.p-e.kr` → `dig +short`로 확인 |
| | 7. GitHub 변수 교체(RUNBOOK 9를 새 프로젝트로) | 다음 `main` 머지부터 새 쪽으로 배포 |
| | 8. 새 db 백업 타이머 켜기 | `nssh db 'sudo systemctl enable --now omnime-backup.timer'` |

**되돌리기**: 4에서 새 app이 안 뜨면 — 새 db에 아직 아무 쓰기도 없다 — `ossh app '... docker compose up -d'`로
옛 app을 다시 켜고 끝(DNS·넘김 전이다. 새 db는 standby-init부터 다시). **5 뒤에는 되돌리지 않는다** — 새 db에 들어온
쓰기를 옛 db로 옮길 길이 없다. 문제는 새 쪽에서 고친다.

## 6. 운영자 기기 (/admin)

운영자 터널 열쇠는 2절에서 그대로 옮겨서 **기기를 다시 등록하지 않는다.** 다만 기기 설정의 `Endpoint`와
`AllowedIPs`가 nginx의 공개 IP로 적혀 있다 — 각 기기 WireGuard 앱에서 둘을 새 IP로 고친다. 넘기는 동안 옛 IP로
/admin을 열면 404다(넘김을 타면 출발지가 터널 대역이 아니다).

## 7. 옛 쪽 정리 (지켜본 뒤)

1. 며칠 지켜본 뒤 옛 VM을 **끄기만** 한다(`o compute instances stop ...`) — 되살릴 자리.
2. 터널·넘김을 거둔다(넘긴 뒤 바로): 옛 nginx `data-relay.sh off`·`edge-forward.sh`는 DNS가 다 옮긴 뒤 off,
   `o compute firewall-rules delete omnime-migration-nginx-to-data`, 옛 db `postgres.sh primary-cleanup $OLD_NGINX_IP`,
   손님 셋 `tunnel.sh guest down`, 중계 `hub down`, 새 쪽 `apply -var migration_tunnel=false`,
   새 db의 `/srv/migration-pg`·각 VM의 `/srv/migration-tunnel` 삭제.
3. 옛 쪽 종료일 전에 VM·디스크·고정 IP·NAT·시크릿을 지운다(`terraform destroy` — 디스크의 `prevent_destroy`를
   먼저 풀어야 한다).
4. **지우지 않는 것: Google OAuth 클라이언트가 든 프로젝트와 그 계정.** Google 로그인·캘린더 연동이 거기 묶여 있어,
   지우면 연동한 사용자 전원이 다시 연결하고 앱 업데이트가 필요하다. 서버와는 무관해서 결제 없이도 돈다.

## 기록

### 2026-11 GCP 계정 이동
- 옛 서버 종료 12월 초. 넘기는 날: (적는다) · 통째 복사 걸린 시간: (적는다) · 끊김: (적는다)
- 걸린 곳: (적는다)
