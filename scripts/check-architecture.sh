#!/bin/sh
# Agent-neutral architecture checks for the Omnime backend.
# Rules are documented in AGENTS.md ("Module dependency rule", "Configuration layout").
#
# Usage:
#   scripts/check-architecture.sh              # scan the whole repository
#   scripts/check-architecture.sh <file>...    # check only these files
#
# Exits 0 when clean, 1 when a rule is violated. Safe to run from CI, an editor, or an agent hook.

set -u

root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
violations=0

report() {
    violations=$((violations + 1))
    printf '%s\n' "$1"
}

fix_hint() {
    printf '  Fix: declare a port (interface) in the domain module, implement it in the\n'
    printf '       infrastructure module, and wire it in app/api/.../config/DomainConfig.java\n'
}

check_domain_file() {
    file=$1
    [ -f "$file" ] || return 0
    case "$file" in
        */domain/*/src/*.java | domain/*/src/*.java) ;;
        *) return 0 ;;
    esac

    hits=$(grep -n 'com\.jaeychoi\.omnime\.infrastructure' "$file")
    if [ -n "$hits" ]; then
        report "VIOLATION domain -> infrastructure import: $file"
        printf '%s\n' "$hits" | sed 's/^/    /'
        fix_hint
    fi

    boot=$(grep -n 'org\.springframework\.boot' "$file")
    if [ -n "$boot" ]; then
        report "VIOLATION Spring Boot used inside a domain module: $file"
        printf '%s\n' "$boot" | sed 's/^/    /'
        printf '  Fix: domain modules may only use compileOnly spring-context\n'
    fi
}

if [ "$#" -gt 0 ]; then
    for file in "$@"; do
        check_domain_file "$file"
    done
else
    if [ -d "$root/domain" ]; then
        for file in $(find "$root/domain" -name '*.java' -path '*/src/*'); do
            check_domain_file "$file"
        done
    fi

    # Gradle-level dependency and Spring leakage
    gradle_hits=$(grep -n "project(':infrastructure" "$root"/domain/*/build.gradle 2>/dev/null)
    if [ -n "$gradle_hits" ]; then
        report 'VIOLATION domain module declares an infrastructure dependency:'
        printf '%s\n' "$gradle_hits" | sed 's/^/    /'
        fix_hint
    fi

    spring_hits=$(grep -n "implementation 'org.springframework" "$root"/domain/*/build.gradle 2>/dev/null)
    if [ -n "$spring_hits" ]; then
        report 'VIOLATION domain module depends on Spring beyond compileOnly spring-context:'
        printf '%s\n' "$spring_hits" | sed 's/^/    /'
    fi

    # application.yml must stay a name + import list only
    appyml="$root/app/api/src/main/resources/application.yml"
    if [ -f "$appyml" ]; then
        extra=$(grep -n '^[a-zA-Z]' "$appyml" | grep -v '^[0-9]*:spring:')
        if [ -n "$extra" ]; then
            report "VIOLATION unexpected top-level key in application.yml: $appyml"
            printf '%s\n' "$extra" | sed 's/^/    /'
            printf '  Fix: add a new resources/config/application-<concern>.yml plus one import line\n'
        fi
    fi
fi

if [ "$violations" -eq 0 ]; then
    echo 'OK: architecture rules hold'
    exit 0
fi

echo ''
echo "$violations violation(s). See AGENTS.md."
exit 1
