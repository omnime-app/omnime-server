-- AI 제안(AI Inbox)을 실제로 저장한다. V1이 자리만 잡아 둔 interpretations 테이블을 그대로 채운다 --
-- schedules.interpretation_id 가 이 테이블을 참조하므로 새 테이블을 만들지 않는다.
--
-- 제안 내용은 JSONB(result)가 아니라 컬럼으로 편다. 목록·수락 경로가 전부 이 값들을 읽고, 이 저장소의
-- 다른 어댑터도 JSONB를 매핑하지 않는다. model/prompt_version/request/result는 아직 쓰지 않으므로
-- 남겨 두되, 저장 경로가 값을 넣지 않으므로 request의 NOT NULL만 푼다.
ALTER TABLE interpretations
    ALTER COLUMN request DROP NOT NULL,
    ADD COLUMN type                 VARCHAR(32) NOT NULL DEFAULT 'CREATE',
    ADD COLUMN original_message     TEXT,
    ADD COLUMN proposed_title       VARCHAR(255),
    ADD COLUMN proposed_description TEXT,
    ADD COLUMN proposed_start_at    TIMESTAMPTZ,
    ADD COLUMN proposed_end_at      TIMESTAMPTZ,
    ADD COLUMN proposed_all_day     BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN proposed_location    VARCHAR(255),
    ADD COLUMN proposed_category_id UUID REFERENCES schedule_categories(id) ON DELETE SET NULL;

UPDATE interpretations SET confidence = 0 WHERE confidence IS NULL;
ALTER TABLE interpretations ALTER COLUMN confidence SET NOT NULL;

-- 인박스는 상태별 최신순으로만 읽는다.
CREATE INDEX idx_interpretations_user_status_created_at
    ON interpretations(user_id, status, created_at DESC);
