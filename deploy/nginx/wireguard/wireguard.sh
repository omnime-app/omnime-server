#!/usr/bin/env bash
# nginx VM에서 돈다. **운영자 기기만 /admin에 닿게 하는 WireGuard 터널(wg0)을 세우고 기기를 등록한다.**
#
#   sudo bash wireguard.sh up                          부팅·배포 때. omnime-wireguard.service가 부른다
#   sudo bash wireguard.sh add <이름> <기기 공개 열쇠>   기기 하나 등록. 기기 앱에 넣을 값을 찍는다
#   sudo bash wireguard.sh remove <이름>                기기 빼기. 잃어버린 기기는 바로 뺀다
#   sudo bash wireguard.sh list                         등록된 기기와 마지막 접속
#
# nginx는 터널 대역(10.8.0.0/24)에서 온 요청만 /admin으로 들인다(templates/default.conf.template의
# `$operator_device`). 그 밖은 404다.
#
# **기기의 비밀 열쇠는 기기 밖으로 나오지 않는다.** 기기의 WireGuard 앱이 열쇠 쌍을 만들고, 여기에는
# 공개 열쇠만 받는다. 서버 쪽 비밀 열쇠도 이 기계 밖으로 나가지 않는다.
set -euo pipefail

# **열쇠와 기기 목록은 데이터 디스크에 둔다.** 인증서를 거기 두는 것과 같은 이유다 — VM을 갈아 끼울
# 때마다 서버 열쇠가 바뀌면 모든 기기를 다시 등록해야 한다.
readonly STATE=/srv/wireguard
readonly PEERS="$STATE/peers"
# wg-quick이 읽는 자리. **부팅 디스크라 매번 STATE에서 다시 만든다** — 여기만 고치면 다음 부팅에 사라진다.
readonly CONF=/etc/wireguard/wg0.conf

# 256칸. 서버가 .1, 기기는 .2~.254다(.0과 .255는 쓰지 않는다).
readonly PREFIX=10.8.0
readonly PORT=51820

readonly METADATA='http://metadata.google.internal/computeMetadata/v1'

log() { echo "[wireguard] $*"; }

# 이 VM의 공개 주소. VM 안에는 이 주소가 없다 — 구글이 바깥에서 내부 주소로 바꿔 넘겨 준다.
edge_ip() {
  curl -fsS -H 'Metadata-Flavor: Google' \
    "$METADATA/instance/network-interfaces/0/access-configs/0/external-ip"
}

ensure_key() {
  install -d -m 700 "$STATE" "$PEERS"
  if [ ! -s "$STATE/server.key" ]; then
    # 처음 한 번만 만든다. **덮어쓰면 등록된 기기가 전부 끊긴다.**
    (umask 077 && wg genkey >"$STATE/server.key.tmp")
    mv "$STATE/server.key.tmp" "$STATE/server.key"
    log "generated the server key"
  fi
}

render() {
  install -d -m 700 /etc/wireguard
  # **먼저 권한을 세우고 그다음 쓴다.** 비밀 열쇠가 들어가는 파일이다.
  install -m 600 /dev/null "$CONF.tmp"
  {
    printf '[Interface]\nAddress = %s.1/24\nListenPort = %s\nPrivateKey = %s\n' \
      "$PREFIX" "$PORT" "$(cat "$STATE/server.key")"
    for peer in "$PEERS"/*.conf; do
      [ -e "$peer" ] || continue
      printf '\n'
      cat "$peer"
    done
  } >"$CONF.tmp"
  mv "$CONF.tmp" "$CONF"
}

# **공개 주소를 이 VM에 붙인다.** 기기는 omnime.p-e.kr(공개 주소)로 요청을 보내고, 그 요청이 터널을 타고
# 오면 목적지가 공개 주소인 채로 wg0에 내린다. VM이 그 주소를 자기 것으로 모르면 docker가 nginx로
# 넘기지 않고 밖으로 내보내 버린다. lo에 붙여 두면 자기 주소가 되어 docker의 포트 전달을 그대로 타고,
# nginx가 보는 보낸 쪽 주소가 터널 주소(10.8.0.x)로 남는다 — 그것이 허용 목록이 보는 값이다.
attach_edge_ip() {
  local ip
  ip="$(edge_ip)"
  [ -n "$ip" ] || {
    log "could not read the external address"
    return 1
  }
  ip -4 addr show dev lo | grep -qF " $ip/32" || ip addr add "$ip/32" dev lo
}

detach_edge_ip() {
  local ip
  ip="$(edge_ip)" || return 0
  ip addr del "$ip/32" dev lo 2>/dev/null || true
}

up() {
  ensure_key
  render
  attach_edge_ip
  if ip link show wg0 >/dev/null 2>&1; then
    # 이미 떠 있으면 기기 목록만 맞춘다. 내렸다 올리면 붙어 있던 기기가 잠깐 끊긴다.
    wg syncconf wg0 <(wg-quick strip wg0)
  else
    wg-quick up wg0
  fi
  log "wg0 is up with $(find "$PEERS" -name '*.conf' | wc -l) device(s)"
}

down() {
  wg-quick down wg0 2>/dev/null || true
  detach_edge_ip
}

add() {
  local name="${1:?usage: wireguard.sh add <이름> <기기 공개 열쇠>}"
  local key="${2:?usage: wireguard.sh add <이름> <기기 공개 열쇠>}"

  # 이름은 파일 이름이 된다.
  [[ "$name" =~ ^[a-z0-9][a-z0-9-]{0,31}$ ]] || {
    echo "name must be lowercase letters, digits and dashes: $name" >&2
    exit 1
  }
  # 공개 열쇠는 32바이트의 base64, 44자다. 비밀 열쇠를 잘못 붙여 넣어도 모양이 같으니, 기기 앱의
  # "공개 키" 칸에서 복사했는지는 사람이 본다.
  [[ "$key" =~ ^[A-Za-z0-9+/]{43}=$ ]] || {
    echo "not a WireGuard public key: $key" >&2
    exit 1
  }

  ensure_key
  [ ! -e "$PEERS/$name.conf" ] || {
    echo "already registered: $name" >&2
    exit 1
  }
  if grep -rqxF "PublicKey = $key" "$PEERS"; then
    echo "this key is already registered under another name" >&2
    exit 1
  fi

  # 빈 자리 중 가장 앞. 뺀 기기의 자리는 다음 기기가 쓴다.
  local n host=""
  for n in $(seq 2 254); do
    if ! grep -rqxF "AllowedIPs = $PREFIX.$n/32" "$PEERS"; then
      host="$PREFIX.$n"
      break
    fi
  done
  [ -n "$host" ] || {
    echo "no free address left in $PREFIX.0/24" >&2
    exit 1
  }

  (umask 077 && printf '# %s\n[Peer]\nPublicKey = %s\nAllowedIPs = %s/32\n' "$name" "$key" "$host" \
    >"$PEERS/$name.conf")
  up

  local ip
  ip="$(edge_ip)"
  # **AllowedIPs가 공개 주소 하나뿐이다.** 기기에서 터널을 타는 것은 우리 서버로 가는 통신뿐이고,
  # 나머지 인터넷은 평소대로 나간다. 그래서 켜 둔 채로 지내도 된다.
  cat <<EOF

기기 WireGuard 앱의 "빈 터널 추가"에 넣을 값 ($name):

[Interface]
PrivateKey = (앱이 만든 그대로 둔다)
Address = $host/32

[Peer]
PublicKey = $(wg pubkey <"$STATE/server.key")
Endpoint = $ip:$PORT
AllowedIPs = $ip/32
EOF
}

remove() {
  local name="${1:?usage: wireguard.sh remove <이름>}"
  [ -e "$PEERS/$name.conf" ] || {
    echo "not registered: $name" >&2
    exit 1
  }
  rm -f "$PEERS/$name.conf"
  up
  log "removed $name"
}

list() {
  local peer
  for peer in "$PEERS"/*.conf; do
    [ -e "$peer" ] || continue
    printf '%-20s %s\n' "$(basename "$peer" .conf)" "$(sed -n 's/^AllowedIPs = //p' "$peer")"
  done
  wg show wg0 latest-handshakes 2>/dev/null || true
}

cmd="${1:-}"
shift || true
case "$cmd" in
up | down | add | remove | list) "$cmd" "$@" ;;
*)
  echo "usage: wireguard.sh up|down|add <이름> <공개 열쇠>|remove <이름>|list" >&2
  exit 1
  ;;
esac
