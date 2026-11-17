#!/usr/bin/env bash
# 서버를 옮기는 동안만 쓰는 WireGuard 터널(wg1). **옛 nginx와 새 db·redis를 한 터널 망에 묶어 복제가 흐르게 한다**
# (옛 nginx가 data-relay.sh로 옛 db·redis에 넘긴다).
# 절차 전체는 deploy/MIGRATION.md에 있다.
#
#   새 nginx (중계):  sudo bash tunnel.sh hub up
#                     sudo bash tunnel.sh hub add <이름> <터널 주소> <손님 공개 열쇠>
#                     sudo bash tunnel.sh hub remove <이름> | hub list | hub down
#   손님(옛 nginx·새 db·새 redis): sudo bash tunnel.sh guest key                       공개 열쇠를 만든다(처음 한 번)
#                     sudo bash tunnel.sh guest up <터널 주소> <중계 공개 IP> <중계 공개 열쇠>
#                     sudo bash tunnel.sh guest down
#
# **왜 중계가 필요한가.** 새 db·redis는 바깥 주소가 없어 옛 쪽이 직접 부를 수 없다. 바깥 주소가 있는 새 nginx를
# 가운데 두고 모두 그리로 **밖에서 안으로** 붙는다. 옛 db·redis 기계에는 아무것도 깔지 않는다 — 옛 nginx가 손님이
# 되어 data-relay.sh로 넘긴다. 클라우드가 달라도(GCP 밖으로 옮겨도) 같은 절차다.
#
# **운영자 터널(wg0, deploy/nginx/wireguard)과 섞지 않는다.** wg0 대역(10.8.0.0/24)은 nginx가 /admin을 여는
# "운영자 기기"다. 새 db를 거기 넣으면 db 기계가 관리자 화면에 닿는다. 그래서 같은 WireGuard 도구로 인터페이스·
# 대역·포트를 따로 둔다(옛 nginx에는 wg0과 wg1이 함께 뜬다).
set -euo pipefail

readonly IFACE=wg1
readonly PREFIX=10.9.0
readonly PORT=51821
# 열쇠는 데이터 디스크에 둔다 — 이관 도중 VM을 다시 띄워도 손님 등록을 다시 하지 않게.
readonly STATE=/srv/migration-tunnel
readonly PEERS="$STATE/peers"
readonly CONF=/etc/wireguard/$IFACE.conf

log() { echo "[tunnel] $*"; }

ensure_tools() {
  command -v wg >/dev/null 2>&1 && return 0
  log "installing wireguard-tools"
  apt-get update -qq
  apt-get install -y -qq wireguard-tools
}

ensure_key() {
  ensure_tools
  install -d -m 700 "$STATE" "$PEERS"
  if [ ! -s "$STATE/self.key" ]; then
    (umask 077 && wg genkey >"$STATE/self.key.tmp")
    mv "$STATE/self.key.tmp" "$STATE/self.key"
    log "generated a key"
  fi
}

write_conf() {
  install -d -m 700 /etc/wireguard
  install -m 600 /dev/null "$CONF.tmp"
  cat >"$CONF.tmp"
  mv "$CONF.tmp" "$CONF"
}

bring_up() {
  if ip link show "$IFACE" >/dev/null 2>&1; then
    # 떠 있으면 목록만 맞춘다. 내렸다 올리면 복제 연결이 끊겼다 다시 붙는다.
    wg syncconf "$IFACE" <(wg-quick strip "$IFACE")
  else
    wg-quick up "$IFACE"
  fi
}

check_host() {
  [[ "$1" =~ ^${PREFIX//./\\.}\.([0-9]{1,3})$ ]] && [ "${BASH_REMATCH[1]}" -ge 2 ] && [ "${BASH_REMATCH[1]}" -le 254 ] || {
    echo "tunnel address must be $PREFIX.2 ~ $PREFIX.254: $1" >&2
    exit 1
  }
}

check_pubkey() {
  [[ "$1" =~ ^[A-Za-z0-9+/]{43}=$ ]] || {
    echo "not a WireGuard public key: $1" >&2
    exit 1
  }
}

# ---------------------------------------------------------------------------
# 중계 (새 nginx)
# ---------------------------------------------------------------------------
hub_render() {
  {
    printf '[Interface]\nAddress = %s.1/24\nListenPort = %s\nPrivateKey = %s\n' "$PREFIX" "$PORT" "$(cat "$STATE/self.key")"
    # **손님끼리만 이어 준다.** 터널에서 들어와 터널로 나가는 것만 허락하고, 터널에서 이 기계 밖(인터넷·내부망)으로
    # 나가는 길은 열지 않는다. docker가 FORWARD 기본값을 DROP으로 두므로 맨 앞에 끼운다.
    printf 'PostUp = sysctl -q -w net.ipv4.ip_forward=1; iptables -I FORWARD 1 -i %s -o %s -j ACCEPT\n' "$IFACE" "$IFACE"
    printf 'PostDown = iptables -D FORWARD -i %s -o %s -j ACCEPT\n' "$IFACE" "$IFACE"
    for peer in "$PEERS"/*.conf; do
      [ -e "$peer" ] || continue
      printf '\n'
      cat "$peer"
    done
  } | write_conf
}

hub_up() {
  ensure_key
  hub_render
  bring_up
  log "$IFACE hub is up on udp/$PORT with $(find "$PEERS" -name '*.conf' | wc -l | tr -d ' ') guest(s)"
  log "hub public key: $(wg pubkey <"$STATE/self.key")"
}

hub_add() {
  local name="${1:?usage: tunnel.sh hub add <이름> <터널 주소> <공개 열쇠>}"
  local host="${2:?usage: tunnel.sh hub add <이름> <터널 주소> <공개 열쇠>}"
  local key="${3:?usage: tunnel.sh hub add <이름> <터널 주소> <공개 열쇠>}"
  [[ "$name" =~ ^[a-z0-9][a-z0-9-]{0,31}$ ]] || {
    echo "name must be lowercase letters, digits and dashes: $name" >&2
    exit 1
  }
  check_host "$host"
  check_pubkey "$key"
  ensure_key
  [ ! -e "$PEERS/$name.conf" ] || {
    echo "already registered: $name" >&2
    exit 1
  }
  if grep -rqxF "AllowedIPs = $host/32" "$PEERS" 2>/dev/null; then
    echo "address already taken: $host" >&2
    exit 1
  fi
  (umask 077 && printf '# %s\n[Peer]\nPublicKey = %s\nAllowedIPs = %s/32\n' "$name" "$key" "$host" >"$PEERS/$name.conf")
  hub_up
}

hub_remove() {
  local name="${1:?usage: tunnel.sh hub remove <이름>}"
  [ -e "$PEERS/$name.conf" ] || {
    echo "not registered: $name" >&2
    exit 1
  }
  rm -f "$PEERS/$name.conf"
  hub_up
}

hub_list() {
  local peer
  for peer in "$PEERS"/*.conf; do
    [ -e "$peer" ] || continue
    printf '%-16s %s\n' "$(basename "$peer" .conf)" "$(sed -n 's/^AllowedIPs = //p' "$peer")"
  done
  # 손님마다 마지막으로 붙은 시각. 0이면 한 번도 안 붙었다 — 그쪽 방화벽·열쇠·주소를 본다.
  wg show "$IFACE" latest-handshakes 2>/dev/null || true
}

# ---------------------------------------------------------------------------
# 손님 (옛 nginx, 새 db, 새 redis)
# ---------------------------------------------------------------------------
guest_key() {
  ensure_key
  wg pubkey <"$STATE/self.key"
}

guest_up() {
  local host="${1:?usage: tunnel.sh guest up <터널 주소> <중계 공개 IP> <중계 공개 열쇠>}"
  local hub_ip="${2:?usage: tunnel.sh guest up <터널 주소> <중계 공개 IP> <중계 공개 열쇠>}"
  local hub_key="${3:?usage: tunnel.sh guest up <터널 주소> <중계 공개 IP> <중계 공개 열쇠>}"
  check_host "$host"
  check_pubkey "$hub_key"
  ensure_key
  # **AllowedIPs는 터널 대역뿐이다.** 이 기계의 다른 통신(앱·apt·docker pull)은 평소 길로 나간다.
  # PersistentKeepalive는 NAT가 UDP 매핑을 지우지 않게 한다 — 없으면 조용한 동안 복제 연결이 끊긴다.
  printf '[Interface]\nAddress = %s/24\nPrivateKey = %s\n\n[Peer]\nPublicKey = %s\nEndpoint = %s:%s\nAllowedIPs = %s.0/24\nPersistentKeepalive = 25\n' \
    "$host" "$(cat "$STATE/self.key")" "$hub_key" "$hub_ip" "$PORT" "$PREFIX" | write_conf
  bring_up
  log "$IFACE guest is up as $host"
}

down() {
  wg-quick down "$IFACE" 2>/dev/null || true
  log "$IFACE is down (keys stay in $STATE — remove it after the move)"
}

usage() {
  echo "usage: tunnel.sh hub up|add <이름> <주소> <열쇠>|remove <이름>|list|down" >&2
  echo "       tunnel.sh guest key|up <주소> <중계 IP> <중계 열쇠>|down" >&2
  exit 1
}

[ "$(id -u)" -eq 0 ] || {
  echo "run with sudo" >&2
  exit 1
}

role="${1:-}"
cmd="${2:-}"
shift 2 || usage
case "$role:$cmd" in
hub:up) hub_up ;;
hub:add) hub_add "$@" ;;
hub:remove) hub_remove "$@" ;;
hub:list) hub_list ;;
hub:down | guest:down) down ;;
guest:key) guest_key ;;
guest:up) guest_up "$@" ;;
*) usage ;;
esac
