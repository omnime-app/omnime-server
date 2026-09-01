-- 지시형 변경·취소를 영어로도 채운다. 42(일정) + 10 = 52.
--
-- 바로 앞 마이그레이션이 같은 모양을 한국어로 채웠는데, 영어 앵커 24개는 손대지 않았다. 그 24개도
-- 전부 대화체다 — "Could we push the appointment back a bit?", "The meeting has been moved to 4pm"처럼
-- 서로에게 하는 말이다. **지시형 + 날짜로 가리키는 모양**("move everything on Friday to the 20th")은
-- 영어에도 한 줄도 없었다.
--
-- e5-small은 다국어 모델이라 한 벡터 공간에 한·영이 함께 산다. 그래서 영어 문장이 한국어 앵커에도
-- 어느 정도 닿지만 마진이 절반쯤이다. 실제 모델로 재 보면 영어 변경·취소 10문장 중 4개가 문턱 아래에
-- 있었고, 이 열 줄을 더하면 9개가 통과한다. 못 본 영어 문장 6개도 전부 통과하고 점수가 함께 오른다 —
-- 시험지를 외운 것이 아니라 없던 모양이 채워진 것이다.
--
-- 한국어 15문장과 잡담 10문장은 한 건도 움직이지 않았다. 일정 쪽 유사도만 오르고 잡담 쪽 최댓값은
-- 그대로이기 때문이다.
INSERT INTO interpretation_relevance_anchors (id, kind, text) VALUES
    (gen_random_uuid(), 'SCHEDULE', 'move what I have on Thursday to the following week'),
    (gen_random_uuid(), 'SCHEDULE', 'put off everything scheduled for tomorrow'),
    (gen_random_uuid(), 'SCHEDULE', 'change Monday''s booking to the 25th'),
    (gen_random_uuid(), 'SCHEDULE', 'drop whatever is on my calendar that day'),
    (gen_random_uuid(), 'SCHEDULE', 'move it forward by two hours'),
    (gen_random_uuid(), 'SCHEDULE', 'take everything this week and push it to next month'),
    (gen_random_uuid(), 'SCHEDULE', 'scrap the appointment I have tomorrow morning'),
    (gen_random_uuid(), 'SCHEDULE', 'bring the Friday one a day earlier'),
    (gen_random_uuid(), 'SCHEDULE', 'set what''s on the 10th to the 12th instead'),
    (gen_random_uuid(), 'SCHEDULE', 'wipe my calendar for that afternoon')
ON CONFLICT (kind, text) DO NOTHING;

-- embedding은 비워 둔다. 마이그레이션은 외부 호출을 할 수 없고, ScreenMessageRelevance가 기동 후
-- 벡터가 빈 앵커를 보면 그때 채워 저장한다.
