-- 신고(소셜 네트워크 심사 대비, 기획 2026-10-08 Q2·Q5·Q7). 모임·사용자·모임 일정(공유 일정 포함)·일정 조율을 신고하고, 운영자가
-- 신고함에서 처리한다(정지·모임 숨김·문제 없음). 처리하면 같은 대상의 기다리던 신고가 함께 닫히고 신고한 사람에게 "신고를 처리했어요"
-- 알림이 간다(무엇을 했는지는 말하지 않는다).
--
-- 같은 사람이 같은 대상을 24시간 안에 다시 신고하면 새 줄을 만들지 않는다(처음 줄로 합친다).
CREATE TABLE reports (
    id              UUID        PRIMARY KEY,
    reporter_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    target_type     VARCHAR(16) NOT NULL CHECK (target_type IN ('TEAM', 'USER', 'TEAM_SCHEDULE', 'TIME_POLL')),
    target_id       UUID        NOT NULL,
    -- 대상에 책임이 있는 사람 — 사용자 신고는 그 사람, 모임은 그때의 모임장, 일정·조율은 만든 사람. 운영자의 "사용자 정지"가 이 사람에게
    -- 간다. 대상이 사라져도 기록은 남게 FK를 두지 않는다.
    subject_user_id UUID        NOT NULL,
    -- 대상이 속한 모임(모임·모임 일정·일정 조율). 운영자의 "모임 숨김"이 이 모임에 간다. 공유 일정·사용자 신고는 비어 있다.
    team_id         UUID,
    reason          VARCHAR(32) NOT NULL
        CHECK (reason IN ('SPAM', 'HARASSMENT', 'SEXUAL_OR_OFFENSIVE', 'IMPERSONATION', 'OTHER')),
    status          VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIONED', 'DISMISSED')),
    -- 처리한 조치. 문제 없음으로 닫았으면 NONE.
    resolution      VARCHAR(16) CHECK (resolution IN ('SUSPEND_USER', 'HIDE_TEAM', 'NONE')),
    -- 처리한 운영자(admins.id). 운영자 계정을 지워도 기록은 남는다(FK 없음).
    resolved_by     UUID,
    resolved_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_reports_resolved CHECK (
        (status = 'PENDING') = (resolved_at IS NULL AND resolution IS NULL AND resolved_by IS NULL))
);

-- 신고함 — 처리 대기만 대상별로 묶고 오래 기다린 차례로.
CREATE INDEX idx_reports_pending_target ON reports (target_type, target_id) WHERE status = 'PENDING';
CREATE INDEX idx_reports_status_created ON reports (status, created_at);
-- 24시간 안에 같은 대상을 다시 신고했나.
CREATE INDEX idx_reports_reporter_target ON reports (reporter_id, target_type, target_id, created_at);
-- 회원 상세의 "받은 신고 수".
CREATE INDEX idx_reports_subject ON reports (subject_user_id);
