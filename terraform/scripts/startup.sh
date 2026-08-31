#!/usr/bin/env bash
# 골격이다. Terraform은 인프라까지만 만들고 앱 배포는 여기서 하지 않는다 — startup script가
# 배포 도구가 되면 롤백할 방법이 없다.
#
# TODO: 데이터 디스크 마운트 (/dev/disk/by-id/google-data → /srv)
# TODO: docker + compose 설치
# TODO: 스왑 2GB (e2-small에서 임베딩 모델 첫 로드가 순간적으로 튄다)
# TODO: ops agent 설치 (Cloud Monitoring 무료 티어)
set -euo pipefail
