-- AI 대화에서 고른 모임에 만들 일정의 설정. 말에서 읽고 서버가 멤버에 맞춘 것 — 함께할 멤버·못 맞춘 이름·신청 받기·참여자 편집·유형.
-- 카드가 그대로 보여 주고 [보내기]가 그대로 보낸다(설계 plan/2026-10-23/ai-team-actions-server-step1 3-4).
--
-- 못 맞춘 이름이 사용자가 말한 것이라 다른 _enc 칸처럼 봉인한다. 모임을 고른 제안(asked_team_id)에만 차고, 이 칸이 생기기 전의 제안은
-- 비어 있다 — 그 카드는 예전처럼 확인 시트를 연다. 새 칸 하나라 기존 행을 건드리지 않는다.
ALTER TABLE interpretations
    ADD COLUMN asked_team_settings_enc BYTEA NULL;
