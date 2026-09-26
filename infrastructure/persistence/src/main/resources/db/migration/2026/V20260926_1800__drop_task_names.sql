-- 작업(TASK)을 할 일(TODO)에 합친 것을 이름까지 마친다(2026-09-26 사용자 결정 — 옛 앱 호환은 두지 않는다).
-- 코드에서 TASK·NOT_A_TASK·NO_TASK_CATEGORY가 없어져, 쌓여 있는 값을 새 이름으로 옮기지 않으면 읽을 때 죽는다.
UPDATE interpretations SET proposed_kind = 'TODO' WHERE proposed_kind = 'TASK';
UPDATE interpretations SET target_not_found_reason = 'NOT_A_TODO' WHERE target_not_found_reason = 'NOT_A_TASK';
UPDATE interpretation_jobs SET failure_reason = 'NO_TODO_CATEGORY' WHERE failure_reason = 'NO_TASK_CATEGORY';
