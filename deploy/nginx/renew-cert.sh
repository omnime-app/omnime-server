#!/usr/bin/env bash
# TLS 인증서 갱신. nginx VM의 systemd 타이머가 하루 두 번 부른다.
#
# **Let's Encrypt 인증서는 90일이다.** 갱신을 사람이 기억해야 하는 일로 두면 언젠가 잊고, 그 사실은
# 주말 새벽에 사이트가 죽는 것으로 알게 된다. certbot은 만료 30일 전부터만 실제로 갱신하므로 자주
# 불러도 낭비가 없다 — 아직 이르면 아무 일도 하지 않고 0으로 끝난다.
set -euo pipefail

readonly COMPOSE_DIR=/srv/deploy/nginx
readonly LETSENCRYPT=/srv/letsencrypt
readonly ACME=/srv/nginx/acme
readonly IMAGE=certbot/certbot:latest

log() { echo "[renew] $*"; }

# **방식을 그때그때 고른다.** 첫 발급은 nginx가 뜨기 전이라 standalone으로 받았는데, 그 방식이
# certbot 설정에 기록되어 갱신 때도 80번을 직접 잡으려 든다. nginx가 도는 상태에서 그러면 포트가
# 겹쳐 갱신이 실패하고, 실패는 만료되는 날에야 드러난다.
#
# nginx가 살아 있으면 webroot로 간다 — 멈추지 않고 갱신된다. 아직 배포 전이거나 죽어 있으면
# standalone으로 떨어진다. 둘 중 무엇이 맞는지는 지금 상태가 정하지, 발급하던 날의 상태가 정하지 않는다.
if docker compose --project-directory "$COMPOSE_DIR" ps --status running 2>/dev/null | grep -q nginx; then
  log "nginx is up, renewing through webroot"
  mkdir -p "$ACME"
  docker run --rm \
    -v "$LETSENCRYPT:/etc/letsencrypt" \
    -v "$ACME:/var/www/certbot" \
    "$IMAGE" renew --webroot -w /var/www/certbot --no-random-sleep-on-renew
else
  log "nginx is down, renewing standalone"
  docker run --rm -p 80:80 \
    -v "$LETSENCRYPT:/etc/letsencrypt" \
    "$IMAGE" renew --standalone --no-random-sleep-on-renew
fi

# **갱신했어도 nginx는 옛 인증서를 든 채로 돈다.** 파일을 기동할 때 한 번 읽기 때문이다. reload는
# 연결을 끊지 않는다 — 새 워커가 새 인증서로 뜨고 옛 워커는 하던 요청을 마치고 물러난다.
#
# 갱신할 것이 없었을 때도 부른다. 그 경우 reload는 아무것도 바꾸지 않고, 조건을 따지려면 certbot의
# 출력을 파싱해야 하는데 그것이 더 깨지기 쉽다.
if docker compose --project-directory "$COMPOSE_DIR" ps --status running 2>/dev/null | grep -q nginx; then
  docker compose --project-directory "$COMPOSE_DIR" exec -T nginx nginx -s reload && log "nginx reloaded"
fi

log "done"
