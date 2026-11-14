-- 발송 기록이 다시 보낼 줄을 겸한다(at-least-once, 2026-11-14).
--
-- 예전에는 보내기 전에 한 줄을 끊고 그것으로 끝이었다. 그래서 APNs 연결 실패·응답 시간 초과·서버가 보내다 죽음이 모두 영구 누락이었다
-- — 줄은 "보냈다"로 남고, 트리거는 이미 "알렸음"을 저장해 다시 고르지 않았다. 일정 알림은 누락이 중복보다 나쁘다.
--
-- 이제 한 줄은 CLAIMED(보내는 중·다시 보낼 차례를 기다림) → SENT 또는 FAILED로 간다. CLAIMED 줄의 next_attempt_at이 지나면 다시
-- 보내는 작업이 FOR UPDATE SKIP LOCKED로 한 줄씩 맡아 보낸다. 처음 보낼 때도 next_attempt_at을 "맡음 끝"으로 적어 두므로 보내던
-- 서버가 결과를 적지 못하고 죽어도 맡음이 풀리면 다른 서버가 가져간다. 기본키(사용자, 알림 열쇠)는 그대로 — 같은 알림을 맡는 것은
-- 여전히 한 번이다.
--
-- sent_at은 이름을 바꾸지 않고 "줄을 만든 시각"으로 쓴다. 배포 중 옛 서버가 잠깐 함께 돌 때 옛 쓰기(user_id, notification_key,
-- sent_at)가 깨지지 않게 하려는 것이고, 같은 까닭으로 status의 기본값은 SENT다 — 옛 서버가 쓴 줄과 이미 있던 줄은 옛 뜻 그대로
-- "보낸 것"이다. 새 서버는 언제나 status를 적는다.
--
-- payload_enc는 다시 보낼 알림 내용(제목·본문·이동 값 — 일정 이름·모임 이름 같은 사람이 쓴 글이 들어간다)을 앱이 잠근 것이다. 끝난
-- 줄(SENT·FAILED)에서는 지운다. 다시 보낼 때 판정을 다시 하려고 갈래·일으킨 사람·정지된 사람에게도 가는지를 함께 둔다.
ALTER TABLE push_deliveries
    ADD COLUMN status            TEXT        NOT NULL DEFAULT 'SENT',
    ADD COLUMN attempts          INTEGER     NOT NULL DEFAULT 1,
    ADD COLUMN next_attempt_at   TIMESTAMPTZ,
    ADD COLUMN expires_at        TIMESTAMPTZ,
    ADD COLUMN finished_at       TIMESTAMPTZ,
    ADD COLUMN category          TEXT,
    ADD COLUMN actor_id          UUID,
    ADD COLUMN even_if_suspended BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN payload_enc       BYTEA,
    ADD CONSTRAINT push_deliveries_status_check CHECK (status IN ('CLAIMED', 'SENT', 'FAILED')),
    ADD CONSTRAINT push_deliveries_claimed_has_schedule CHECK (
        status <> 'CLAIMED'
        OR (next_attempt_at IS NOT NULL AND expires_at IS NOT NULL AND category IS NOT NULL));

-- 다시 보낼 차례가 된 줄을 고르는 자리. 끝난 줄이 대부분이라 보내는 중인 줄만 담는다.
CREATE INDEX idx_push_deliveries_due ON push_deliveries (next_attempt_at) WHERE status = 'CLAIMED';
