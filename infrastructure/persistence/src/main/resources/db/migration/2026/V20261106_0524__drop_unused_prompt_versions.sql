-- Omni 범위 줄이기(2026-11-06)에 맞춰 지시문 판을 정리한다. 옛 판은 이제 없는 도구(ask_roster·propose_share·write_memo·propose_settings·
-- 모임 관리 도구 등)와 없는 에이전트(근무·분석)를 부르는 글이라 다시 켤 수 없다 — 켜면 모델이 없는 도구를 부른다.
--
-- 1) 실린 목록(catalog.yml)에 없는 열쇠는 판과 켠 기록을 모두 지운다(agent-roster·agent-analyze·analyze, 운영에 남은 다른 옛 열쇠도).
-- 2) 남는 열쇠는 지금 실린 판 하나만 남긴다. 이번에 글을 고친 열쇠(agent-guide·agent-schedule·agent-team·agent-route)는 켜진 판이 없어지므로
--    서버가 뜰 때 실린 새 판을 스스로 켠다(PromptRegistry — 켜진 판이 없을 때만 켠다). 그래서 배포만으로 새 글이 나간다. 고치지 않은 열쇠는 지금
--    판과 그 켠 기록이 그대로다.
-- 켠 기록이 판을 가리키므로(외래 키) 먼저 지운다. 사용량 장부(ai_usage_records.prompt)는 판 이름 글이라 그대로 남는다.
DELETE FROM ai_prompt_activations
 WHERE (prompt_key, version) NOT IN (
    ('category', 'category-2026-10-16'),
    ('route-relevant', 'route-relevant-2026-10-16'),
    ('agent-guide', 'agent-guide-2026-11-06'),
    ('agent-schedule', 'agent-schedule-2026-11-06'),
    ('agent-messenger', 'agent-messenger-2026-11-02'),
    ('agent-team', 'agent-team-2026-11-06'),
    ('agent-route', 'agent-route-2026-11-06'),
    ('agent-mixed', 'agent-mixed-2026-10-27'),
    ('agent-continues', 'agent-continues-2026-11-02'),
    ('support-inquiry', 'support-inquiry-2026-10-28'),
    ('support-investigate', 'support-investigate-2026-10-28'),
    ('support-alert', 'support-alert-2026-10-28'));
DELETE FROM ai_prompt_versions
 WHERE (prompt_key, version) NOT IN (
    ('category', 'category-2026-10-16'),
    ('route-relevant', 'route-relevant-2026-10-16'),
    ('agent-guide', 'agent-guide-2026-11-06'),
    ('agent-schedule', 'agent-schedule-2026-11-06'),
    ('agent-messenger', 'agent-messenger-2026-11-02'),
    ('agent-team', 'agent-team-2026-11-06'),
    ('agent-route', 'agent-route-2026-11-06'),
    ('agent-mixed', 'agent-mixed-2026-10-27'),
    ('agent-continues', 'agent-continues-2026-11-02'),
    ('support-inquiry', 'support-inquiry-2026-10-28'),
    ('support-investigate', 'support-investigate-2026-10-28'),
    ('support-alert', 'support-alert-2026-10-28'));
