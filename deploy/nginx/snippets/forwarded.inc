# 뒤에 있는 앱에게 "진짜 요청이 어땠는지"를 알려 주는 헤더들. 두 자리에서 같은 것을 적어야 하므로
# 따로 뺐다 — 한쪽만 고치면 그 경로에서만 주소가 달라지고, 그건 로그를 볼 때에야 드러난다.

proxy_set_header Host $host;
proxy_set_header X-Real-IP $remote_addr;

# **$proxy_add_x_forwarded_for가 아니다.**
#
# 그것은 클라이언트가 보낸 X-Forwarded-For 뒤에 실제 주소를 이어 붙인다. 우리 앱의 `ClientIp`는
# 이 헤더의 **첫 번째 값**을 원 클라이언트로 보므로, 이어 붙이면 클라이언트가 적어 보낸 값이
# 첫 번째가 되어 **감사 로그의 주소를 마음대로 위조할 수 있다.**
#
# 우리 앞에 다른 프록시가 없으므로 덮어쓰는 것이 맞고, 그래야 "첫 번째 값이 원 클라이언트"라는
# 전제가 실제로 참이 된다. CDN을 앞에 두는 날 이 줄을 다시 봐야 한다.
proxy_set_header X-Forwarded-For $remote_addr;

proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header X-Forwarded-Host $host;
