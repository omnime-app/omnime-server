-- 확정 일정이 외부 캘린더(애플·구글)의 어느 이벤트와 **같은 것인지**. 출처가 아니라 동일성이다.
--
-- source_platform에 함께 싣지 않는 이유는 그 칸이 이미 "카카오톡 대화에서 왔다"를 담고 있어서다.
-- 한 칸에 두 뜻이 섞이면 메신저 출처를 읽는 자리가 캘린더 짝을 출처로 읽는다.
--
-- 이 값은 클라이언트가 정한다. 기기의 캘린더가 발급한 식별자를 서버가 알아낼 방법이 없다.
-- source_room_id 같은 출처 값과 다루는 방식이 다른 것은 그래서다.
ALTER TABLE schedules
    ADD COLUMN external_calendar_provider VARCHAR(32),
    ADD COLUMN external_calendar_event_id VARCHAR(255);

-- **같은 이벤트가 두 벌이 되는 것을 DB가 마지막으로 막는다.**
--
-- 2026-09-04에 애플 캘린더 동기화를 한 번 켜서 22초 만에 고유 14건이 55행이 됐다. 짝을 기억하는
-- 곳이 기기의 링크 저장소 하나뿐이라 그것이 안 보이는 순간(재설치·저장 실패·응답 유실) 같은 일정이
-- 계속 새로 만들어졌다. 일정 자신이 짝을 들면 링크는 없어져도 복구되는 캐시가 되고, 이 인덱스는
-- 앱이 무슨 실수를 하든 두 번째 행이 들어오지 못하게 한다.
--
-- 부분 인덱스인 것은 idx_schedules_source_room과 같은 이유다. 짝이 있는 일정은 전체의 일부라
-- 인덱스가 그만큼만 커진다.
CREATE UNIQUE INDEX uq_schedules_external_calendar_event
    ON schedules(user_id, external_calendar_provider, external_calendar_event_id)
    WHERE external_calendar_event_id IS NOT NULL;
