# 이름을 가리지 않고 같아야 하는 둘. 모든 server 블록이 이 조각을 넣는다 — 한쪽에만 넣으면
# 그 이름으로 온 갱신 요청만 실패하고, 그 사실은 90일 뒤 인증서가 만료될 때 드러난다.

# 앱을 거치지 않는다. nginx 자신이 살아 있는지만 본다 — 앱이 죽었을 때 nginx까지 재시작되면
# 고칠 수 없는 것을 재시작으로 답하는 꼴이 된다.
location = /healthz {
    access_log off;
    return 200 "ok\n";
}

# certbot이 여기에 검증 파일을 놓는다. **갱신은 90일마다 저절로 일어나야 하므로 발급이 끝난 뒤에도
# 계속 열려 있어야 한다.** https 단계에서도 이 경로만은 리다이렉트하지 않는다 — 리다이렉트하면
# ACME 클라이언트가 http로 시작한 검증을 따라가지 못하는 경우가 있다.
location ^~ /.well-known/acme-challenge/ {
    root /var/www/certbot;
}
