#!/bin/sh
# nginx VM에서 돈다. **인증서가 있는지 보고 TLS 단계를 정해 .env에 적는다.**
#
# 닭과 달걀이 있다. certbot의 HTTP-01 검증은 80번에서 답하는 nginx가 있어야 하고, nginx는 아직
# 없는 인증서를 가리키는 `listen 443 ssl`로는 뜨지 않는다. 그래서 단계를 둘로 나눴는데, 그 선택이
# 사람의 기억에 남아 있으면 새 VM을 세우는 날 아무도 그것을 하지 않는다.
#
# **여기서 판단해야 하는 이유가 하나 더 있다.** 인증서는 데이터 디스크에 있고 VM보다 오래 산다.
# 배포를 만드는 GitHub 러너는 그 디스크를 볼 수 없으므로, 이미 인증서가 있는 디스크에 새 VM을
# 붙였을 때 http 단계로 되돌아가지 않으려면 판단이 이 기계에서 일어나야 한다.
#
#   sh select-tls-phase.sh && docker compose up -d
#
# 인증서 이름은 `omnime`으로 고정이다(certbot --cert-name omnime). 이름을 도메인에서 따오면
# tls/https/listen.inc가 변수를 갖게 되는데, 그 디렉터리는 envsubst를 지나지 않는다.
set -eu

cd "$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"

readonly CERT=/srv/letsencrypt/live/omnime/fullchain.pem

if [ -r "$CERT" ]; then
    phase=https
else
    phase=http
    echo "no certificate at $CERT — starting on port 80 only" >&2
fi

# 이미 적혀 있으면 지우고 다시 쓴다. 두 줄이 되면 compose가 뒤엣것을 쓰는데, 그 규칙에 기대고 싶지 않다.
touch .env
grep -v '^TLS_PHASE=' .env > .env.tmp || true
printf 'TLS_PHASE=%s\n' "$phase" >> .env.tmp
mv .env.tmp .env

echo "TLS_PHASE=$phase"
