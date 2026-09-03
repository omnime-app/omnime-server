-- 광고성 정보를 푸시로도 받을지. 수신 동의와는 다른 것이다.
--
-- `marketing_agreed_at`은 "광고성 정보를 받는 데 동의한다"는 의사표시이고 채널과 무관하다 —
-- 나중에 이메일로 보내게 되어도 그 동의 하나가 근거다. 이 컬럼은 그중 **푸시로도 받을지**를 정한다.
-- 다른 네 갈래와 같은 성격의 채널 설정이다.
--
-- 컬럼 이름에 `push`를 넣은 이유는 V19가 지운 `marketing_enabled`와 헷갈리지 않게 하기 위해서다.
-- 그것은 동의 여부를 담던 boolean이었고 이것은 채널 선택이다. 같은 이름을 다른 뜻으로 되쓰면
-- 이력을 읽는 사람이 반드시 한 번 속는다.
--
-- 기본값이 TRUE인 것은 안전하다. 동의가 없으면 이 값이 무엇이든 아무것도 나가지 않는다 —
-- 판정이 동의를 먼저 보기 때문이다.
ALTER TABLE notification_settings
    ADD COLUMN marketing_push_enabled BOOLEAN NOT NULL DEFAULT TRUE;
