-- AI 대화에서 "그거 넣지 마"가 앞 턴 번호로 대기 중인 새 일정 카드를 가리키면 그 카드를 닫는다 — 사용자가 "무시"를 누른 것과 같은
-- status = 'REJECTED'이고(새 상태가 아니다), 어느 요청(턴)이 닫았는지를 이 칸에 적는다. 대화 목록은 이 칸으로 턴마다 닫은 카드
-- ("‘치과’를 넣지 않았어요")를 한 번에 읽는다.
--
-- 거절과 이 칸은 조건부 UPDATE 하나로 함께 적힌다(status = 'PENDING'일 때만). 그사이 사용자가 수락·무시한 카드는 그 턴이 닫은 것이
-- 아니라 비어 있다. 사용자가 직접 무시한 카드·다시 보내기로 거둔 카드도 비어 있다.
--
-- 요청이 지워지면 링크만 비운다 — 카드는 제 턴의 답으로 남는다. 채워진 행은 드물어 채워진 것만 색인한다.
ALTER TABLE interpretations
    ADD COLUMN dismissed_by_request_id UUID REFERENCES interpretation_jobs(id) ON DELETE SET NULL;

CREATE INDEX idx_interpretations_dismissed_by_request
    ON interpretations (dismissed_by_request_id)
    WHERE dismissed_by_request_id IS NOT NULL;
