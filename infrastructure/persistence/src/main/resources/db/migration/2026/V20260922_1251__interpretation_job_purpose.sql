-- 잡이 **무엇을 하는 잡인지**. 지금까지는 전부 "해석해서 제안을 만든다" 하나였다.
--
-- **처리하는 길은 가르지 않는다.** 워커가 꺼내고, AI를 부르고, 제안을 남기고, 끝났다고 알리는 길은
-- 둘 다 같다 — 다른 것은 어떤 지시문으로 부르느냐와 수락할 때 무엇을 하느냐뿐이고, 그 둘은 이미
-- 조치(type)마다 갈려 있다.
--
-- 이 칸이 따로 필요한 이유는 **지시문을 고르는 자리가 조치보다 앞서기 때문이다.** 조치는 모델이
-- 답한 뒤에 정해지는데, 무엇을 물을지는 그 전에 정해야 한다.
--
-- 기본값을 두지 않는다. 지금까지 쌓인 행은 비어 있고, 읽는 쪽이 비었으면 INTERPRET으로 읽는다 —
-- 기본값을 박으면 나중에 그 값을 바꿀 때 옛 행과 새 행이 구분되지 않는다.
--
-- CHECK을 걸지 않는 까닭은 type·recurrence와 같다. 모르는 값이 와도 읽는 쪽이 INTERPRET으로
-- 떨어뜨리는데, 여기서 INSERT를 막으면 낱말 하나 때문에 요청 전체가 실패한다.
ALTER TABLE interpretation_jobs
    ADD COLUMN purpose VARCHAR(16),
    -- 하위 작업을 나눌 대상. SPLIT_STEPS에만 있다. 일정이 지워지면 잡은 남되 대상은 비워진다 —
    -- 기록은 남기고, 없는 일정을 가리키지는 않는다.
    ADD COLUMN target_schedule_id UUID REFERENCES schedules (id) ON DELETE SET NULL;

-- 제안이 채울 하위 작업. ADD_STEPS에만 있다.
--
-- 줄바꿈으로 잇는다. ScheduleStep의 제목은 한 줄짜리로 다듬어져 저장되므로 구분자가 본문에 섞이지
-- 않고, 배열 타입을 들이는 값보다 싸다 — recurrence_weekdays가 쉼표로 잇는 것과 같은 판단이다.
ALTER TABLE interpretations
    ADD COLUMN proposed_steps_enc BYTEA;
