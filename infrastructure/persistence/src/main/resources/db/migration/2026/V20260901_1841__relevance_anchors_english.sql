-- 영어를 갈라 내고, 기울어 있던 양쪽 수를 맞춘다. 32(일정) + 32(잡담) = 64.
--
-- **영어는 지금도 어느 정도 갈린다.** multilingual-e5가 언어를 넘어 정렬돼 있어 한국어 앵커만으로도
-- "The meeting has been moved to 4pm"이 +0.09로 나온다. 다만 마진이 한국어의 절반이라(영어 잡담이
-- -0.031 ~ -0.075, 한국어 잡담은 -0.05 ~ -0.13) 잡담 쪽이 keep 문턱에 아슬아슬하게 붙는다.
--
-- **잡담 쪽을 함께 늘리는 것이 중요하다.** 점수가 `max(일정) - max(잡담)`이라 일정 앵커만 늘리면 모든
-- 문장의 점수가 단조로 올라간다. 20+12로 기울어 있던 것을 32+32로 맞춘다.
--
-- 연산 비용은 문제가 아니다. 앵커 64개 판정이 15µs이고 임베딩 한 건이 1.52ms라, 앵커는 임베딩의 1%다.
-- 앵커가 임베딩의 10%를 먹기 시작하는 지점이 620개쯤이므로 그 아래는 사실상 공짜다.
INSERT INTO interpretation_relevance_anchors (id, kind, text) VALUES
    (gen_random_uuid(), 'SCHEDULE', 'Let''s meet at 3pm tomorrow'),
    (gen_random_uuid(), 'SCHEDULE', 'Are you free for dinner on Friday?'),
    (gen_random_uuid(), 'SCHEDULE', 'Orientation for new students is on September 15'),
    (gen_random_uuid(), 'SCHEDULE', 'Please submit it by next Monday'),
    (gen_random_uuid(), 'SCHEDULE', 'Could we push the appointment back a bit?'),
    (gen_random_uuid(), 'SCHEDULE', 'The seminar starts at 2 in the main hall'),
    (gen_random_uuid(), 'SCHEDULE', 'I''ll send a calendar invite for the meeting'),
    (gen_random_uuid(), 'SCHEDULE', 'Your booking is confirmed. Please check the date'),
    (gen_random_uuid(), 'SCHEDULE', 'Tomorrow''s meetup is cancelled'),
    (gen_random_uuid(), 'SCHEDULE', 'The meeting has been moved to 4pm'),
    (gen_random_uuid(), 'SCHEDULE', 'The room changed to the 3rd floor'),
    (gen_random_uuid(), 'SCHEDULE', 'Can we start 30 minutes later?'),

    (gen_random_uuid(), 'CHITCHAT', 'lol that''s hilarious'),
    (gen_random_uuid(), 'CHITCHAT', 'no way, seriously?'),
    (gen_random_uuid(), 'CHITCHAT', 'did you eat yet?'),
    (gen_random_uuid(), 'CHITCHAT', 'check this out, sending a link'),
    (gen_random_uuid(), 'CHITCHAT', 'ok got it'),
    (gen_random_uuid(), 'CHITCHAT', 'thanks for your hard work today'),
    (gen_random_uuid(), 'CHITCHAT', 'good morning!'),
    (gen_random_uuid(), 'CHITCHAT', 'yep, confirmed. thanks!'),
    (gen_random_uuid(), 'CHITCHAT', 'right, haha'),
    (gen_random_uuid(), 'CHITCHAT', 'what did you have for lunch?'),
    (gen_random_uuid(), 'CHITCHAT', 'nice photo!'),
    (gen_random_uuid(), 'CHITCHAT', 'have a great weekend'),

    -- 한국어 잡담이 12개뿐이라 일정 쪽으로 기울어 있었다. 지금 없는 모양으로 채운다 — 감탄, 공감,
    -- 날씨·드라마 같은 순수 사담, 안부.
    (gen_random_uuid(), 'CHITCHAT', '헐 대박'),
    (gen_random_uuid(), 'CHITCHAT', '그거 진짜 맛있겠다'),
    (gen_random_uuid(), 'CHITCHAT', '저도 그렇게 생각해요'),
    (gen_random_uuid(), 'CHITCHAT', '오늘 날씨 좋네요'),
    (gen_random_uuid(), 'CHITCHAT', '어제 그 드라마 봤어?'),
    (gen_random_uuid(), 'CHITCHAT', '아 맞다 그거 있잖아'),
    (gen_random_uuid(), 'CHITCHAT', '다들 화이팅입니다'),
    (gen_random_uuid(), 'CHITCHAT', '요즘 어떻게 지내세요?')
ON CONFLICT (kind, text) DO NOTHING;

-- "오늘 회의 재밌었어요"처럼 일정과 잡담 사이에 걸친 문장은 **앵커로 넣지 않는다.** 애매한 구간이
-- 실제로 있어야 관문을 둘로 나눈 것이 뜻을 갖는데, 그 대표 문장을 한쪽 본으로 삼으면 그 판정이
-- 자기 자신을 끌어당긴다.
