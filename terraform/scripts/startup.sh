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
# 4. 이미지 저장소 인증 (Docker Hub private)
#
# **토큰은 이 기계 어디에도 적혀 있지 않다.** Secret Manager에서 그때 읽고, 읽을 자격은 VM의 서비스
# 계정이다. 메타데이터에 두면 프로젝트를 볼 수 있는 사람 전부가 읽고, 이미지에 굽면 이미지를 받는
# 사람 전부가 읽는다.
#
# gcloud에 기대지 않는다. GCE 우분투 이미지에 gcloud가 늘 있는 것은 아니라서, 없으면 이 단계가
# 조용히 건너뛰어지고 증상은 한참 뒤 "이미지를 못 받는다"로 나타난다. 메타데이터 서버에서 받은
# 토큰으로 REST를 직접 부른다 — curl과 python3은 기본 이미지에 있다.
# ---------------------------------------------------------------------------
readonly DOCKERHUB_USERNAME="$(metadata instance/attributes/dockerhub-username)"
readonly PROJECT_ID="$(metadata project/project-id)"
readonly DOCKERHUB_SECRET=dockerhub-token

docker_login() {
  local access_token secret_url payload token
  access_token="$(metadata 'instance/service-accounts/default/token' |
    python3 -c 'import json,sys; print(json.load(sys.stdin)["access_token"])')"
  [ -n "$access_token" ] || return 1

  secret_url="https://secretmanager.googleapis.com/v1/projects/$PROJECT_ID/secrets/$DOCKERHUB_SECRET/versions/latest:access"
  payload="$(curl -fsS -H "Authorization: Bearer $access_token" "$secret_url")" || return 1
  # 시크릿 본문은 base64로 온다.
  token="$(printf '%s' "$payload" |
    python3 -c 'import base64,json,sys; print(base64.b64decode(json.load(sys.stdin)["payload"]["data"]).decode())')"
  [ -n "$token" ] || return 1

  # --password-stdin이라 토큰이 프로세스 목록에도 셸 기록에도 남지 않는다.
  printf '%s' "$token" | docker login --username "$DOCKERHUB_USERNAME" --password-stdin
}

if [ -n "$DOCKERHUB_USERNAME" ]; then
  # 로그인에 실패해도 기계는 세운다. 여기서 멈추면 SSH로 들어가 원인을 볼 기회조차 없다.
  docker_login || log "docker hub login failed (non-fatal)"
else
  log "no docker hub username, skipping registry login"
fi

# ---------------------------------------------------------------------------
# 5. ops agent
#
# 자체 Prometheus를 세우지 않는다. 이 램에서 가장 비싼 손님이고, Cloud Monitoring 무료 티어가
# 이 규모에는 충분하다.
# ---------------------------------------------------------------------------
if ! systemctl is-active --quiet google-cloud-ops-agent; then
  log "installing ops agent"
  curl -sSO https://dl.google.com/cloudagents/add-google-cloud-ops-agent-repo.sh
  bash add-google-cloud-ops-agent-repo.sh --also-install || log "ops agent install failed (non-fatal)"
  rm -f add-google-cloud-ops-agent-repo.sh
fi

# ---------------------------------------------------------------------------
# 6. 역할별 자리
#
# TODO: 각 역할의 컨테이너를 띄우는 일은 배포 경로가 한다. 여기서는 그 경로가 쓸 디렉터리만 만든다.
#       nginx  → 인증서와 설정을 $DATA_MOUNT에 두고 certbot으로 발급 (도메인이 생긴 뒤)
#       db     → $DATA_MOUNT/postgres
#       redis  → $DATA_MOUNT/redis (AOF)
# ---------------------------------------------------------------------------
case "$ROLE" in
nginx) mkdir -p "$DATA_MOUNT/letsencrypt" "$DATA_MOUNT/nginx" ;;
db) mkdir -p "$DATA_MOUNT/postgres" ;;
redis) mkdir -p "$DATA_MOUNT/redis" ;;
esac

log "done"
