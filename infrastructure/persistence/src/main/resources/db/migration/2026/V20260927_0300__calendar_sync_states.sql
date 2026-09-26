-- 사용자·제공자마다 캘린더 동기화를 몇 번 껐는지(끄기 세대). 동기화를 끈 기기가 서버에서 가져온 사본을 지우고 짝을 풀면,
-- 아직 켜져 있는 다른 기기는 그것을 "애플에서 지웠다"·"Omnime에서 지웠다"로 읽고 반대편 원본을 지우려 든다. 기기는 켤 때의
-- 세대를 기억하고 대조 전에 서버 세대와 견줘, 커졌으면 대조를 멈추고 스스로 동기화를 끈다.
--
-- 행이 없으면 세대 0이다(한 번도 끈 적 없음). 끌 때 upsert로 1씩 올린다.
--
-- provider_key에 카탈로그 외래 키를 걸지 않는다. 받는 자리(유스케이스)가 캘린더 제공자인지를 이미 확인하고, 이 표는 그 결과를
-- 적는 기록일 뿐이다.
CREATE TABLE calendar_sync_states (
    user_id         UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider_key    VARCHAR(64) NOT NULL,
    generation      BIGINT      NOT NULL DEFAULT 0,
    disconnected_at TIMESTAMPTZ NULL,
    PRIMARY KEY (user_id, provider_key)
);
