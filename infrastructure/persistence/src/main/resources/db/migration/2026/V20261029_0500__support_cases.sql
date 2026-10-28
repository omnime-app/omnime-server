-- 문의·신고 운영(기획 2026-10-28 support-agent-discord). 들어온 문의·신고마다 건 하나를 열고, 에이전트가 분류한 뒤 운영 채널의
-- 버튼으로 마무리한다. 문의 하나·신고 하나에 마지막 답은 하나다 — 닫힌 건(AUTO_REPLIED·CONFIRMED·DISMISSED)에는 아무것도 먹지 않는다.
--
-- 상태 바꾸기는 전부 조건부 쓰기다(state·version이 맞을 때만). 버튼에 version이 실려 낡은 버튼은 실행되지 않는다.
CREATE TABLE support_cases (
    id                  UUID        PRIMARY KEY,
    kind                VARCHAR(16) NOT NULL CHECK (kind IN ('INQUIRY', 'REPORT')),
    inquiry_id          UUID        REFERENCES inquiries (id) ON DELETE CASCADE,
    -- 신고 대상. 대상이 사라져도 건은 남게 FK를 두지 않는다(reports와 같은 까닭).
    target_type         VARCHAR(16),
    target_id           UUID,
    -- 문의한 사람. 신고 건은 처음 신고한 사람이고, 받는 사람 목록은 reports에서 읽는다.
    owner_id            UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    state               VARCHAR(16) NOT NULL CHECK (state IN
        ('TRIAGING', 'AUTO_REPLIED', 'AWAITING', 'DECIDING', 'INVESTIGATING', 'CONFIRMED', 'DISMISSED')),
    version             INT         NOT NULL DEFAULT 0,
    topic               VARCHAR(16) NOT NULL,
    -- 운영자만 보는 판단 까닭. 사용자에게 가는 글을 만드는 길에 이 칸을 넘기지 않는다.
    ops_reason          TEXT,
    -- [확인]이 실행할 것. 문의는 SEND_REPLY(글은 reply_on_confirm), 신고는 RESOLVE(조치·정지 기간).
    proposal_kind       VARCHAR(16) CHECK (proposal_kind IN ('SEND_REPLY', 'RESOLVE')),
    proposal_action     VARCHAR(16) CHECK (proposal_action IN ('SUSPEND_USER', 'HIDE_TEAM', 'NONE')),
    proposal_suspend_days INT,
    -- 틀을 씌우고 나가는 문 검사를 지난 글.
    reply_on_confirm    TEXT,
    reply_on_dismiss    TEXT,
    progress_notes      INT         NOT NULL DEFAULT 0,
    -- 버튼을 누른 관리자(admins.id). 관리자 계정을 지워도 기록은 남는다(FK 없음, reports와 같음).
    decided_by          UUID,
    decision            VARCHAR(16) CHECK (decision IN ('CONFIRM', 'DISMISS', 'REPLY', 'INVESTIGATE', 'PROGRESS_NOTE')),
    decided_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_support_cases_points_once CHECK (
        (kind = 'INQUIRY' AND inquiry_id IS NOT NULL AND target_id IS NULL AND target_type IS NULL)
        OR (kind = 'REPORT' AND inquiry_id IS NULL AND target_id IS NOT NULL AND target_type IS NOT NULL)),
    CONSTRAINT ck_support_cases_proposal CHECK (
        (proposal_kind IS NULL AND proposal_action IS NULL AND proposal_suspend_days IS NULL)
        OR (proposal_kind = 'SEND_REPLY' AND kind = 'INQUIRY' AND proposal_action IS NULL AND proposal_suspend_days IS NULL)
        OR (proposal_kind = 'RESOLVE' AND kind = 'REPORT' AND proposal_action IS NOT NULL
            AND (proposal_suspend_days IS NULL OR proposal_action = 'SUSPEND_USER'))),
    CONSTRAINT ck_support_cases_decided CHECK (
        (state IN ('CONFIRMED', 'DISMISSED')) = (decided_by IS NOT NULL AND decided_at IS NOT NULL AND decision IS NOT NULL)),
    CONSTRAINT ck_support_cases_progress CHECK (progress_notes >= 0)
);

-- 문의 하나에 건 하나.
CREATE UNIQUE INDEX ux_support_cases_inquiry ON support_cases (inquiry_id) WHERE inquiry_id IS NOT NULL;
-- 같은 대상의 열린 신고 건은 하나. 찾기와 넣기 사이에 두 신고가 겹쳐도 하나만 열린다.
CREATE UNIQUE INDEX ux_support_cases_open_target ON support_cases (target_type, target_id)
    WHERE kind = 'REPORT' AND state IN ('TRIAGING', 'AWAITING', 'DECIDING', 'INVESTIGATING');
-- 분류·조사 작업이 집어 가는 줄.
CREATE INDEX idx_support_cases_work ON support_cases (state, created_at) WHERE state IN ('TRIAGING', 'INVESTIGATING');
-- 하루 문의 상한 세기.
CREATE INDEX idx_support_cases_owner_inquiries ON support_cases (owner_id, created_at) WHERE kind = 'INQUIRY';

-- 마지막 답 전의 중간 안내. 문의의 답 칸(inquiries.answer)에는 넣지 않는다 — 앱 1.12.0은 답이 있으면 "답변 완료"로 그리므로, 중간
-- 안내는 푸시로만 닿고 여기 남는다.
CREATE TABLE support_progress_notes (
    id         UUID        PRIMARY KEY,
    case_id    UUID        NOT NULL REFERENCES support_cases (id) ON DELETE CASCADE,
    body       TEXT        NOT NULL,
    -- 보낸 관리자(admins.id). FK 없음.
    sent_by    UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_support_progress_notes_case ON support_progress_notes (case_id, created_at);
