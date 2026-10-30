-- 대신할 사람 찾기(설계: 근무 바꾸기 서버 설계 2026-10-30 5절, PR 2). 아무도 맡지 않고 닫힌 요청에서 요청한 사람이 [모임장에게 알리기]를 누른
-- 때를 요청 줄에 적는다 — 한 요청에 한 번뿐이고(앱 서버가 owner_alerted_at IS NULL일 때만 쓴다), 화면이 "알렸어요"를 그린다.
--
-- 알릴 수 있는 요청은 맡은 사람 없이 모두 "어려워요"(DECLINED)이거나 마감(EXPIRED)으로 닫힌 대신할 사람 찾기뿐이다 — 그 밖의 줄에 적히지 않게
-- 한 번 더 막는다.
ALTER TABLE roster_swaps
    ADD COLUMN owner_alerted_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_roster_swaps_owner_alert CHECK (
        owner_alerted_at IS NULL
        OR (kind = 'OPEN_CALL' AND target_id IS NULL AND status IN ('DECLINED', 'EXPIRED')));
