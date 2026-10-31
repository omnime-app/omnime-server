-- 근무의 연장을 일정 줄의 칸에서 "근무 일정 + 사람" 단위의 따로 된 표로 옮긴다(연장 기획 2026-10-31 정함 — 모임 근무 연장).
--
-- 왜 옮기나: V20261031_2049가 연장을 일정 줄의 칸 셋(overtime_minutes·overtime_side·overtime_note_enc)으로 넣었다. 그런데 모임 근무에도
--           연장을 남길 수 있게 됐다("개인별 기록" — 남긴 사람만 본다). 게시된 모임 근무는 근무표만 고치는 줄이라(멤버가 고칠 수 없다)
--           멤버의 기록을 그 줄에 적을 수 없고, 모임장이 다시 게시하면 근무표가 그 줄을 다시 쓴다. 그래서 기록은 일정 줄 밖에 둔다.
--
-- shift_overtimes   근무 일정 하나 × 사람 하나에 연장 하나(0 또는 1). 개인 근무와 모임 근무가 같은 표를 쓴다.
--                   누가 남길 수 있나(개인 근무는 그 일정 주인, 모임 근무는 그 근무에 배정된 멤버 본인)는 코드가 막는다
--                   (RecordShiftOvertime). 읽을 때도 남긴 사람 = 일정 주인 = 보는 사람인 줄만 싣는다 — 일정 주인이 바뀌면(모임 일정
--                   넘기기) 옛 주인의 줄은 아무에게도 보이지 않는다.
--   schedule_id     일정을 진짜로 지우면(탈퇴 정리·모임 완전 삭제) 함께 지워진다(CASCADE). 지움 표시(soft delete)로는 남는다 —
--                   딸린 표 관례(V20261028_2330)대로 되살리면 같은 id로 돌아온다. 근무표가 지운 근무(deleted_via ROSTER, 되살리지
--                   않는다)의 연장을 지우고 알리는 일은 다음 PR이다.
--   user_id         남긴 사람. 그 사람이 탈퇴하면 함께 지워진다.
--   minutes         분 단위 길이(1~720). 시각을 두지 않는다 — 근무 끝(BEFORE면 시작)에서 이어 그린다.
--   side            BEFORE(근무 시작 전, 조기 출근) · AFTER(근무 종료 후)
--   note_enc        한 줄 메모. 사용자가 적은 글이라 잠근다(길이 200자는 코드가 막는다).
--
-- 옮기기: 운영에는 아직 나가지 않아 옮길 값이 없을 것이다. 그래도 칸에 값이 있으면 그 일정 주인의 줄로 옮긴 뒤 칸을 지운다
--         (그때 칸은 개인 근무에만 있을 수 있었다 — ck_schedules_overtime_shift_only).
CREATE TABLE shift_overtimes (
    schedule_id UUID        NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    minutes     INT         NOT NULL,
    side        VARCHAR(8)  NOT NULL,
    note_enc    BYTEA,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_shift_overtimes PRIMARY KEY (schedule_id, user_id),
    CONSTRAINT ck_shift_overtimes_minutes CHECK (minutes BETWEEN 1 AND 720),
    CONSTRAINT ck_shift_overtimes_side CHECK (side IN ('BEFORE', 'AFTER'))
);

-- 합계("이번 달 연장 몇 시간")와 탈퇴 정리는 사람으로 찾는다.
CREATE INDEX idx_shift_overtimes_user ON shift_overtimes (user_id);

INSERT INTO shift_overtimes (schedule_id, user_id, minutes, side, note_enc)
SELECT id, user_id, overtime_minutes, overtime_side, overtime_note_enc
  FROM schedules
 WHERE overtime_minutes IS NOT NULL;

ALTER TABLE schedules
    DROP CONSTRAINT ck_schedules_overtime_shift_only,
    DROP CONSTRAINT ck_schedules_overtime_note,
    DROP CONSTRAINT ck_schedules_overtime_side,
    DROP CONSTRAINT ck_schedules_overtime_minutes,
    DROP COLUMN overtime_note_enc,
    DROP COLUMN overtime_side,
    DROP COLUMN overtime_minutes;
