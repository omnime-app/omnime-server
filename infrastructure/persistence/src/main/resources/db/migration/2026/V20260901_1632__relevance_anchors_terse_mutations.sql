-- 짧은 변경·취소 문장을 기준에 더한다.
--
-- 시드 앵커의 변경·취소 문장은 "내일 모임은 취소됐어요"처럼 온전한 문장이었다. 실제 대화에서 흔한 것은
-- "그거 취소됐대", "내일 못 갈 것 같아요"처럼 짧고 주어가 없는 쪽이고, 이런 문장은 잡담과 닮아 있어
-- 관문에서 걸릴 수 있다.
--
-- **취소를 놓치는 것은 생성을 놓치는 것보다 나쁘다.** 생성을 놓치면 사용자는 있던 자리에 그대로
-- 있지만, 취소를 놓치면 없는 약속을 믿고 움직인다. 관문이 비용을 줄이는 장치이지 정확성을 지키는
-- 장치가 아니라는 원칙도 같은 방향을 가리킨다.
--
-- 임계값은 건드리지 않는다. 판정이 흔들릴 때 앵커를 먼저 보는 것이 이 저장소의 순서다.
INSERT INTO interpretation_relevance_anchors (id, kind, text) VALUES
    (gen_random_uuid(), 'SCHEDULE', '그거 취소됐대'),
    (gen_random_uuid(), 'SCHEDULE', '내일 못 갈 것 같아요'),
    (gen_random_uuid(), 'SCHEDULE', '오늘 모임 없어요'),
    (gen_random_uuid(), 'SCHEDULE', '담주로 미뤄졌어요'),
    (gen_random_uuid(), 'SCHEDULE', '한 시간만 늦출게요'),
    (gen_random_uuid(), 'SCHEDULE', '시간 좀 당길 수 있을까요?'),
    (gen_random_uuid(), 'SCHEDULE', '그날 일정 없어졌어'),
    (gen_random_uuid(), 'SCHEDULE', '장소 바뀌었어요')
ON CONFLICT (kind, text) DO NOTHING;

-- 일정 쪽만 늘리므로 점수는 전체적으로 위로 밀린다(점수가 일정 앵커의 최댓값에서 잡담 앵커의 최댓값을
-- 뺀 값이라서다). 통과율이 올라가는 것이 의도이지만, 실사용 분포를 다시 재서 잡담이 함께 올라오지
-- 않는지 확인해야 한다. 확인 지점은 걸러 낸 메시지에 남는 relevance_score다.
