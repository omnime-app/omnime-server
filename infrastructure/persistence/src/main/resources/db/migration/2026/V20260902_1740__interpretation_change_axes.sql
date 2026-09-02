-- 변경 제안이 무엇을 바꾸려는지를 네 칸으로 가른다.
--
-- 사용자가 아는 것이 네 가지이기 때문이다. 날짜와 시각을 둘 다 말했으면 proposed_start_at,
-- 날짜만 절대로 말했으면 proposed_date, 날짜를 상대로 말했으면 proposed_date_shift_days,
-- 시각만 말했으면 proposed_time_of_day다. 빈 칸은 "모른다"가 아니라 "안 바뀐다"는 뜻이고,
-- 그 값을 아는 것은 반영 시점에 읽는 대상 일정 자신이다.
--
-- proposed_new_date를 이름만 바꾸지 않고 두 칸을 더하는 이유는 상대 이동을 절대 날짜로 접을 수
-- 없기 때문이다. "내일 일정 전부 열흘 뒤로"에서 절대 날짜는 대상 전부를 같은 날로 몰아 버리지만,
-- 상대 이동은 대상마다 제 날짜에 더해 서로의 간격을 지킨다. 시각만 바꾸는 축도 마찬가지로,
-- 없으면 "발표 준비 3시로 옮겨줘"가 대상의 날짜를 몰라 통째로 버려진다.
ALTER TABLE interpretations
    RENAME COLUMN proposed_new_date TO proposed_date;

ALTER TABLE interpretations
    ADD COLUMN proposed_date_shift_days INTEGER,
    ADD COLUMN proposed_time_of_day TIME;

-- 종일 여부도 "안 바뀜"을 표현할 수 있어야 한다. 변경 제안에서 false는 "종일이 아닌 것으로
-- 바꿔라"라는 지시인데, NOT NULL이면 아무 말도 하지 않은 제안과 구분되지 않는다.
-- 기존 행은 전부 그 시절의 실제 값이므로 그대로 둔다.
ALTER TABLE interpretations
    ALTER COLUMN proposed_all_day DROP NOT NULL;

COMMENT ON COLUMN interpretations.proposed_date IS
    '날짜만 말한 변경이 옮겨 갈 절대 날짜. 시각은 대상 일정의 것을 유지한다.';
COMMENT ON COLUMN interpretations.proposed_date_shift_days IS
    '상대로 말한 이동 일수. 음수는 앞당김. 대상마다 제 날짜에 더하므로 여러 건을 함께 옮길 때 쓴다.';
COMMENT ON COLUMN interpretations.proposed_time_of_day IS
    '시각만 말한 변경의 새 시각. 날짜는 대상 일정의 것을 유지한다.';
COMMENT ON COLUMN interpretations.proposed_all_day IS
    '생성이면 종일 여부, 변경이면 종일로/에서 전환하라는 지시. NULL은 안 바뀐다는 뜻이다.';
