-- 운영 사본 연습 ④ — 옮긴 "뒤" 갈래별 수 세기. 04-check.sh가 이름표가 before가 아니면 이것을 돌린다(before는 counts.sql).
-- 줄마다 "갈래 | 무엇 | 수". 이름은 counts.sql의 같은 뜻 줄과 같게 쓰고 끝에 " (after)"를 붙여 두 결과 파일을 줄끼리 견준다.
-- 옛 칸·표는 옮긴 뒤 없으므로 이 파일은 새 표로만 센다(옮기기 전 사본에서는 돌지 않는다).

-- ============================================================ A. 근무 시간대·근무표 규칙(V20261101_1010)
SELECT 'A', 'personal shift types (category_shift_types) (after)', COUNT(*) FROM shift_types WHERE category_id IS NOT NULL;
SELECT 'A', 'roster shift types in rules JSON (after)', COUNT(*) FROM shift_types WHERE roster_id IS NOT NULL;
SELECT 'A', 'roster positions in rules JSON (after)', COUNT(*) FROM roster_positions;
SELECT 'A', 'roster base demands in rules JSON (after)', COUNT(*) FROM roster_base_demands;
SELECT 'A', 'roster conditions in rules JSON (after)', COUNT(*) FROM roster_conditions;
SELECT 'A', 'roster pairs in rules JSON (after)', COUNT(*) FROM roster_pairs;
SELECT 'A', 'roster member position ids (after)', COUNT(*) FROM roster_member_positions;
SELECT 'A', 'roster day demands (after)', COUNT(*) FROM roster_day_demands;
SELECT 'A', 'shift type history (new, 0 right after the migration)', COUNT(*) FROM shift_type_history;
SELECT 'A', 'roster pairs whose member was already purged (SET NULL)', COUNT(*) FROM roster_pairs
 WHERE first_user_id IS NULL OR second_user_id IS NULL;
