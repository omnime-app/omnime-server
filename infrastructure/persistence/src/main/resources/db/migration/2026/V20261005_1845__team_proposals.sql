-- 모임 연동에서 나온 해석 잡과 제안(2026-10-05 연동 모임 서버 설계 3-②).
--
-- 제안은 새 표를 만들지 않고 interpretations에 team_id를 더한다. 모임의 제안 한 줄을 멤버 모두가 함께 보고, 처리는 그 줄을 잠가
-- 한 번만 한다. user_id는 연동한 사람(모임장)이다 — AI 비용 장부와 시간대가 그 사람 기준이다. 개인 조회는 전부 team_id IS NULL을
-- 더해 모임 제안이 개인 경로로 처리되지 않게 한다.
ALTER TABLE interpretation_jobs
    ADD COLUMN team_id UUID NULL REFERENCES teams (id) ON DELETE CASCADE;

-- source_provider_key·source_room_id·source_room_name은 카드의 "Slack · general"과 모임 일정의 출처다(방 id는 같은 방 재공지 판정용). 연동이 해제돼 잡이 지워져도 남은 제안이
-- 출처를 잃지 않게 만들 때 사본을 적는다(integration_rooms.name도 평문이라 같은 대우). 보낸 사람 이름은 서버에 없다.
-- resolved_by는 처리한 멤버(자동이면 비어 있다). 모임 연동은 새 일정만 만든다(제안 P1) — 변경·취소는 대상 찾기를 모임 일정으로
-- 다시 짜야 해서 다음에.
ALTER TABLE interpretations
    ADD COLUMN team_id             UUID         NULL REFERENCES teams (id) ON DELETE CASCADE,
    ADD COLUMN source_provider_key VARCHAR(32)  NULL,
    ADD COLUMN source_room_id      VARCHAR(255) NULL,
    ADD COLUMN source_room_name    TEXT         NULL,
    ADD COLUMN resolved_by         UUID         NULL REFERENCES users (id) ON DELETE SET NULL,
    ADD CONSTRAINT ck_interpretations_team_create CHECK (team_id IS NULL OR type = 'CREATE');

CREATE INDEX idx_interpretations_team_pending
    ON interpretations (team_id, created_at DESC) WHERE team_id IS NOT NULL AND status = 'PENDING';
