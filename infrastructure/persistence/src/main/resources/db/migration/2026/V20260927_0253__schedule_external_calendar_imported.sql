-- 외부 캘린더 짝의 방향. 참이면 이 일정은 외부 캘린더(애플)의 원본을 가져온 사본이고, 거짓이면 우리 일정을 내보낸 짝이다.
--
-- 동기화를 끌 때 가져온 사본은 지우고 우리 원본은 짝만 풀어야 한다. 그런데 짝 두 칸(external_calendar_provider·
-- external_calendar_event_id)만으로는 둘이 서버에서 똑같아 가를 수 없었다. 앱은 가져올 때만 만들기 요청에 짝을 싣고
-- 내보낸 짝은 나중에 수정으로 붙이므로, "만들 때 짝이 있었다"를 서버가 여기에 적는다.
--
-- 이미 있는 행은 거짓으로 둔다. 옛 일정의 방향은 서버가 알 수 없고, 끄는 기기가 애플 캘린더를 보고 가려서 알려 준다.
-- 모르는 것을 참으로 채우면 우리 원본이 지워진다 — 거짓(짝만 풀기)이 되돌릴 수 있는 쪽이다.
ALTER TABLE schedules
    ADD COLUMN external_calendar_imported BOOLEAN NOT NULL DEFAULT FALSE;
