-- 관리 콘솔에서 보내는 광고성 푸시.
--
-- 캠페인은 "누가 언제 무엇을 몇 명에게 보냈는가"의 기록이라 지우지 않는다. 그래서 admins를 참조하되
-- CASCADE를 걸지 않는다 — admin_audit_logs와 같은 이유다. 관리자는 status로만 막는다.
CREATE TABLE marketing_push_campaigns (
    id              UUID PRIMARY KEY,
    -- 운영자가 입력한 그대로다. "(광고) " 머리말과 수신거부 꼬리말은 서버가 같은 규칙으로 붙여 내보내므로
    -- 저장하지 않는다 — 두 벌로 들고 있으면 규칙이 바뀌는 날 어느 쪽이 나간 문구인지 말할 수 없다.
    -- 상한(40·120자)은 코드 포인트 기준이라 바이트·UTF-16 길이와 다르다. 표의 칸은 넉넉히 둔다.
    title           VARCHAR(200) NOT NULL,
    body            VARCHAR(600) NOT NULL,
    -- 시험 계정(users.is_test)에게만 보낸 것인지.
    test            BOOLEAN      NOT NULL,
    requested_by    UUID         NOT NULL REFERENCES admins(id),
    -- 같은 열쇠로 다시 들어온 요청은 새로 만들지 않고 이 행을 돌려준다. 유일성을 DB가 쥐어야 두 요청이
    -- 동시에 들어와도 하나만 통과한다.
    idempotency_key VARCHAR(100) NOT NULL UNIQUE,
    -- SENDING | DONE | FAILED.
    status          VARCHAR(16)  NOT NULL,
    -- 보내기를 누른 순간 정한 받는 사람 수. 바뀌지 않는다.
    targeted        INTEGER      NOT NULL,
    -- APNs가 받은 사람 / 어느 기기도 받지 않은 사람 / 보내지 않은 사람(그 사이 동의를 끔·야간이 됨·탈퇴).
    -- 받는 사람 행에서 세지 않고 여기 쌓는 이유는, 탈퇴한 사람의 행이 사라져도 기록의 숫자는 그대로여야 하기
    -- 때문이다.
    delivered       INTEGER      NOT NULL DEFAULT 0,
    failed          INTEGER      NOT NULL DEFAULT 0,
    skipped         INTEGER      NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    finished_at     TIMESTAMPTZ
);

-- 보낸 기록은 새것부터 커서로 넘긴다.
CREATE INDEX idx_marketing_push_campaigns_created ON marketing_push_campaigns (created_at DESC, id DESC);

-- 캠페인 하나의 받는 사람과, 그 사람에게 보낸 결과. 뒤에서 나눠 보내는 작업의 줄이기도 하다.
--
-- 받는 사람을 보내기를 누른 순간 정해 적어 둔다. 보내는 동안 다시 세면 운영자가 확인한 수와 실제로 나간
-- 수가 어긋나고, 서버가 도중에 죽었을 때 어디까지 보냈는지 말할 수 없다.
--
-- 사용자를 지우면 행도 지운다(CASCADE). 이 표는 작업의 줄이고, 기록의 숫자는 캠페인 행에 쌓여 있다.
CREATE TABLE marketing_push_recipients (
    campaign_id UUID        NOT NULL REFERENCES marketing_push_campaigns(id),
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- PENDING | CLAIMED | DELIVERED | FAILED | SKIPPED.
    status      VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    -- 서버 하나가 가져간 시각. 가져간 채 오래 결과가 없으면(그 서버가 죽음) 다른 서버가 다시 가져간다.
    claimed_at  TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    PRIMARY KEY (campaign_id, user_id)
);

-- 보낼 사람을 찾는 질의는 아직 끝나지 않은 행만 본다. 끝난 행이 쌓여도 가져가기가 느려지지 않게 한다.
CREATE INDEX idx_marketing_push_recipients_open
    ON marketing_push_recipients (campaign_id, user_id)
    WHERE status IN ('PENDING', 'CLAIMED');

-- 감사 로그에 대상 id만으로는 답할 수 없는 그 순간의 사실을 남길 칸. 광고성 푸시를 시험으로 보냈는지,
-- 몇 명에게 보냈는지가 처음이다. 대부분의 행동은 비어 있다.
ALTER TABLE admin_audit_logs ADD COLUMN detail VARCHAR(255);
