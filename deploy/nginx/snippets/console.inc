# ${CONSOLE_SERVER_NAME}이 여는 것. **관리 콘솔과 관리 API 둘뿐이다.**
#
# 콘솔 번들은 nginx VM의 /srv/omnime-admin에 있다. `current`는 릴리스 디렉터리를 가리키는 심링크이고
# 배포는 그 심링크를 갈아 끼운다 — 되돌리는 것이 `ln -sfn` 한 줄이고, rsync처럼 반쯤 덮인 디렉터리를
# 사람이 보는 순간이 없다. 심링크를 따라가야 하므로 컨테이너에는 `current`가 아니라 그 **부모**를
# 마운트한다.

include /etc/nginx/snippets/edge.inc;

# **/admin으로 시작하는 것은 전부 운영자 기기에서만 열린다**(operator-only.inc). 랜딩·정책·초대 링크는 누구나다.

# 관리 API. 콘솔과 같은 오리진이라 CORS 설정이 없고, 없는 것이 설계다 — 열면 `allowCredentials`가
# 따라붙고 그러면 다른 사이트의 자바스크립트가 로그인된 관리자의 브라우저로 이 API를 부를 수 있다.
#
# `^~`를 붙여 아래 정적 `/admin/`보다 먼저 잡게 한다. 접두어 길이로도 이기지만, 그 사실이 파일을
# 읽는 순서에 드러나지 않아 못 박아 둔다.
location ^~ /admin/v1/ {
    include /etc/nginx/snippets/operator-only.inc;

    proxy_pass http://omnime_api;
    proxy_http_version 1.1;
    proxy_set_header Connection "";

    proxy_connect_timeout 5s;
    proxy_send_timeout 30s;
    proxy_read_timeout 30s;

    client_max_body_size 1m;

    include /etc/nginx/snippets/forwarded.inc;
}

# 끝 슬래시가 없으면 아래 `/admin/`에 걸리지 않아 맨 끝 404로 떨어진다. 사람이 주소창에 치는 형태라
# 여기서 받아 준다.
location = /admin {
    include /etc/nginx/snippets/operator-only.inc;

    return 308 /admin/;
}

# **index.html은 캐시하지 않는다.** 캐시되면 배포한 뒤에도 사람이 옛 번들을 계속 받고, 그 번들이
# 부르는 해시 자산은 이미 지워졌을 수 있다.
#
# `add_header`가 아니라 `expires`를 쓴다. **location에 add_header를 하나라도 두면 그 location은
# 상위에서 내려오던 add_header를 통째로 잃는다** — HSTS가 여기서만 조용히 빠진다. `expires`는
# 다른 모듈이라 그 상속을 건드리지 않는다.
location = /admin/index.html {
    include /etc/nginx/snippets/operator-only.inc;

    alias /srv/omnime-admin/current/index.html;
    expires -1;
}

# 이름에 해시가 박힌 자산. 내용이 바뀌면 이름이 바뀌므로 오래 잡아 두어도 안전하다.
#
# **여기는 SPA 폴백을 걸지 않는다.** 없는 .js를 index.html로 답하면 브라우저가 HTML을 스크립트로
# 읽고 문법 오류를 내는데, 그 증상에서 "배포가 반쯤 올라갔다"를 읽어 내기는 어렵다. 404가 낫다.
location ^~ /admin/assets/ {
    include /etc/nginx/snippets/operator-only.inc;

    alias /srv/omnime-admin/current/assets/;
    expires 1y;
    access_log off;
}

# 콘솔 본체. 클라이언트 라우팅이라 `/admin/users/<id>` 같은 깊은 경로는 디스크에 파일이 없다 —
# 없으면 index.html을 주고 라우팅은 브라우저가 한다. 폴백 경로를 `/admin/index.html`로 적어
# 이 location으로 다시 들어오게 해야 alias가 적용된다.
location /admin/ {
    include /etc/nginx/snippets/operator-only.inc;

    alias /srv/omnime-admin/current/;
    try_files $uri $uri/ /admin/index.html;
}

# 랜딩과 지원·정책 페이지. **정적 파일이라 앱을 거치지 않는다** — 앱 VM이 죽어 있어도 이 페이지들은
# 그대로 선다. 애플이 앱 심사에서 보는 지원 URL과 개인정보처리방침 URL이 여기라, 그 독립성이 곧
# 이 자리를 고른 이유다. 원본은 omnime-landing 저장소에 있고 그쪽 scripts/deploy.sh가 올린다.
#
# 콘솔과 같은 릴리스 모양을 쓴다 — `current`는 릴리스 디렉터리를 가리키는 심링크이고 배포가 그것을
# 갈아 끼운다. **docker 볼륨은 심링크가 아니라 그 부모를 마운트한다**(docker-compose.yml).
#
# **모바일 API는 여전히 이 이름으로 열리지 않는다.** /actuator/**도, /v1/** 중 아래에서 명시로
# 연 것 말고는 디스크에 그런 파일이 없어 여기서 404가 된다.
location / {
    root /srv/omnime-landing/current;

    # /support/ 처럼 디렉터리로 오면 그 안의 index.html을 준다.
    try_files $uri $uri/ $uri/index.html =404;

    # **자산 이름에 해시가 없다.** 손으로 쓴 CSS 한 벌이라 빌드가 이름을 바꿔 주지 않으므로, 길게
    # 잡으면 고친 페이지가 그 시간만큼 반영되지 않는다. `add_header`가 아니라 `expires`인 이유는
    # 위와 같다 — location에 add_header를 두면 상위의 HSTS를 통째로 잃는다.
    expires 5m;

    error_page 404 /404.html;
}

location = /404.html {
    root /srv/omnime-landing/current;
    internal;
}

# 유니버설 링크 설정 파일(omnime-landing의 public/.well-known/apple-app-site-association). 아이폰이 앱을 깔거나
# 고칠 때 이 주소를 읽어 "omnime.p-e.kr/s/…·/t/…는 앱이 연다"를 안다. **확장자가 없어 기본이 octet-stream이라** 애플이
# 읽는 JSON으로 박는다. 리다이렉트가 끼면 애플이 읽지 않으므로 그 파일만 준다. ACME 챌린지(edge.inc)와는 경로가 다르다.
location = /.well-known/apple-app-site-association {
    root /srv/omnime-landing/current;
    default_type application/json;
    try_files $uri =404;
    expires 5m;
}

# 일정 공유 초대 링크 https://omnime.p-e.kr/s/{토큰}. 앱이 있으면 아이폰이 앱으로 보내 여기까지 오지 않고, 앱이 없을
# 때만 설치 안내 한 장(omnime-landing의 public/s/index.html)을 준다 — 어떤 토큰이든 같은 페이지다.
#
# **접근 로그에 남기지 않는다.** 주소에 토큰이 있어 로그가 곧 링크 목록이 된다. 앱 API가 토큰을 본문으로만 받는
# 이유(POST /v1/share-links/resolve)와 같다.
location ^~ /s/ {
    root /srv/omnime-landing/current;
    try_files /s/index.html =404;
    access_log off;
    expires 5m;
}

# 모임 초대 링크 https://omnime.p-e.kr/t/{토큰}. /s/와 같다 — 앱이 있으면 앱이 열고, 없을 때만 설치 안내 한
# 장(omnime-landing의 public/t/index.html)을 준다. 주소에 토큰이 있어 접근 로그에 남기지 않는다. 안내 페이지가
# 아직 올라가지 않았으면 404지만, 이 자리가 없으면 위의 `location /`가 받아 토큰을 접근 로그에 남긴다.
location ^~ /t/ {
    root /srv/omnime-landing/current;
    try_files /t/index.html =404;
    access_log off;
    expires 5m;
}

# 약관과 개인정보처리방침의 원문. **랜딩이 사본을 들고 있지 않다** — 정책 페이지는 열릴 때마다
# 이 경로에서 받아 그린다(omnime-landing의 public/assets/policy.js). 앱이 설정 화면에서 보는 것과
# 웹이 보여 주는 것이 같은 응답이라 어긋날 자리가 없다.
#
# **같은 오리진이라 CORS가 필요 없다.** api 이름으로 직접 부르면 교차 출처가 되어 공개 API 표면에
# Access-Control-Allow-Origin을 달아야 하는데, 정책 문서 하나 때문에 그 표면을 넓히는 것보다
# 읽기 전용 GET 경로 하나를 이쪽에 여는 편이 좁다.
#
# **이 이름에서 프록시로 넘어가는 /v1은 이것뿐이다.** `^~`라 아래 정규식 location이 가로채지
# 못하고, 접두어가 정확히 /v1/policies/여서 나머지 /v1/**은 그대로 정적 404로 떨어진다.
# 인증도 쿠키도 지나지 않는다 — 로그인 없이 누구나 받을 수 있는 문서다.
location ^~ /v1/policies/ {
    proxy_pass http://omnime_api;
    proxy_http_version 1.1;
    proxy_set_header Connection "";

    proxy_connect_timeout 5s;
    proxy_send_timeout 10s;
    proxy_read_timeout 10s;

    # 문서를 받아 가는 GET뿐이다. 본문을 받을 이유가 없다.
    client_max_body_size 1k;

    include /etc/nginx/snippets/forwarded.inc;
}
