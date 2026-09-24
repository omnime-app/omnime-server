-- 제안으로 지운 일정을 되돌릴 재료와 기한.
--
-- 취소 제안을 반영할 때(수동 수락·자동 반영 모두) 지운 일정의 **전체 사본**(제목·시각·종일·장소·메모·종류·알림·반복·
-- 하위 작업·완료 기록)을 남긴다. 되돌리기(POST /v1/schedule-proposals/{id}/undo)가 그것으로 일정을 새로 만들고
-- 제안을 REVERTED로 옮긴다. status 칸은 VARCHAR라 새 값을 받는 데 스키마 변경이 없다.
--   cancelled_copies_enc  [{scheduleId, copy}] JSON. 사용자가 쓴 글이라 봉인한다
--   undoable_until        되돌릴 수 있는 마지막 시각. 반영할 때 정해 저장한다 — 설정(undo-window)을 나중에 바꿔도
--                         이미 보여 준 약속은 그대로다
--   reverted_at           되돌린 때
-- 반영된 취소에만 차고, 기존 행은 비어 있다(그런 제안은 되돌릴 수 없다 — NOT_UNDOABLE).
ALTER TABLE interpretations
    ADD COLUMN cancelled_copies_enc BYTEA,
    ADD COLUMN undoable_until TIMESTAMPTZ,
    ADD COLUMN reverted_at TIMESTAMPTZ;
