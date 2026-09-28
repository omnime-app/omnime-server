-- AI 대화의 기다리는 묶음. status에 WAITING이 더해진다(칸은 VARCHAR이고 CHECK이 없어 칸 자체는 바꾸지 않는다).
--
-- 한 사람의 대화 요청(앱에서 보낸 해석 — 공유하기·메신저·분석·다시 보내기는 빼고)은 하나씩, 보낸 차례로 읽힌다. 앞의 것을
-- 읽는 동안 보낸 말은 따로 읽히지 않고 WAITING 묶음에 모였다가, 앞의 것이 끝나면 묶음째 PENDING이 되어 한 번에 읽힌다 —
-- 모델 호출 한 번, 한도 한 칸(묶음이 생길 때 charged_at이 찍힌다). WAITING은 queued_at이 비어 있어 큐·시간 예산·복구 스윕의
-- 되살리기가 집지 않는다.
--
-- 질의는 둘이다. 보낼 때마다 그 사람의 WAITING 묶음을 줄 선 차례(charged_at)로 읽고, 앞에서 도는 대화 요청(PENDING·RUNNING)이
-- 있는지 본다. 복구 스윕은 1분마다 WAITING만 남은 사람을 찾는다. 셋 다 "아직 안 끝난 것"만 보므로 부분 인덱스로 두어 표가
-- 쌓여도 인덱스는 그만큼만 커진다.
CREATE INDEX idx_interpretation_jobs_waiting
    ON interpretation_jobs (user_id, charged_at)
    WHERE status = 'WAITING';

CREATE INDEX idx_interpretation_jobs_in_flight_user
    ON interpretation_jobs (user_id)
    WHERE status IN ('PENDING', 'RUNNING');
