-- AI가 읽어낸 일정의 성격과, 확정 일정이 이미 들고 있던 반복 상세를 제안에도 둔다.
--
-- 성격(kind)은 카테고리가 아니다. 모델에게 사용자의 카테고리 목록을 보여 주고 고르게 하면 지시문
-- 접두어가 사람마다 달라져 프롬프트 캐싱을 통째로 못 탄다. 낱말 다섯은 고정이라 캐시에 들고, 그
-- 다섯 중 하나를 사용자의 카테고리로 옮기는 일은 목록을 실제로 들고 있는 서버가 한다.
--
-- CHECK을 걸지 않는다. 열거형 밖의 값이 와도 조회가 죽지 않게 읽는 쪽이 PLAIN으로 떨어뜨리는데,
-- 여기서 INSERT를 막으면 낱말 하나 때문에 해석 전체가 실패한다. 반대로 recurrence 컬럼에도
-- CHECK이 없다 — 같은 까닭이다.
--
-- 반복 상세 둘은 schedules의 같은 칸과 모양을 맞춘다(V20260921_2030, V20260921_2130). 수락하면
-- 그대로 옮겨 실리는 값이라, 보관하는 모양이 다르면 옮기는 자리에서 한 번 더 번역해야 한다.
ALTER TABLE interpretations
    ADD COLUMN proposed_kind VARCHAR(16),
    ADD COLUMN proposed_recurrence_weekdays VARCHAR(16)
        CHECK (proposed_recurrence_weekdays IS NULL OR proposed_recurrence_weekdays ~ '^[1-7](,[1-7])*$'),
    ADD COLUMN proposed_anniversary_since_year INTEGER
        CHECK (proposed_anniversary_since_year IS NULL OR proposed_anniversary_since_year BETWEEN 1900 AND 2999);
