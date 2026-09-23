-- 회원 목록의 "최근 활동"은 그 사람의 이벤트를 서버가 마지막으로 받은 시각이다. 한 페이지(최대 50명)를
-- 그릴 때마다 사람마다 max(received_at)을 묻는데, 기존 (user_id, occurred_at) 인덱스로는 그 사람의
-- 이벤트를 전부 읽어야 한다. 이벤트 원장은 가장 빨리 자라는 표라 그 비용이 목록을 느리게 만든다.
CREATE INDEX idx_analytics_events_user_received ON analytics_events(user_id, received_at);
