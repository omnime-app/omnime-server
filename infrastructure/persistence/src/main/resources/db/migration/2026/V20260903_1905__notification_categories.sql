-- 알림 수신 설정을 갈래별로 나눈다.
--
-- V16이 반대로 갔다. `schedule_reminder_enabled`와 `ai_suggestion_enabled`를 `push_enabled` 하나로
-- 합치면서 "클라이언트와 같은 모델로 맞춘다"고 적었는데, 그때 클라이언트에 스위치가 하나뿐이었던 것이
-- 이유였다. 실제로 보낼 것을 세어 보니 성격이 다른 네 가지고, 하나로 묶으면 "일정 시작 알림만 받고
-- 제안은 그만 받고 싶다"는 사용자가 전부 끄는 것 말고는 할 수 있는 게 없다.
--
-- 네 갈래는 사용자가 그 알림을 어떻게 만나는지로 갈랐다:
--   connected_source   -- 연동한 서비스의 대화에서 AI가 찾아낸 일정. 내가 부르지 않았는데 온다.
--   requested_analysis -- 내가 글·사진·공유로 요청한 분석의 결과. 내가 기다리고 있는 것이다.
--   event_reminder     -- 일정 시작 전 알림.
--   held_request       -- 한도에 막혀 보관함에 들어간 요청, 그리고 한도 관련 알림.
--
-- 기본값이 TRUE인 이유는 지금까지 `push_enabled`를 켜 둔 사람은 이 네 가지를 모두 받고 있었기
-- 때문이다. FALSE로 두면 이 배포가 켜 둔 알림을 조용히 끄는 셈이 된다. 푸시를 꺼 둔 사람은
-- `push_enabled = FALSE`가 그대로 마스터로 남아 아무것도 받지 않는다.
ALTER TABLE notification_settings
    ADD COLUMN connected_source_enabled   BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN requested_analysis_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN event_reminder_enabled     BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN held_request_enabled       BOOLEAN NOT NULL DEFAULT TRUE;
