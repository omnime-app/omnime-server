-- 날짜만 말한 변경("9월 13일로 옮겨")이 옮겨 갈 날짜.
--
-- 시각은 대상 일정의 것을 그대로 지키므로 이 칸에는 날짜만 담기고, 그래서 TIMESTAMPTZ가 아니라
-- DATE다. proposed_start_at과 함께 차는 일은 없다 — 시각까지 말한 변경은 start_at 쪽을 쓴다.
--
-- 이 칸이 없던 동안 "10일 뒤로 미뤄"류 입력은 모델이 start_at을 채우지 못해 통째로 버려졌다.
ALTER TABLE interpretations
    ADD COLUMN proposed_new_date DATE;

COMMENT ON COLUMN interpretations.proposed_new_date IS
    '날짜만 말한 변경 제안이 옮겨 갈 날짜. 시각은 대상 일정의 것을 유지한다.';
