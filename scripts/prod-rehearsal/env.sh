#!/bin/sh
# 운영 사본 연습 스크립트들이 함께 쓰는 값. 운영 접속 정보는 여기 없다 — 01-dump.sh는 사용자 터미널의 libpq 환경(PGSERVICE 또는
# PGHOST·PGPORT·PGDATABASE·PGUSER)과 PGPASSFILE·입력 프롬프트로만 붙는다.
#
# 로컬 사본: 이 기계에서만 열리는 Docker Postgres(127.0.0.1에만 묶음, 비밀번호 없는 trust 인증 — 밖에서 닿지 않는 일회용).

REHEARSAL_CONTAINER=${REHEARSAL_CONTAINER:-omnime-rehearsal-pg}
REHEARSAL_PORT=${REHEARSAL_PORT:-55433}
REHEARSAL_DB=${REHEARSAL_DB:-omnime}
# 운영과 같은 이미지(docker-compose.yml) — vector 확장이 있어야 복원된다.
REHEARSAL_IMAGE=${REHEARSAL_IMAGE:-pgvector/pgvector:pg17}
# ②가 사본 DB에 남기는 주석(COMMENT ON DATABASE). ③은 이것이 있는 DB에만 쓴다(EncryptedColumnScrubber.REHEARSAL_MARKER와 같은 값).
REHEARSAL_MARKER=omnime-rehearsal
# 덤프를 두는 곳. 저장소 밖이어야 한다(실제 회원 데이터) — 01-dump.sh가 확인한다.
REHEARSAL_DIR=${REHEARSAL_DIR:-$HOME/omnime-rehearsal}

rehearsal_root=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
