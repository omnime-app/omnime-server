-- Omni가 확인 카드를 기다리지 않고 바로 한 일(2026-10-29 자동 적용 범위). auto_applied가 참인 줄은 처음부터 DONE이다.
-- undo_enc: 되돌릴 재료(앞의 내 답 등 — 사람의 일정·답을 담으니 잠근다). 비어 있으면 되돌릴 수 없는 일이다.
-- undone_at: 되돌린 때. 두 번 되돌리기를 막는 조건 갱신(undone_at IS NULL)에 쓴다.
ALTER TABLE ai_pending_actions
    ADD COLUMN auto_applied BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN undo_enc BYTEA,
    ADD COLUMN undone_at TIMESTAMPTZ;
