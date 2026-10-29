-- 제안으로 고친 하위 작업을 되돌릴 기록(2026-10-29). 고치기 직전 목록은 이미 steps_before_enc에 있고, 여기는 고친 직후의 모습이다.
-- 되돌리기(POST /v1/schedule-proposals/{id}/undo)는 지금 모습이 이 지문과 같을 때만 steps_before_enc로 돌려놓는다 — 그 뒤에 누가
-- 줄·순서·체크(반복 일정이면 어느 회차든)를 고쳤으면 STEPS_CHANGED로 거절한다. 기한은 취소와 같은 undoable_until이다.
--   steps_undo_schedule_id  고친 일정
--   steps_undo_occurrence   반복 일정이면 체크를 적은 회차(원래 날짜). 되돌릴 때 고치기 전 체크를 그 회차에 적는다
--   steps_after_state       고친 직후의 지문(SHA-256 16진수). 글이 아니라 지문이라 봉인하지 않는다
-- 반영된 하위 작업 고치기에만 차고, 기존 행은 비어 있다(그런 제안은 되돌릴 수 없다 — NOT_UNDOABLE).
ALTER TABLE interpretations
    ADD COLUMN steps_undo_schedule_id UUID,
    ADD COLUMN steps_undo_occurrence DATE,
    ADD COLUMN steps_after_state VARCHAR(64);
