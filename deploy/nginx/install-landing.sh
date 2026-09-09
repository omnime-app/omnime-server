#!/bin/sh
# nginx VM에서 돈다. **랜딩 번들을 릴리스 디렉터리에 놓고 current를 갈아 끼운다.**
#
#   sh install-landing.sh <번들 tar.gz> <릴리스 이름>
#
# 번들은 omnime-landing 저장소가 자기 배포에서 올려 둔다. `install-console.sh`와 같은 이유로
# **푸는 규칙은 VM 위의 이 파일 하나에만 있다** — 올리는 쪽에서 흉내내면 두 곳이 서로 다르게 늙고,
# 되돌릴 때 어느 쪽 규칙이 맞는지 물어볼 데가 없어진다.
#
# 콘솔과 다른 점은 실어 오는 방법뿐이다. 콘솔은 이미지라 VM이 당겨 오고, 랜딩은 정적 파일 몇 개라
# 굽지 않고 tar로 올린다 — **번들러도 레지스트리도 없는 것이 이 사이트의 전부다.**
set -eu

bundle="${1:?usage: install-landing.sh <bundle.tar.gz> <release>}"
release="${2:?usage: install-landing.sh <bundle.tar.gz> <release>}"

readonly ROOT=/srv/omnime-landing

# 릴리스 이름은 커밋이다. `ls releases`가 곧 "무엇이 올라와 있나"의 답이 된다. 손으로 올린 것만
# `dirty-<시각>`이고, 그 이름이 곧 "이 릴리스는 저장소에 없다"는 표시다.
case "$release" in
sha-?* | dirty-?*) ;;
*)
    echo "release must be sha-<commit> or dirty-<timestamp>, got: $release" >&2
    exit 1
    ;;
esac

[ -f "$bundle" ] || {
    echo "bundle not found: $bundle" >&2
    exit 1
}

mkdir -p "$ROOT/releases"

# **임시 이름으로 풀고 마지막에 옮긴다.** 푸는 도중에 심링크를 돌리면 반쯤 풀린 디렉터리를 nginx가
# 사람에게 준다.
rm -rf "$ROOT/releases/$release.tmp" "$ROOT/releases/$release"
mkdir -p "$ROOT/releases/$release.tmp"
tar xzf "$bundle" -C "$ROOT/releases/$release.tmp"
mv "$ROOT/releases/$release.tmp" "$ROOT/releases/$release"

# nginx 컨테이너가 읽는다. 기본 umask가 좁게 잡힌 기계에서도 읽히도록 못 박는다.
chmod -R a+rX "$ROOT/releases/$release"

# **심링크 교체는 rename이라 원자적이다.** `ln -sfn`을 current에 바로 걸면 잠깐 지웠다 만드는
# 구간이 생기고, 그 사이 요청은 404를 받는다. 되돌리는 것도 이 두 줄이다.
ln -sfn "releases/$release" "$ROOT/current.new"
mv -T "$ROOT/current.new" "$ROOT/current"

# 되돌릴 자리를 남기고 디스크는 지킨다. **current이 가리키는 것 말고 다섯 벌**이라 디렉터리는
# 늘 여섯 개다(install-console.sh는 네 벌 + 지금 것이다 — 그쪽 주석의 "다섯 벌"은 지금 것을
# 세는 쪽이다).
#
# **"방금 올린 것이 가장 새것"에 기대지 않는다.** tar가 담아 온 시각이 그대로 남아 mtime 정렬이
# 방금 올린 것을 맨 뒤로 보낼 수 있고, 그러면 지금 도는 릴리스를 지운다 — 콘솔에서 실제로 겪은
# 방식이다(`install-console.sh`). 그래서 방금 것의 시각을 지금으로 올리고, **current가 가리키는
# 것은 목록에서 뺀다.**
touch "$ROOT/releases/$release"
live="$(basename "$(readlink "$ROOT/current")")"
(
    cd "$ROOT/releases"
    ls -1t | grep -vxF "$live" | tail -n +6 | while read -r old; do rm -rf -- "$old"; done
)

rm -f "$bundle"

echo "landing release $release is live ($(readlink "$ROOT/current"))"
