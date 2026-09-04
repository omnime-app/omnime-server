# 2단계의 default_server. 여기서 하는 일은 둘이다 — 80을 https로 올려 보내는 것과, 우리 것이 아닌
# 이름의 TLS 연결을 거절하는 것.

# 평문 80. **named server가 전부 443으로 옮겨 갔으므로 이 블록이 80 전체를 받는다.**
server {
    listen 80 default_server;
    server_name _;

    # 갱신은 90일마다 저절로 일어나야 한다. 리다이렉트보다 먼저 잡히는 자리에 둔다.
    include /etc/nginx/snippets/edge.inc;

    # **301이 아니라 308이다.** 301/302를 받은 클라이언트는 POST를 GET으로 바꿔 다시 보내도 되는데,
    # 그러면 평문으로 나간 요청 본문이 조용히 사라지고 서버는 그런 요청을 받은 적이 없게 된다.
    # 308은 메서드와 본문을 그대로 유지한다.
    #
    # 지어낸 Host로 와도 그 Host로 되돌려 보낼 뿐이라 알려 주는 것이 없다. **이름을 실제로 가리는
    # 일은 443에서 인증서가 한다** — 80은 애초에 아무것도 지키지 못하는 자리다.
    location / {
        return 308 https://$host$request_uri;
    }
}

# 우리가 인증서를 들고 있지 않은 이름(또는 SNI를 아예 보내지 않은 클라이언트)으로 온 TLS 연결.
#
# **핸드셰이크 단계에서 거절한다.** 이 블록이 없으면 nginx가 먼저 선언된 443 server를 기본으로 삼아,
# 아무 이름으로나 붙은 요청에 콘솔의 인증서를 내주고 콘솔을 그려 준다. 응답을 만들어 거절하는 것보다
# 이르고, 인증서를 보여 주지도 않는다.
server {
    listen 443 ssl default_server;
    server_name _;

    ssl_reject_handshake on;
}
