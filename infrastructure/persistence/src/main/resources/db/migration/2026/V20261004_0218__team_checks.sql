-- 모임 표의 CHECK를 조인다(모임 경계값 시험이 찾은 구멍).
--
-- ck_teams_purge는 (status = 'PENDING_DELETE') = (purge_at IS NOT NULL AND delete_requested_at IS NOT NULL)이라 진행·끝남 모임에
-- 두 시각 중 하나만 있으면 양쪽이 모두 거짓이 되어 통과했다. 두 시각을 따로 묶는다 — 삭제 대기면 둘 다 있고, 아니면 둘 다 없다.
--
-- archived_at은 끝남이면 반드시 있다. 되살리기가 이것으로 돌아갈 상태(끝남/진행)를 가르기 때문이다. 반대 방향은 묶지 않는다 —
-- 끝남에서 삭제 대기로 간 모임은 되살릴 때를 위해 archived_at을 들고 있다.
--
-- 회차는 1부터다(team_invites와 같다). 신청과 못 들어오는 사람의 회차도 그 초대의 회차라 0 이하일 수 없다.
--
-- 지금 코드가 쓰는 행은 모두 이 규칙을 지킨다(Team.markedForDeletion·ended·restored가 두 시각과 archived_at을 함께 바꾼다).
ALTER TABLE teams DROP CONSTRAINT ck_teams_purge;

ALTER TABLE teams
    ADD CONSTRAINT ck_teams_purge_at CHECK ((status = 'PENDING_DELETE') = (purge_at IS NOT NULL)),
    ADD CONSTRAINT ck_teams_delete_requested_at CHECK ((status = 'PENDING_DELETE') = (delete_requested_at IS NOT NULL)),
    ADD CONSTRAINT ck_teams_archived_at CHECK (status <> 'ARCHIVED' OR archived_at IS NOT NULL);

ALTER TABLE team_join_requests
    ADD CONSTRAINT ck_team_join_requests_generation CHECK (invite_generation >= 1);

ALTER TABLE team_invite_denials
    ADD CONSTRAINT ck_team_invite_denials_generation CHECK (generation >= 1);
