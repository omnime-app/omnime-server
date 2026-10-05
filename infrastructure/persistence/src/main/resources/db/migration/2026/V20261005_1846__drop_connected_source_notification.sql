-- "연동 일정" 알림 갈래를 지운다(2026-10-05 화면 제안 P5). 메신저 연동은 모두 모임에 붙어 찾은 일정 알림이 "모임" 갈래
-- (team_enabled)로 가므로 이 스위치를 읽는 곳이 없다.
ALTER TABLE notification_settings DROP COLUMN connected_source_enabled;
