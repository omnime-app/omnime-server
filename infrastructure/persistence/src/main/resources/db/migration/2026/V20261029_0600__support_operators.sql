-- 문의·신고 운영(기획 2026-10-28) — 운영 채널의 사용자와 관리자 계정의 짝, 그리고 신고한 사람에게 남긴 말.

-- 운영 채널(지금은 Discord)에서 버튼을 누른 사람을 관리자 계정으로 읽는다. 역할 이름이 아니라 이 짝으로만 믿는다 — 짝이 없으면
-- 아무 버튼도 먹지 않는다. 감사 로그에는 짝지은 관리자로 남는다.
CREATE TABLE ops_operators (
    -- 운영 채널의 사용자 id(글자 그대로). 채널 이름을 칸 이름에 넣지 않는다.
    channel_user_ref VARCHAR(64) PRIMARY KEY,
    -- 관리자 계정은 지우지 않고 status로 막으므로(admins 주석) CASCADE를 걸지 않는다.
    admin_id         UUID        NOT NULL UNIQUE REFERENCES admins (id),
    created_at       TIMESTAMPTZ NOT NULL
);

-- 신고한 사람에게 남긴 마지막 말(신고 하나에 하나). 앱이 "문의·신고함"에서 보이기 전까지는 남겨 두기만 한다. 신고가 지워지면(신고한
-- 사람의 탈퇴) 함께 지워진다.
CREATE TABLE reporter_messages (
    report_id  UUID        PRIMARY KEY REFERENCES reports (id) ON DELETE CASCADE,
    body       TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);
