-- 이미 보낸 알림을 두 번 보내지 않기 위한 원장.
--
-- 잠금만으로는 부족하다. `RedisIntegrationTokenTouchLock`에 적어 둔 대로 Redis 잠금은 완전한
-- 상호배제가 아니고, 그 밖에도 잠금을 빠져나가는 길이 여럿이다 — 실행이 TTL을 넘기거나, 배치 중간에
-- 죽어 다시 도는 경우, 발송 재시도. 전부 "이미 보낸 것을 또 보낸다"로 끝난다.
--
-- 그래서 보내기 **전에** 이 표에 한 줄을 끊는다. 기본키가 원자적으로 하나만 통과시키므로 서버가 몇
-- 대든, 잠금이 새든, 재시도를 하든 발송은 한 번이다. 잠금은 헛일을 줄이는 보조이고 멱등성은 여기 있다.
--
-- `notification_key`가 무엇을 한 통으로 보는지 정한다. 일정 알림이면
-- `event-reminder:{일정id}:{회차시각}:{분}` 꼴이라, 매일 반복하는 일정도 회차마다 키가 달라 내일 것은
-- 정상적으로 나간다.
CREATE TABLE push_deliveries (
    user_id          UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    notification_key TEXT        NOT NULL,
    sent_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, notification_key)
);

-- 오래된 줄을 훑어 지우기 위한 것. 중복을 막아야 하는 창은 길어야 며칠이고, 그 뒤로는 같은 알림이
-- 다시 나갈 일 자체가 없다. 지우지 않으면 이 표만 영원히 자란다.
CREATE INDEX idx_push_deliveries_sent_at ON push_deliveries(sent_at);
