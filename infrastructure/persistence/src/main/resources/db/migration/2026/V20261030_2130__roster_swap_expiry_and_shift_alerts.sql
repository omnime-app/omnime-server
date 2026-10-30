-- 근무 바꾸기 마감·알림(설계: 근무 바꾸기 서버 설계 2026-10-30 6절, PR 3).
--
-- idx_roster_swaps_open_deadline   마감 정기 작업이 마감이 지난 열린 요청(PENDING_*)이 있는 근무표를 찾는다. 닫힌 요청은 지우지 않아(W3) 쌓이므로
--                                  열린 줄만 담는 부분 색인이다.
-- roster_swap_shift_alerts         대신할 사람 찾기에 물을 사람이 0명이라 요청이 생기지 않은 근무에서 요청한 사람이 [모임장에게 알리기]를 누른 때
--                                  (화면 2-2 ①). 한 사람의 한 근무에 한 줄 — 앱 서버가 ON CONFLICT DO NOTHING으로 처음 한 번만 적고, 그때만
--                                  모임장에게 알린다. 화면이 "알렸어요"를 그린다. 근무표를 지우면(행은 남고 deleted_at) 다시 볼 일이 없다.
CREATE INDEX idx_roster_swaps_open_deadline
    ON roster_swaps (deadline, roster_id) WHERE status IN ('PENDING_ACCEPT', 'PENDING_APPROVAL');

CREATE TABLE roster_swap_shift_alerts (
    roster_id  UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_date  DATE        NOT NULL,
    shift_id   VARCHAR(40) NOT NULL,
    alerted_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (roster_id, user_id, work_date, shift_id)
);
