-- 사용자가 서버에 인증된 요청을 보낸 UTC 날짜. 하루 한 행.
--
-- **앱 버전과 무관한 활성 기준이다.** analytics_events는 계측이 들어간 빌드부터만 쌓이므로 그것으로
-- DAU를 세면 업데이트하지 않은 사람이 "비활성"이 된다. 인증된 API 요청은 어느 빌드든 보낸다.
--
-- users.last_active_at 한 칸이 아니라 (user_id, day) 표인 이유: 마지막 시각 하나로는 지난 날짜의
-- DAU도, 가입 후 N일째에 돌아왔는지도 다시 셀 수 없다. 이 표는 DAU/WAU/MAU를 날짜 범위의
-- DISTINCT로, D1/D7/D30 리텐션을 (가입일 + N)의 존재 여부로 답한다. 크기는 사용자 × 활성 일수라
-- 이벤트 원장보다 훨씬 작다.
--
-- 쓰기는 애플리케이션이 사용자·날짜마다 한 번으로 줄이고, 여러 인스턴스가 겹쳐 쓴 것은 기본키가 접는다.
CREATE TABLE user_daily_activity (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    day     DATE NOT NULL,
    PRIMARY KEY (user_id, day)
);

-- DAU/WAU/MAU는 "이 날짜 범위에 누가 있었나"를 묻는다. 기본키는 user_id가 앞이라 이 질문에 쓰이지 않는다.
CREATE INDEX idx_user_daily_activity_day ON user_daily_activity(day, user_id);

-- 이 표가 생기기 전의 활성은 계측된 빌드가 보낸 이벤트로만 알 수 있다. 서버가 받은 시각(received_at)의
-- UTC 날짜로 채운다 — 기기 시계는 틀릴 수 있다. 채운 날짜들은 과소 집계이고, 콘솔이 그것을 적는다.
INSERT INTO user_daily_activity (user_id, day)
SELECT DISTINCT user_id, (received_at AT TIME ZONE 'UTC')::date
  FROM analytics_events
ON CONFLICT DO NOTHING;
