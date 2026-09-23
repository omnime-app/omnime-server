-- 말·글로 하위 작업을 더하고 고치는 제안.
--
-- 해석 잡에는 "보낸 앱이 그 제안을 그릴 줄 아는가"를 둔다. 옛 앱은 모르는 제안 종류를 빈 새 일정으로
-- 읽고 목록에서 조용히 빼서, 그런 제안은 영원히 대기로 남는다. 지금까지의 행은 전부 옛 앱이 보낸 것이라
-- 거짓이다.
ALTER TABLE interpretation_jobs
    ADD COLUMN accepts_step_edits BOOLEAN NOT NULL DEFAULT FALSE;

-- 제안에는 하위 작업의 사정 넷을 둔다. 줄 제목은 사용자가 쓴 글이라 봉인한다(_enc).
--   step_edits_enc       있는 줄을 어떻게 고칠지(이름 바꾸기·지우기·체크·체크 풀기) — JSON
--   step_room            해석할 때 남아 있던 자리. 더할 줄보다 적을 때만 — 사용자가 골라 넣는다
--   steps_moved_to_note  한도를 넘거나 담을 곳이 없어 메모로 보낸 줄 수
--   steps_before_enc     반영하기 직전의 목록(제목·해낸 여부) — 되돌리기의 재료, JSON
ALTER TABLE interpretations
    ADD COLUMN step_edits_enc BYTEA,
    ADD COLUMN step_room INT,
    ADD COLUMN steps_moved_to_note INT NOT NULL DEFAULT 0,
    ADD COLUMN steps_before_enc BYTEA;
