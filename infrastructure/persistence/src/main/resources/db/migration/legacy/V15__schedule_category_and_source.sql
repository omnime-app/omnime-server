-- 일정에 카테고리와 원본 출처를 붙인다.
--
-- category_id 는 nullable 이다. 일정은 무카테고리가 가능하고, 카테고리를 지우면 그 일정은
-- 다른 카테고리로 옮겨지지 않고 무카테고리가 된다.
--
-- source_* 3개는 이 제품의 차별점인 "원본 소스 추적"을 위한 것이다. AI가 메신저 대화에서 찾아낸
-- 일정에서 원본 메시지로 되돌아갈 수 있어야 한다. schedules.source(MANUAL|AI)는 어디서 왔는지,
-- 이 컬럼들은 구체적으로 어느 메시지인지를 담는다.
ALTER TABLE schedules
    ADD COLUMN category_id UUID REFERENCES schedule_categories(id) ON DELETE SET NULL,
    ADD COLUMN source_platform            VARCHAR(32),
    ADD COLUMN source_channel_name        VARCHAR(255),
    ADD COLUMN source_external_message_id VARCHAR(255);

CREATE INDEX idx_schedules_user_category ON schedules(user_id, category_id);

-- 클라이언트의 알림 설정은 마스터 스위치 하나로 되어 있다. 세부 토글 3개는 그대로 두고
-- 전체 on/off 를 더한다.
ALTER TABLE notification_settings ADD COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE;
