-- 물어보기 수락이 실은 계산(화면 4-1 ② "“안 돼요”를 낸 멤버에게 다시 묻기 … 응답이 오면 다시 계산"). 대안 고르기(CHOOSING)에서 수락하면
-- 수락한 칸을 직접 고친 칸으로 고정하고 대안 다섯을 다시 계산한다 — 그 계산의 시작이 ASK_ACCEPTED다. 시작한 모임장(requested_by)은 비어 있다.
ALTER TABLE roster_solve_runs DROP CONSTRAINT roster_solve_runs_triggered_by_check;
ALTER TABLE roster_solve_runs ADD CONSTRAINT roster_solve_runs_triggered_by_check
    CHECK (triggered_by IN ('OWNER', 'REQUESTS_CLOSED', 'ASK_ACCEPTED'));
