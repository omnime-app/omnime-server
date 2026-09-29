-- 변경 제안이 정해진 대상에서 **왜 애매한지**(2026-09-29 기획 "일정 변경 규칙 정하기"). review_reason이 CHANGE_UNCLEAR일 때만
-- 있다. review_reason은 이미 나가 있는 앱이 읽으므로 까닭마다 값을 쪼개지 않고 칸 하나를 따로 둔다 — target_not_found_reason과
-- 같은 꼴이다.
--   END_BEFORE_START / SERIES_DATE_FIXED / OCCURRENCE_COLLIDES / ANNIVERSARY_TIME / MULTI_DAY_ALL_DAY_TIME / NO_TIME_GIVEN
-- 지금까지 쌓인 행은 비어 있다.
ALTER TABLE interpretations
    ADD COLUMN change_unclear_reason VARCHAR(32);
