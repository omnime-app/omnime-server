-- 사용자 차단(소셜 네트워크 심사 대비, 기획 2026-10-08 차단 케이스 정리 B1~B6). 한 줄이 "blocker가 blocked를 차단했다"이다.
--
-- 효과는 양쪽에 같이 걸린다(P1) — 그래서 거의 모든 질의가 (blocker, blocked)와 (blocked, blocker) 두 방향을 함께 본다. 차단당한
-- 사람에게는 알리지 않는다(P5). 풀면 줄을 지우고, 차단할 때 빠졌던 참석·응답·신청·멤버 자격은 되돌리지 않는다(U1).
--
-- 차단할 때 "그대로 두기"를 고른 확정 일정은 따로 적지 않는다 — 둘 다 참석자(또는 만든 사람)로 남아 있다는 것 자체가 기억이다.
-- 앞으로의 일정을 가리는 규칙이 "상대가 만든 일정은 내가 참석자일 때만 보인다"라서, 남긴 일정은 그대로 보이고 이름만 빠진다(S3).
CREATE TABLE user_blocks (
    blocker_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    blocked_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT ck_user_blocks_not_self CHECK (blocker_id <> blocked_id)
);

-- 반대 방향(나를 차단한 사람) 찾기. 기본 키가 blocker 앞이라 따로 둔다.
CREATE INDEX idx_user_blocks_blocked ON user_blocks (blocked_id);
