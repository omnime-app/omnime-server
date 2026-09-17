#!/bin/sh
# secret/.env*의 실제 값이 저장소 파일에 들어갔는지 검사한다. 규칙은 .agent/README.md에 있다.
#
# 사용법:
#   scripts/check-secrets.sh                         # 저장소의 secret/ 기준
#   SECRET_DIR=/path/to/secret scripts/check-secrets.sh  # 워크트리처럼 secret/이 없는 자리에서
#
# 통과하면 0, 값이 발견되면 1. **값은 어떤 경우에도 출력하지 않는다** — 파일 이름과 키 이름만 적는다.
# 검사 자체가 값을 흘리면 막으려던 사고를 스스로 만든다.
#
# 추적 중인 파일과 gitignore에 걸리지 않은 새 파일만 본다. 8자 미만 값(포트, true 같은 것)은
# 비밀이 아니고 오탐만 늘리므로 건너뛴다. secret/이 없으면(CI) 검사할 값이 없어 통과한다.

set -u

root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$root" || exit 1
secret_dir=${SECRET_DIR:-$root/secret}

if [ ! -d "$secret_dir" ]; then
    echo "OK: $secret_dir 가 없어 검사할 값이 없다"
    exit 0
fi

pattern=$(mktemp)
chmod 600 "$pattern"
trap 'rm -f "$pattern"' EXIT INT TERM

violations=0
for env in "$secret_dir"/.env*; do
    [ -f "$env" ] || continue
    while IFS= read -r line || [ -n "$line" ]; do
        case "$line" in '' | '#'*) continue ;; esac
        line=${line#export }
        case "$line" in *=*) ;; *) continue ;; esac
        key=${line%%=*}
        value=${line#*=}
        value=${value#\"}
        value=${value%\"}
        value=${value#\'}
        value=${value%\'}
        [ ${#value} -ge 8 ] || continue
        # 호스트·포트·버킷 이름 같은 설정은 저장소에 원래 적혀 있다. 이름이 비밀인 키와 계정이 박힌 URL만 본다.
        case "$key" in
            *SECRET* | *PASSWORD* | *PASSWD* | *TOKEN* | *KEY* | *PRIVATE* | *CREDENTIAL*) ;;
            *) case "$value" in *://*:*@*) ;; *) continue ;; esac ;;
        esac
        printf '%s\n' "$value" >"$pattern"
        found=$(git grep --untracked -l -F -f "$pattern" -- . ':!secret' 2>/dev/null)
        if [ -n "$found" ]; then
            printf '%s\n' "$found" | while IFS= read -r file; do
                echo "$(basename "$env")의 $key 실제 값이 들어 있다: $file"
            done
            violations=1
        fi
    done <"$env"
done

if [ "$violations" -ne 0 ]; then
    echo "값을 지우고 환경변수 참조로 바꿀 것. 이미 커밋·푸시됐다면 그 값은 교체(rotate)한다." >&2
    exit 1
fi
echo "OK: secret 값이 저장소 파일에 없다"
