-- 일정의 수정 기록(기획 2026-10-09). 공유 일정·모임 일정에서 누가 언제 무엇을 무엇에서 무엇으로 바꿨는지 한 줄씩 남긴다. 저장한 수정
-- 하나가 한 줄이다. schedules.updated_by·content_updated_at(마지막 수정)은 그대로 둔다 — 상세의 "마지막 수정" 줄과 버전 충돌 안내가 쓴다.
--
-- 기록은 일정이 있는 동안 남고 일정과 함께 지워진다(ON DELETE CASCADE). editor_id에는 외래 키를 걸지 않는다 — 탈퇴해도 기록은 남는다
-- (updated_by와 같다).
--
-- 이 표가 생기기 전의 일정에는 줄이 없다. 조회가 마지막 수정을 한 줄로 지어 낸다(저장하지 않는다).
CREATE TABLE schedule_edit_history (
    id          UUID        PRIMARY KEY,
    schedule_id UUID        NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    editor_id   UUID        NOT NULL,
    kind        VARCHAR(16) NOT NULL CHECK (kind IN ('CREATED', 'EDITED')),
    -- 바뀐 칸 [{field, before, after}]의 JSON을 잠근 것(DataCipher). 제목·장소·하위 작업 이름이 들어 있어 일정의 글처럼 평문으로
    -- 두지 않는다. 메모는 바뀌었다는 것만 적고 글은 남기지 않는다. 만든 줄은 빈 배열을 잠근 것이다.
    changes_enc BYTEA       NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL
);

-- 한 일정의 기록을 새것부터 읽는다.
CREATE INDEX idx_schedule_edit_history_schedule ON schedule_edit_history (schedule_id, created_at DESC, id DESC);
