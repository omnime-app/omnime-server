-- 알림 설정을 클라이언트와 같은 모델로 맞춘다: 푸시 마스터 스위치 하나 + 마케팅 수신.
-- V15에서 자리만 만들어 둔 enabled 컬럼이 그 마스터 스위치라 새로 만들지 않고 이름만 바꾼다.
-- 기존 세부 토글은 둘 중 하나라도 켜져 있었으면 켜진 것으로 본다 — 알림을 받고 있던 사용자가
-- 마이그레이션만으로 조용해지는 쪽이 더 나쁘다.
ALTER TABLE notification_settings RENAME COLUMN enabled TO push_enabled;

UPDATE notification_settings
SET push_enabled = schedule_reminder_enabled OR ai_suggestion_enabled;

ALTER TABLE notification_settings
    DROP COLUMN schedule_reminder_enabled,
    DROP COLUMN ai_suggestion_enabled;
