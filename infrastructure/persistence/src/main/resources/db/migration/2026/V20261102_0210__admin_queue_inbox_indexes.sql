-- 관리 콘솔의 큐 목록·처리함 목록(콘솔 리뉴얼 5-5). 두 목록 모두 "아직 안 끝난 것"이나 "최근 것"만 보므로, 그 조건만 드는 부분 색인을
-- 더한다 — 표가 쌓여도 목록 조회는 색인 앞쪽 몇십 줄만 읽는다. 새 칸은 없다.

-- 해석 잡의 실패 사유 분포(지난 24시간)와 최근 실패 목록. failure_reason은 빈손으로 끝난 잡(NO_SCHEDULE·FAILED)에만 있고, 끝난 때로 자른다.
-- 있던 색인은 모두 기다리는·도는 잡만 들어 끝난 잡을 기간으로 찾으면 표를 통째로 훑는다.
CREATE INDEX idx_interpretation_jobs_failed_finished
    ON interpretation_jobs (finished_at)
 WHERE status IN ('NO_SCHEDULE', 'FAILED');

-- 처리함 — 열린 건은 오래 기다린 차례(만든 때 오름), 닫힌 건은 최근 차례(만든 때 내림)로 넘긴다. 커서가 (created_at, id)라 색인도 같은
-- 모양이다. 상태 하나·종류로 거르는 것은 이 색인을 차례대로 읽으며 거른다.
CREATE INDEX idx_support_cases_inbox_open
    ON support_cases (created_at, id)
 WHERE state IN ('TRIAGING', 'AWAITING', 'DECIDING', 'INVESTIGATING');

CREATE INDEX idx_support_cases_inbox_closed
    ON support_cases (created_at, id)
 WHERE state IN ('AUTO_REPLIED', 'CONFIRMED', 'DISMISSED');
