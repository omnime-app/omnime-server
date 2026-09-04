# 1단계의 default_server. 이름을 대지 않았거나 우리 것이 아닌 이름으로 온 요청 — 맨 IP를 두드리는
# 스캐너, Host를 지어낸 요청 — 이 여기로 온다.
#
# **444로 끊는다.** 404는 "여기 서버가 있다"는 답이라 응답을 하나 만들어 주고, 스캐너에게는 그것이
# 곧 정보다. 444는 nginx 전용 코드로 아무것도 보내지 않고 연결을 닫는다.
#
# healthz와 ACME는 예외다. 헬스체크는 Host를 `localhost`로 보내 어느 이름에도 걸리지 않고,
# 인증서를 아직 못 받은 이 단계에서 ACME 검증이 막히면 2단계로 갈 방법이 없다.
server {
    listen 80 default_server;
    server_name _;

    include /etc/nginx/snippets/edge.inc;

    location / {
        return 444;
    }
}
