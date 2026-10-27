-- 앞 턴 번호 표(interpretation_job_earlier)를 지운다. 옛 해석 길이 "2번 4시로"의 번호를 풀던 표다 — AI 대화는 이제 에이전트가 맡고, 앞 대화는
-- 에이전트 대화 표(ai_conversation_messages)에 남고, 가리키기는 서버가 내준 참조(ai_conversation_refs)로 한다. 같은 마이그레이션(V20260929_1000)이
-- 더한 interpretations.corrected_by_id는 남긴다 — 고쳐진 옛 카드가 아직 그 칸으로 새 카드를 가리킨다.
DROP TABLE IF EXISTS interpretation_job_earlier;
