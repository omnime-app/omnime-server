-- 운영자의 모임 숨김(소셜 네트워크 심사 대비, 기획 2026-10-08 Q4). 숨기면 멤버를 포함한 모두에게서 모임과 그 일정이 사라진다 — 모임
-- 조회·초대·가입·목록에서 없는 모임처럼 보이고, 일정은 삭제 대기 때와 같은 칸(schedules.team_hidden_at)으로 캘린더·목록·상세에서 빠진다.
-- 삭제는 하지 않는다(되돌릴 수 없다). 숨김을 풀면 모임과 일정이 그대로 돌아온다(삭제 대기 중인 모임의 일정은 그대로 숨긴 채).
--
-- 숨긴 동안 모임의 정기 작업(곧 끝남·끝남·완전 삭제, 일정 조율 마감·확정 요청)은 멈춘다 — 숨긴 모임에서 알림이 나가지 않게. 풀면 이어서 돈다.
ALTER TABLE teams ADD COLUMN moderated_hidden_at TIMESTAMPTZ;

-- 운영 콘솔의 "숨김" 갈래.
CREATE INDEX idx_teams_moderated_hidden ON teams (moderated_hidden_at) WHERE moderated_hidden_at IS NOT NULL;
