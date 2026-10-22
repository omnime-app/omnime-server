# 운영자 기기에서 온 요청만. /admin으로 시작하는 location마다 맨 앞에 넣는다.
#
# **allow/deny가 아니라 `return`이다.** nginx는 `return`을 접근 검사보다 먼저 돌려서, allow/deny로 막으면
# 같은 location의 `return 308`(/admin → /admin/)은 막지 못하고 그대로 나간다. `if`의 `return`은 같은
# 단계에서 적힌 순서대로 돌므로, 이 조각을 맨 앞에 두면 그 앞에서 끊긴다.
#
# **403이 아니라 404다.** 403은 "여기 무언가 있다"고 알려 준다 — api.inc가 /admin을 404로 막는 것과 같은
# 이유다. 랜딩의 404 페이지를 그대로 줘서 없는 주소와 구별되지 않게 한다.
error_page 404 /404.html;
if ($operator_device = 0) {
    return 404;
}
