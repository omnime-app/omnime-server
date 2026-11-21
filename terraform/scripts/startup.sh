#!/usr/bin/env bash
# 기계를 세우는 것까지만 한다. **앱 배포는 여기서 하지 않는다** — startup script가 배포 도구가 되면
# 무엇이 언제 올라갔는지 남지 않고 되돌릴 방법도 없다.
#
# 부팅마다 다시 돈다. 그래서 모든 단계가 여러 번 돌아도 결과가 같아야 한다.
set -euo pipefail

readonly METADATA='http://metadata.google.internal/computeMetadata/v1'
readonly DATA_DEVICE=/dev/disk/by-id/google-data
readonly DATA_MOUNT=/srv
readonly SWAPFILE=/swapfile

log() { echo "[startup] $*"; }

metadata() {
  curl -fsS -H 'Metadata-Flavor: Google' "$METADATA/$1" 2>/dev/null || true
}

# 역할은 Terraform이 메타데이터로 넣어 준다. 스크립트를 역할마다 복사하지 않는 이유이고, 복사하면
# 공통 부분이 넷으로 갈라져 한 곳만 고치는 날이 온다.
readonly ROLE="$(metadata instance/attributes/role)"
# 크기는 역할마다 다르다. 값을 못 읽으면 2G로 간다 — 스왑이 아예 없는 것보다는 낫다.
readonly SWAP_GB="$(metadata instance/attributes/swap-gb)"
log "role=${ROLE:-unknown} swap=${SWAP_GB:-2}G"

# ---------------------------------------------------------------------------
# 1. 데이터 디스크
#
# 이미 파일시스템이 있으면 만들지 않는다. **이 판단을 빠뜨리면 재부팅이 데이터를 지운다.**
# ---------------------------------------------------------------------------
if [ -e "$DATA_DEVICE" ]; then
  if ! blkid "$DATA_DEVICE" >/dev/null 2>&1; then
    log "formatting $DATA_DEVICE"
    mkfs.ext4 -m 0 -F -E lazy_itable_init=0,lazy_journal_init=0,discard "$DATA_DEVICE"
  fi
  mkdir -p "$DATA_MOUNT"
  # nofail이 없으면 디스크를 떼어낸 채로 부팅했을 때 기계가 복구 모드로 떨어져 SSH도 되지 않는다.
  if ! grep -q "$DATA_MOUNT" /etc/fstab; then
    echo "$DATA_DEVICE $DATA_MOUNT ext4 discard,defaults,nofail 0 2" >>/etc/fstab
  fi
  mount -a
  # 디스크를 키우는 것과 파일시스템을 키우는 것은 다른 일이다. terraform에서 크기 한 줄을 올리면
  # 블록 장치만 커지고 ext4는 그대로라, 늘렸는데도 계속 가득 찬 채로 남는다. 이미 맞는 크기면
  # 아무 일도 하지 않는다.
  resize2fs "$DATA_DEVICE" || log "resize2fs skipped"
  log "data disk mounted at $DATA_MOUNT"
else
  log "no data disk attached"
fi

# ---------------------------------------------------------------------------
# 2. 스왑
#
# app은 임베딩 모델을 처음 읽을 때 순간적으로 튄다. 스왑이 없으면 그 몇 초 때문에 OOM 킬러가
# JVM을 가져가고, 증상은 "가끔 부팅에 실패한다"로 나타나 원인을 찾기 어렵다.
#
# **e2-micro(1GB)에서는 app의 상주 사용량이 이미 램을 넘는다.** 그래서 그 역할만 크게 잡는데,
# 그것은 완충이 아니라 상시 통로를 내주는 것이고 오래 둘 상태가 아니다.
# 스왑은 부팅 디스크에 둔다 — 데이터 디스크는 떼어낼 수 있어야 한다.
# ---------------------------------------------------------------------------
if [ ! -f "$SWAPFILE" ]; then
  size="${SWAP_GB:-2}"
  log "creating ${size}G swapfile"
  fallocate -l "${size}G" "$SWAPFILE" || dd if=/dev/zero of="$SWAPFILE" bs=1M count=$((size * 1024))
  chmod 600 "$SWAPFILE"
  mkswap "$SWAPFILE"
fi
swapon --show | grep -q "$SWAPFILE" || swapon "$SWAPFILE"
grep -q "$SWAPFILE" /etc/fstab || echo "$SWAPFILE none swap sw 0 0" >>/etc/fstab

# 램이 남아 있는데도 미리 밀어내지 않게 한다. 스왑은 평소에 쓰라고 둔 것이 아니라 순간을 받으라고 둔 것이다.
sysctl -w vm.swappiness=10 >/dev/null
grep -q 'vm.swappiness' /etc/sysctl.conf || echo 'vm.swappiness=10' >>/etc/sysctl.conf

# ---------------------------------------------------------------------------
# 3. docker
#
# 배포 산출물이 컨테이너다. 우분투 저장소 것을 쓰는 이유는 이 서버가 도커의 최신 기능을 하나도
# 쓰지 않고, 저장소를 하나 더 물리면 부팅마다 그 저장소가 살아 있어야 하기 때문이다.
# ---------------------------------------------------------------------------
if ! command -v docker >/dev/null; then
  log "installing docker"
  export DEBIAN_FRONTEND=noninteractive
  apt-get update -qq
  apt-get install -y -qq docker.io docker-compose-v2
  systemctl enable --now docker
fi

# ---------------------------------------------------------------------------
# 4. 비밀값
#
# **비밀은 이 기계 어디에도 적혀 있지 않다.** Secret Manager에서 그때 읽고, 읽을 자격은 VM의 서비스
# 계정이다. 메타데이터에 두면 프로젝트를 볼 수 있는 사람 전부가 읽고, 이미지에 구우면 이미지를 받는
# 사람 전부가 읽는다.
#
# gcloud에 기대지 않는다. GCE 우분투 이미지에 gcloud가 늘 있는 것은 아니라서, 없으면 이 단계가
# 조용히 건너뛰어지고 증상은 한참 뒤 "설정이 비어 있다"로 나타난다. 메타데이터 서버에서 받은
# 토큰으로 REST를 직접 부른다 — curl과 python3은 기본 이미지에 있다.
# ---------------------------------------------------------------------------
readonly DOCKERHUB_USERNAME="$(metadata instance/attributes/dockerhub-username)"
readonly PROJECT_ID="$(metadata project/project-id)"
readonly SECRET_DIR=/srv/secrets

access_token() {
  metadata 'instance/service-accounts/default/token' |
    python3 -c 'import json,sys; print(json.load(sys.stdin)["access_token"])'
}

# 시크릿 하나를 내려 표준출력으로 준다. 못 읽으면 빈 값이고, 부르는 쪽이 그것을 판단한다.
read_secret() {
  local name="$1" token payload
  token="$(access_token)" || return 1
  [ -n "$token" ] || return 1
  payload="$(curl -fsS -H "Authorization: Bearer $token" \
    "https://secretmanager.googleapis.com/v1/projects/$PROJECT_ID/secrets/$name/versions/latest:access")" || return 1
  # 본문은 base64로 온다.
  printf '%s' "$payload" |
    python3 -c 'import base64,json,sys; sys.stdout.write(base64.b64decode(json.load(sys.stdin)["payload"]["data"]).decode())'
}

# 받은 값을 파일로 놓는다. **먼저 권한을 세우고 그다음 내용을 쓴다** — 순서를 뒤집으면 그 사이에
# 누구나 읽을 수 있는 순간이 생긴다.
write_secret_file() {
  local name="$1" path="$2"
  local tmp="${path}.tmp"
  install -m 600 /dev/null "$tmp"
  if read_secret "$name" >"$tmp"; then
    mv "$tmp" "$path"
    log "wrote $path from secret $name"
  else
    rm -f "$tmp"
    log "could not read secret $name (non-fatal)"
  fi
}

mkdir -p "$SECRET_DIR"
chmod 700 "$SECRET_DIR"

if [ -n "$DOCKERHUB_USERNAME" ]; then
  # --password-stdin이라 토큰이 프로세스 목록에도 셸 기록에도 남지 않는다.
  if token="$(read_secret dockerhub-token)" && [ -n "$token" ]; then
    printf '%s' "$token" | docker login --username "$DOCKERHUB_USERNAME" --password-stdin ||
      log "docker hub login failed (non-fatal)"
  else
    log "could not read dockerhub-token (non-fatal)"
  fi
  unset token
else
  log "no docker hub username, skipping registry login"
fi

# 역할마다 필요한 것만 받는다. **db가 AI 키를 읽을 이유가 없고, app이 DB의 관리자 비밀번호를 만들
# 이유가 없다.** IAM도 그렇게 나뉘어 있어서, 여기서 잘못 불러도 애초에 못 읽는다.
case "$ROLE" in
app)
  write_secret_file omnime-app-secrets /srv/omnime.env
  write_secret_file omnime-apns-key "$SECRET_DIR/apns.p8"
  # **이 파일만 컨테이너 안 프로세스가 직접 읽는다.** 나머지 시크릿은 Docker 데몬이 root로 읽어
  # 넘기지만(env_file), 개인키는 앱이 경로를 받아 스스로 연다. 컨테이너는 uid 1001로 돌므로 root
  # 소유 0600이면 못 읽는다.
  #
  # **못 읽는 것이 조용히 끝나지 않는다.** ApnsProviderToken은 읽을 수 없는 경로를 "키 내용"으로
  # 보고 그 문자열을 base64로 디코드하려 든다 — 그러면 빈 생성에서 예외가 나고 서버가 아예 뜨지
  # 못한다. /srv/log에 소유자를 맞춰 주는 것과 같은 이유이고, 그쪽보다 실패가 요란하다.
  #
  # **폴더도 같이 넘긴다.** 파일만 1001이고 폴더가 root 0700이면 들어가지 못해 결국 못 읽는다 —
  # 2026-11-21 계정 이관 때 새 VM에서 이렇게 떠 서버가 기동하지 못했다(옛 VM은 손으로 고쳐 둔 상태였다).
  if [ -f "$SECRET_DIR/apns.p8" ]; then
    chown 1001:1001 "$SECRET_DIR" "$SECRET_DIR/apns.p8"
    log "apns.p8 and its folder owner set to the container user"
  fi
  ;;
db)
  # compose가 env_file로 읽는다. POSTGRES_PASSWORD라는 이름이어야 하므로 값만 받아 감싼다.
  if password="$(read_secret omnime-db-password)" && [ -n "$password" ]; then
    install -m 600 /dev/null /srv/db.env.tmp
    printf 'POSTGRES_PASSWORD=%s\n' "$password" >/srv/db.env.tmp
    mv /srv/db.env.tmp /srv/db.env
    log "wrote /srv/db.env"
  else
    log "could not read omnime-db-password (non-fatal)"
  fi
  unset password
  write_secret_file omnime-backup-r2 /srv/backup.env
  ;;
esac

# ---------------------------------------------------------------------------
# 5. ops agent
#
# 자체 Prometheus를 세우지 않는다. 이 램에서 가장 비싼 손님이다.
#
# **기본 설정은 무료 티어를 넘는다.** 1분마다, 프로세스마다 지표를 보내 VM 4대에서 Cloud Monitoring이
# 30일 ₩76,698로 Compute Engine보다 비쌌다(2026-10). 프로세스 지표를 빼고 10분 간격으로 줄인다 —
# 메모리·스왑·디스크는 남긴다. 앱 서버가 스왑 때문에 멈춘 것을 이 지표로 찾았다.
# ---------------------------------------------------------------------------
if ! systemctl is-active --quiet google-cloud-ops-agent; then
  log "installing ops agent"
  curl -sSO https://dl.google.com/cloudagents/add-google-cloud-ops-agent-repo.sh
  bash add-google-cloud-ops-agent-repo.sh --also-install || log "ops agent install failed (non-fatal)"
  rm -f add-google-cloud-ops-agent-repo.sh
fi

ops_config=/etc/google-cloud-ops-agent/config.yaml
ops_wanted="$(cat <<'YAML'
metrics:
  receivers:
    hostmetrics:
      type: hostmetrics
      collection_interval: 600s
  processors:
    metrics_filter:
      type: exclude_metrics
      metrics_pattern:
      - agent.googleapis.com/processes/*
  service:
    pipelines:
      default_pipeline:
        receivers: [hostmetrics]
        processors: [metrics_filter]
YAML
)"
if [ -d "$(dirname "$ops_config")" ] && [ "$(cat "$ops_config" 2>/dev/null)" != "$ops_wanted" ]; then
  printf '%s\n' "$ops_wanted" >"$ops_config"
  systemctl restart google-cloud-ops-agent || log "ops agent restart failed (non-fatal)"
  log "wrote ops agent config"
fi

# ---------------------------------------------------------------------------
# 6. 역할별 자리
#
# TODO: 각 역할의 컨테이너를 띄우는 일은 배포 경로가 한다. 여기서는 그 경로가 쓸 디렉터리만 만든다.
#       nginx  → 인증서를 $DATA_MOUNT/letsencrypt에 두고 갱신 타이머를 세운다. 운영자 터널을 세운다
#       app    → $DATA_MOUNT/log (컨테이너의 /var/log/omnime), $DATA_MOUNT/models (임베딩 모델)
#       db     → $DATA_MOUNT/postgres
#       redis  → $DATA_MOUNT/redis (AOF)
# ---------------------------------------------------------------------------
case "$ROLE" in
app)
  # **소유자를 맞춰 주는 것이 요점이다.** 컨테이너는 uid 1001로 돌고, 바인드 마운트 원본이 없으면
  # Docker가 root:root 0755로 만든다. 그러면 앱은 로그 파일을 만들지 못한 채 그냥 뜨고 — logback은
  # stderr에 한 줄 뱉을 뿐이다 — 로그가 필요해진 날에야 없다는 것을 안다.
  mkdir -p "$DATA_MOUNT/log"
  chown 1001:1001 "$DATA_MOUNT/log"
  # **임베딩 모델도 데이터 디스크에 둔다.** 컨테이너 쓰기 레이어에 받으면 배포마다 recreate되며
  # 사라져 135MB를 매번 다시 받는다. 소유자를 맞추는 이유는 로그와 같다 — 앱이 여기에 파일을
  # 쓰기 때문이다.
  mkdir -p "$DATA_MOUNT/models"
  chown 1001:1001 "$DATA_MOUNT/models"
  ;;
nginx)
  mkdir -p "$DATA_MOUNT/letsencrypt" "$DATA_MOUNT/nginx/acme"
  # 인증서 갱신 타이머. db의 백업 타이머와 같은 이유로 부팅마다 다시 세운다 — 유닛 파일이 배포로
  # 바뀌었을 수 있고, daemon-reload 없이는 옛 내용이 그대로 돈다.
  #
  # **이것이 없으면 90일 뒤 조용히 만료된다.** 첫 발급은 사람이 하지만 갱신까지 사람에게 맡기면
  # 언젠가 잊는다.
  if [ -f /srv/deploy/nginx/omnime-certbot.timer ]; then
    install -m 644 /srv/deploy/nginx/omnime-certbot.service /etc/systemd/system/
    install -m 644 /srv/deploy/nginx/omnime-certbot.timer /etc/systemd/system/
    systemctl daemon-reload
    systemctl enable --now omnime-certbot.timer
    log "certbot timer enabled"
  else
    log "no certbot unit yet, skipping timer"
  fi
  # 운영자 터널(WireGuard). /admin은 이 터널로 온 기기만 연다(deploy/nginx/wireguard/wireguard.sh).
  # 커널에는 이미 들어 있어 도구만 깐다. 유닛은 인증서 타이머처럼 배포가 올린 파일로 세운다 — 첫
  # 부팅에는 아직 없다. 열쇠와 기기 목록은 데이터 디스크(/srv/wireguard)에 있어 VM을 갈아 끼워도 남는다.
  if ! command -v wg >/dev/null; then
    log "installing wireguard-tools"
    export DEBIAN_FRONTEND=noninteractive
    apt-get update -qq
    apt-get install -y -qq wireguard-tools
  fi
  if [ -f /srv/deploy/nginx/wireguard/omnime-wireguard.service ]; then
    install -m 644 /srv/deploy/nginx/wireguard/omnime-wireguard.service /etc/systemd/system/
    systemctl daemon-reload
    systemctl enable omnime-wireguard.service
    systemctl reload-or-restart omnime-wireguard.service || log "wireguard failed to start (non-fatal)"
    log "wireguard tunnel up"
  else
    log "no wireguard unit yet, skipping tunnel"
  fi
  ;;
db)
  mkdir -p "$DATA_MOUNT/postgres"
  # 백업 타이머. 배포가 유닛 파일을 올려 두었을 때만 세운다 — 첫 부팅에는 아직 없다.
  #
  # **부팅마다 다시 세운다.** 유닛 파일이 배포로 바뀌었을 수 있고, daemon-reload 없이는 옛 내용이
  # 그대로 돈다. enable은 이미 켜져 있어도 오류가 아니다.
  if [ -f /srv/deploy/db/omnime-backup.timer ]; then
    install -m 644 /srv/deploy/db/omnime-backup.service /etc/systemd/system/
    install -m 644 /srv/deploy/db/omnime-backup.timer /etc/systemd/system/
    systemctl daemon-reload
    systemctl enable --now omnime-backup.timer
    log "backup timer enabled"
  else
    log "no backup unit yet, skipping timer"
  fi
  ;;
redis) mkdir -p "$DATA_MOUNT/redis" ;;
esac

log "done"
