#!/bin/sh
# 마이그레이션 파일의 위치와 이름을 검사한다. 규칙은 .claude/rules/migrations.md에 있다.
#
# 사용법:
#   scripts/check-migrations.sh              # 저장소 전체
#   scripts/check-migrations.sh <file>...    # 지정한 파일만
#
# 통과하면 0, 위반이 있으면 1.
#
# 왜: 순번 버전은 열린 PR끼리 겹쳐 병합 순서에 따라 기동을 깨뜨렸다(V27 체크섬, V34 순서). legacy/를
# 건드리면 flyway_schema_history의 스크립트 이름과 어긋나 이미 적용된 DB가 기동에서 죽는다.
#
# 타임스탬프로 바꿔도 같은 '분'에 만들어진 두 마이그레이션은 같은 버전이 된다. 서로 다른 PR에서는
# 각자 검증할 때 상대가 없어 안 걸리고, 병합된 뒤에야 'Found more than one migration with version'으로
# 기동이 죽는다. 실제로 한 번 났다. 그래서 중복 버전 검사가 여기 있다.

set -u

root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
dir="infrastructure/persistence/src/main/resources/db/migration"
sealed_max=38
violations=0

report() {
    violations=$((violations + 1))
    printf '%s\n' "$1"
}

check_file() {
    rel=${1#"$root"/}
    case "$rel" in
        "$dir"/*) ;;
        *) return 0 ;;
    esac

    name=${rel##*/}
    [ "$name" = ".gitkeep" ] && return 0

    case "$rel" in
        "$dir"/legacy/*)
            version=$(printf '%s' "$name" | sed -n 's/^V\([0-9]\{1,\}\)__.*\.sql$/\1/p')
            if [ -z "$version" ] || [ "$version" -gt "$sealed_max" ]; then
                report "VIOLATION legacy/는 V1~V${sealed_max}로 봉인이다. 새 마이그레이션은 $dir/2026/에 넣는다: $rel"
            fi
            ;;
        "$dir"/2026/*)
            case "$name" in
                V[0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9]_[0-9][0-9][0-9][0-9]__*.sql) ;;
                *)
                    report "VIOLATION 이름이 V<YYYYMMDD>_<HHMM>__<snake_case>.sql이 아니다: $rel"
                    printf '  Fix: 접두사는 `date +V%%Y%%m%%d_%%H%%M`로 만든다. 순번(V39)은 쓰지 않는다\n'
                    ;;
            esac
            ;;
        *)
            report "VIOLATION 마이그레이션이 legacy/ 도 2026/ 도 아닌 곳에 있다: $rel"
            printf '  Fix: %s/2026/ 아래로 옮긴다. Flyway location이 두 폴더만 가리킨다\n' "$dir"
            ;;
    esac
}

if [ "$#" -gt 0 ]; then
    for f in "$@"; do check_file "$f"; done
else
    for f in $(find "$root/$dir" -type f); do check_file "$f"; done
fi

# 중복 버전. 파일을 지정해 부를 때도 저장소 전체를 본다 — 충돌은 상대가 있어야 보이고,
# 그 상대는 이번에 바뀐 파일 목록에 없다.
check_duplicate_versions() {
    duplicates=$(find "$root/$dir" -type f -name '*.sql' | while read -r path; do
        name=${path##*/}
        printf '%s\n' "$name" | sed -n 's/^V\([0-9_]\{1,\}\)__.*\.sql$/\1/p'
    done | sort | uniq -d)

    [ -z "$duplicates" ] && return 0

    for version in $duplicates; do
        report "VIOLATION 같은 버전을 가진 마이그레이션이 둘 이상이다: V$version"
        find "$root/$dir" -type f -name "V${version}__*.sql" | sed "s|$root/||;s|^|    |"
        printf '  Fix: 한쪽의 분(minute)을 옮긴다. Flyway는 같은 버전이 둘이면 기동에서 죽는다\n'
    done
}

check_duplicate_versions

if [ "$violations" -eq 0 ]; then
    echo 'OK: 마이그레이션 위치와 이름이 규칙에 맞는다'
    exit 0
fi

echo ''
echo "${violations}개 위반. 근거는 .claude/rules/migrations.md."
exit 1
