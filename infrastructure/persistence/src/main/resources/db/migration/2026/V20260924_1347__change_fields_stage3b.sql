-- 변경 제안의 새 칸(3단계 3-3·3-6).
--
-- 분 단위 이동: "30분 뒤로"는 날짜도 시각도 아닌, 대상의 지금 시각에 더하라는 말이라 기존 네 칸에 담기지 않는다.
-- 음수는 앞당김. 반영하는 순간 대상의 시각에 실제로 흐른 분만큼 더한다.
ALTER TABLE interpretations
    ADD COLUMN proposed_time_shift_minutes INTEGER,
    -- 변경이 바꿀 새 제목. proposed_title_enc는 "가리키던 이름"이라 섞으면 찾는 말이 제목을 덮는다. 봉인한다.
    ADD COLUMN proposed_new_title_enc BYTEA,
    -- 모델이 말한 종류 이름을 사용자 목록에서 못 맞췄을 때 그 이름. 맞춘 종류는 proposed_category_id에 든다. 봉인한다.
    ADD COLUMN proposed_category_miss_enc BYTEA,
    -- "그거·방금 만든 일정"으로 가리킨 제안에서 서버가 무엇을 보고 대상을 골랐는지(RECENT_AI | RECENT_EDIT).
    ADD COLUMN target_picked_by VARCHAR(16);

-- 보낸 앱이 제목·종류를 바꾸는 제안을 그릴 줄 아는가. 옛 앱은 보내지 않아 거짓이고, 그 요청에서는 두 칸을 뺀다.
ALTER TABLE interpretation_jobs
    ADD COLUMN accepts_renames BOOLEAN NOT NULL DEFAULT FALSE;

-- "최근에 만들거나 고친 일정"을 사람마다 최근 순으로 읽는다. updated_at은 이 변경부터 고칠 때마다 올라간다
-- (그 전에 고친 행은 만든 때에 머문다).
CREATE INDEX idx_schedules_user_updated_at ON schedules (user_id, updated_at DESC);
