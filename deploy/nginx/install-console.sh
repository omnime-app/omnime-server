#!/bin/sh
# nginx VM에서 돈다. **관리 콘솔 번들을 이미지에서 꺼내 릴리스 디렉터리에 놓고 current를 갈아 끼운다.**
#
#   sh install-console.sh <계정>/omnime-console:sha-<커밋 12자>
#
# 콘솔은 omnime-admin 저장소가 자기 CI에서 굽는다. 여기서 빌드하지 않는 이유가 둘이다.
# (1) **어느 커밋이 올라갔는지 말할 수 있어야 한다.** 배포할 때 빌드하면 그 순간의 소스가 무엇이었는지
#     남지 않는다. 이미지 태그가 sha-<커밋>이라 릴리스 디렉터리 이름만 보면 답이 나온다.
# (2) **콘솔과 API는 따로 판올림된다.** 각자 자기 불변 태그로 고정되고, 배포는 둘을 각각 고른다.
#
# omnime-admin 저장소의 CI는 레지스트리까지만 간다 — VM에 붙는 자격은 이 저장소의 배포 워크플로
# 하나만 갖는다. 자동 배포를 콘솔 쪽에 붙이지 않은 것이 그 저장소의 결정이고(.agent/deploy.md),
# 레지스트리에 올리는 것은 배포가 아니다.
set -eu

image="${1:?usage: install-console.sh <console image>}"

readonly ROOT=/srv/omnime-admin
# 릴리스 이름은 태그 그대로다. `ls releases`가 곧 "무엇이 올라와 있나"의 답이 된다.
#
# **`sha-` 태그만 받는다.** `:main` 같은 움직이는 태그로 올리면 인스턴스마다 당겨 오는 시점이 달라
# 서로 다른 번들이 뜨고, 릴리스 디렉터리 이름이 `main`이 되어 어느 커밋인지 물어볼 데가 없어진다.
# 한 대뿐인 지금은 드러나지 않지만, 그때 원인을 찾기 가장 어려운 종류의 버그가 된다.
release="${image##*:}"
case "$release" in
sha-?*) ;;
*)
    echo "console image must carry an immutable sha-<commit> tag, got: $image" >&2
    exit 1
    ;;
esac

mkdir -p "$ROOT/releases"

docker pull "$image"

# **컨테이너를 띄우지 않는다.** 이미지에는 정적 파일뿐이고 실행할 것이 없다 — `create`는 파일을
# 꺼내려고 컨테이너 껍데기만 만드는 것이라 아무것도 돌지 않는다.
cid="$(docker create "$image")"
trap 'docker rm -f "$cid" >/dev/null 2>&1 || true' EXIT

# **임시 이름으로 받아서 마지막에 옮긴다.** 받는 도중에 심링크를 돌리면 반쯤 풀린 디렉터리를
# nginx가 사람에게 준다.
rm -rf "$ROOT/releases/$release.tmp" "$ROOT/releases/$release"
docker cp "$cid:/console" "$ROOT/releases/$release.tmp"
mv "$ROOT/releases/$release.tmp" "$ROOT/releases/$release"

# nginx 컨테이너가 읽는다. 기본 umask가 좁게 잡힌 기계에서도 읽히도록 못 박는다.
chmod -R a+rX "$ROOT/releases/$release"

# **심링크 교체는 rename이라 원자적이다.** `ln -sfn`을 current에 바로 걸면 잠깐 지웠다 만드는
# 구간이 생기고, 그 사이 요청은 404를 받는다. 되돌리는 것도 이 두 줄이다.
ln -sfn "releases/$release" "$ROOT/current.new"
mv -T "$ROOT/current.new" "$ROOT/current"

# 되돌릴 자리 다섯 벌은 남기고 디스크는 지킨다. 데이터 디스크가 10GB뿐이라 무한정 쌓을 수 없다.
#
# **"방금 올린 것이 가장 새것"에 기대지 않는다.** mtime은 여기서 믿을 것이 못 된다 — `docker cp`가
# 이미지 층의 시각을 그대로 들고 오고 `mv`는 그것을 보존하며, 같은 초에 두 벌이 들어오면 순서가
# 아예 없다. 실제로 그 상태에서 `ls -t`가 방금 올린 것을 맨 뒤로 보내 **current가 가리키는 릴리스를
# 지웠다.** 증상은 배포 직후가 아니라 여섯 번째 배포에서 콘솔이 통째로 404가 되는 것이다.
#
# 그래서 둘을 함께 한다: 방금 것의 시각을 지금으로 올리고, **current가 가리키는 것은 목록에서 뺀다.**
touch "$ROOT/releases/$release"
live="$(basename "$(readlink "$ROOT/current")")"
(
    cd "$ROOT/releases"
    ls -1t | grep -vxF "$live" | tail -n +5 | while read -r old; do rm -rf -- "$old"; done
)

echo "console release $release is live ($(readlink "$ROOT/current"))"
