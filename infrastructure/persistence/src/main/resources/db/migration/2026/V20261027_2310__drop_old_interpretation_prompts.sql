-- 옛 해석 길의 지시문 판을 지운다 — 가르기·추가·변경·보기·방·Jev 길 고르기·참여 답 질문·고침 한 줄. AI 요청은 이제 에이전트가 맡고, 이 열쇠들은
-- 실린 목록(catalog.yml)에서 빠졌다. 켜기 기록이 판을 가리키므로 먼저 지운다. 사용량 장부(ai_usage_records.prompt)는 판 이름 글이라 그대로 남는다.
DELETE FROM ai_prompt_activations WHERE prompt_key IN (
    'router', 'room-router', 'room-create', 'room-modify', 'modify-picked', 'create', 'modify', 'create-team',
    'create-plain', 'create-todo', 'create-challenge', 'create-anniversary', 'create-itinerary', 'create-repeat', 'view',
    'route-action', 'route-mixed', 'route-earlier', 'route-kind', 'route-repeat', 'route-answer', 'answer-target',
    'answer-choice', 'hint');
DELETE FROM ai_prompt_versions WHERE prompt_key IN (
    'router', 'room-router', 'room-create', 'room-modify', 'modify-picked', 'create', 'modify', 'create-team',
    'create-plain', 'create-todo', 'create-challenge', 'create-anniversary', 'create-itinerary', 'create-repeat', 'view',
    'route-action', 'route-mixed', 'route-earlier', 'route-kind', 'route-repeat', 'route-answer', 'answer-target',
    'answer-choice', 'hint');
