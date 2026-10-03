-- 알림 갈래 "모임". 가입 신청·승인·거절, 참여·내보냄, 팀장 넘김, 삭제·되살림, 곧 종료를 알린다. 새 갈래라 켜진 채로 시작한다.
ALTER TABLE notification_settings ADD COLUMN team_enabled BOOLEAN NOT NULL DEFAULT TRUE;
