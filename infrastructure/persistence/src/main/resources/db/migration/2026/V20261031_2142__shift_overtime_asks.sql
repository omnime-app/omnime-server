-- 근무 종료 알림 "연장 근무를 했나요?"(연장 기획 2026-10-31 Q1·Q3).
--
-- notification_settings.shift_overtime_ask_enabled
--                   설정의 "근무 종료 후 연장 여부 묻기" 스위치. 기본 켬 — 이미 있는 행도 켠 채로 붙는다(꺼진 채로 붙으면 처음부터
--                   아무에게도 가지 않는다). 마스터(push_enabled)가 꺼져 있으면 이 값과 무관하게 보내지 않는다.
--
-- shift_overtime_asks
--                   근무 하나 × 사람 하나에 "물었다 / 답했다" 한 줄. <b>같은 알림을 두 번 보내지 않는 상태</b>다 — 정기 작업은 이
--                   줄을 INSERT … ON CONFLICT DO NOTHING으로 먼저 끊은 쪽만 보낸다(여러 대·겹친 회차여도 한 번). 발송 원장의
--                   NotificationKey(shift_overtime_ask:{일정})가 그 뒤의 두 번째 겹이다. 재시도 큐는 없다 — 보내다 실패해도 줄은
--                   남고 다시 묻지 않는다.
--   schedule_id     근무 일정. 일정을 진짜로 지우면 함께 지워진다(CASCADE). 지움 표시로는 남는다(shift_overtimes와 같은 관례).
--   user_id         물은 사람(근무 일정 주인 = 개인 근무의 주인 · 모임 근무의 배정 멤버). 탈퇴하면 함께 지워진다.
--   asked_at        알림을 보내려고 끊은 시각. 묻기 전에 답했으면(앱의 다른 길) 비어 있다.
--   answer          알림 버튼의 답 — NONE([안 했어요]) · AS_PLANNED([예정대로 기록]). 앱을 열지 않고 처리하는 두 버튼만 여기에
--                   남는다. [했어요]·[시간 변경]은 연장 입력 창으로 가서 shift_overtimes에 남는다.
--   answered_at     답한 시각.
CREATE TABLE shift_overtime_asks (
    schedule_id UUID        NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    asked_at    TIMESTAMPTZ,
    answer      VARCHAR(16),
    answered_at TIMESTAMPTZ,
    CONSTRAINT pk_shift_overtime_asks PRIMARY KEY (schedule_id, user_id),
    CONSTRAINT ck_shift_overtime_asks_answer CHECK (answer IS NULL OR answer IN ('NONE', 'AS_PLANNED')),
    CONSTRAINT ck_shift_overtime_asks_answered CHECK ((answer IS NULL) = (answered_at IS NULL)),
    CONSTRAINT ck_shift_overtime_asks_something CHECK (asked_at IS NOT NULL OR answer IS NOT NULL)
);

-- 탈퇴 정리(CASCADE)가 사람으로 찾는다.
CREATE INDEX idx_shift_overtime_asks_user ON shift_overtime_asks (user_id);

-- 정기 작업이 1분마다 "방금 끝난 근무"를 끝 시각 구간으로 찾는다. 근무(개인 근무 = shift_code, 모임 근무 = roster_id)이고 살아 있는
-- 줄만 든 부분 색인이라 일정 전체를 훑지 않는다.
CREATE INDEX idx_schedules_shift_end ON schedules (end_at)
    WHERE deleted_at IS NULL AND (shift_code IS NOT NULL OR roster_id IS NOT NULL);

ALTER TABLE notification_settings ADD COLUMN shift_overtime_ask_enabled BOOLEAN NOT NULL DEFAULT TRUE;
