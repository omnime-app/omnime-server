-- 말한 기간 안에 아무것도 없어 앞뒤로 넓혀 본 끝에 찾은 "비슷한 일정"인지.
--
-- "내일 발표 준비"라고 했는데 실제로는 모레인 경우를 건지려고 기간을 앞뒤 며칠(설정 widen-days)로 넓혀 한 번 더
-- 본다. 넓혀서 찾은 것은 사용자가 말한 날이 아니라 대상으로 정하지 않고 비슷한 일정(weak 후보)으로만 내민다.
-- 앱은 이 깃발로 "그날은 없고, 가까운 날에 비슷한 일정이 있어요"라고 말한다. 기존 행은 넓혀 본 적이 없다.
ALTER TABLE interpretations
    ADD COLUMN target_search_widened BOOLEAN NOT NULL DEFAULT FALSE;
