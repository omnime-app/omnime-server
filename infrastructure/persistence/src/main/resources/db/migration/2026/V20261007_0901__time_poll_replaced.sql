-- 다른 날짜로 다시 묻기(POST /v1/teams/{teamId}/time-polls의 replacesPollId). 새 투표를 만드는 트랜잭션에서 옛 투표를 알림 없이
-- 그만 모으고(CANCELED) 마감 까닭에 REPLACED를 적는다 — 화면이 사람이 그만둔 것과 가를 수 있다. REPLACED는 그만 모은 투표에만 있다.
--
-- 버전은 표를 만든 V20261007_0900 바로 뒤다. 그보다 이른 타임스탬프면 빈 DB에서 표보다 먼저 돌아 실패한다.
ALTER TABLE team_time_polls DROP CONSTRAINT team_time_polls_close_reason_check;
ALTER TABLE team_time_polls
    ADD CONSTRAINT team_time_polls_close_reason_check
        CHECK (close_reason IN ('ALL_ANSWERED', 'DEADLINE', 'EARLY', 'REPLACED'));
ALTER TABLE team_time_polls
    ADD CONSTRAINT ck_team_time_polls_replaced CHECK (close_reason IS DISTINCT FROM 'REPLACED' OR status = 'CANCELED');
