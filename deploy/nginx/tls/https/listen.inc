# 2단계 — 인증서가 있다.
#
# 인증서 이름을 `omnime`으로 고정한다(certbot `--cert-name omnime`). 이름을 도메인에서 따오면
# 경로에 호스트가 박혀 이 파일이 envsubst를 지나야 하는데, 이 디렉터리는 변수를 두지 않는 자리다 —
# 단계를 파일 선택으로 고르기 때문이다. 한 인증서에 두 이름이 SAN으로 함께 들어간다.
listen 443 ssl;
http2 on;

ssl_certificate /etc/letsencrypt/live/omnime/fullchain.pem;
ssl_certificate_key /etc/letsencrypt/live/omnime/privkey.pem;

# 1.0/1.1은 열어 둘 이유가 없다. 이 서버를 부르는 것은 우리 iOS 앱과 관리자의 최신 브라우저뿐이다.
ssl_protocols TLSv1.2 TLSv1.3;
ssl_prefer_server_ciphers off;

# **한 번 https로 온 브라우저는 다시 평문으로 내려가지 않는다.** 리다이렉트만으로는 첫 요청이
# 평문으로 나가고, 그 한 번에 세션 쿠키가 실릴 수 있다.
#
# `includeSubDomains`는 apex에 걸어 api 쪽까지 함께 덮는다. **`preload`는 넣지 않는다** — 목록에
# 올라가면 브라우저에 박혀 되돌리는 데 몇 달이 걸리고, 아직 이름 아래에 무엇이 더 생길지 모른다.
add_header Strict-Transport-Security "max-age=31536000; includeSubDomains" always;
