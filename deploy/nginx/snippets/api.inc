# ${API_SERVER_NAME}이 여는 것. **모바일 앱이 부르는 /v1/**만이다.**

include /etc/nginx/snippets/edge.inc;

# **관리 표면은 이 이름으로 열리지 않는다.** 콘솔과 관리 API는 다른 이름에 있고, 그것이
# `Path=/admin` 쿠키가 앱 API 요청에 실려 나가지 않는다는 전제를 실제로 참으로 만든다.
# 프록시로 넘기면 앱이 401을 주긴 하지만, 그건 "여기 관리 API가 있다"고 알려 주는 401이다.
location ^~ /admin {
    return 404;
}

# **actuator를 바깥에 내주지 않는다.** 앱에서 /actuator/health/**는 인증 없이 열려 있는데,
# 그것은 컨테이너 런타임과 로드밸런서가 부르라고 연 것이지 인터넷에 보여 주려고 연 것이 아니다.
location ^~ /actuator/ {
    return 404;
}

# 서버가 보낸 사건 스트림. **버퍼링을 꺼야 한다.**
#
# nginx는 기본으로 응답을 모아 두었다가 내보낸다. 그러면 사건이 제때 나가지 않고, 앱은 정상인데
# 스트림이 죽은 것처럼 보인다. 원인을 찾기 어려운 종류라 자리부터 갈라 둔다.
location = /v1/events {
    proxy_pass http://omnime_api;
    proxy_http_version 1.1;
    proxy_set_header Connection "";

    proxy_buffering off;
    proxy_cache off;
    # 스트림은 오래 열려 있는 것이 정상이다. 기본 60초로 두면 1분마다 끊긴다.
    proxy_read_timeout 1h;

    include /etc/nginx/snippets/forwarded.inc;
}

location / {
    proxy_pass http://omnime_api;
    proxy_http_version 1.1;
    proxy_set_header Connection "";

    # 해석은 202를 주고 폴링으로 받아 가므로 오래 매달리는 요청이 없다.
    proxy_connect_timeout 5s;
    proxy_send_timeout 30s;
    proxy_read_timeout 30s;

    # 사진은 presigned로 R2에 직접 올라가 이 앞을 지나지 않는다. 여기를 지나는 것은 JSON뿐이라
    # 크게 잡을 이유가 없고, 작게 두는 것이 그 자체로 방어다.
    client_max_body_size 1m;

    include /etc/nginx/snippets/forwarded.inc;
}
