-- 개인 근무 PR2: 근무 종류의 근무 시간대와 근무 일정 칸(설계: 개인 근무 서버 설계 2026-10-31 2-2·2-3).
--
-- category_shift_types  근무 종류(성격 SHIFT)의 근무 시간대(D 데이 07:00~15:00). 모양은 모임 근무 시간대와 같다 — 끝이 시작보다
--                       이르면 다음 날 끝난다. jsonb가 아니라 표인 까닭: 일정이 시간대 하나를 외래 키로 가리켜야 같은 날 같은
--                       시간대 유니크를 DB가 지킬 수 있다. 종류당 6개는 코드 상수(ReplaceCategoryShiftTypes.MAX_SHIFT_TYPES)다.
--                       시간대를 지우면 행을 실제로 지운다 — 일정 데이터가 아니라 종류의 설정이다. 종류를 지우면 함께 지워진다.
--                       이름·약칭은 평문이다(종류 이름·모임 근무 이름처럼 역할 이름). 근무에서 다른 성격으로 바꾼 종류의 행은
--                       지우지 않는다 — 숨길 뿐이고 다시 근무로 바꾸면 돌아온다.
--                       약칭 유니크는 지연 검사다 — 목록 통째 저장이 D↔N처럼 약칭을 맞바꾸는 도중에 걸리지 않게.
-- schedules.shift_*     개인 근무. 넣을 때 고른 시간대(shift_type_id)와 그때의 약칭·이름·색을 값으로 복사한다 — 시간대를 나중에
--                       고쳐도 지난 근무는 그대로이고, 시간대를 지우면 id만 비고("근무 · N" 그대로) 복사값은 남는다(SET NULL).
--                       shift_date는 근무 날 = 시작 시각을 그 일정의 시간대로 읽은 날짜. 서버가 센다(앱이 보내지 않는다).
--                       곁 표가 아니라 일정 표에 두는 까닭: 달력 목록(/range)에 조인을 늘리지 않고, 유니크가 deleted_at과 같은
--                       표에 있어야 지움 표시와 함께 풀린다.
-- ux_schedules_shift_day 같은 날 같은 시간대는 하나(Q2). 지운 일정은 빠진다 — 지운 근무와 같은 날 같은 시간대를 다시 넣을 수 있다.
--                       다른 시간대면 같은 날 여럿이어도 된다(화면 Q4). 시간대 id가 종류(곧 사람)를 정하므로 user_id는 열쇠에 없다.
-- schedules.overtime_*  근무의 연장(연장 기획 2026-10-31 Q6 ①, 칸만 — 남기는 끝점·알림·합계는 다음 PR). 길이는 분(1~720), 붙는 쪽은
--                       근무 끝 뒤(AFTER) 또는 시작 전(BEFORE, 조기 출근). 시각을 두지 않는다 — 근무 끝(시작)에서 이어 그린다.
--                       메모는 사용자가 적은 글이라 제목·메모처럼 잠가 둔다(_enc, 길이는 코드가 200자로 막는다).
--                       개인 근무(복사값이 있는 일정)에만 둔다. 시간대 id가 아니라 약칭으로 거는 까닭: 시간대를 지우면 id가
--                       SET NULL로 비는데, 그때 이 검사에 걸리면 시간대 지우기가 실패한다.
CREATE TABLE category_shift_types (
    id            UUID PRIMARY KEY,
    category_id   UUID        NOT NULL REFERENCES schedule_categories (id) ON DELETE CASCADE,
    name          VARCHAR(20) NOT NULL,
    code          VARCHAR(3)  NOT NULL,
    start_time    TIME        NOT NULL,
    end_time      TIME        NOT NULL,
    break_minutes INT         NOT NULL CHECK (break_minutes >= 0),
    night         BOOLEAN     NOT NULL,
    color         VARCHAR(16),
    sort_order    INT         NOT NULL CHECK (sort_order >= 0),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_category_shift_types_time CHECK (start_time <> end_time),
    CONSTRAINT uq_category_shift_types_code UNIQUE (category_id, code) DEFERRABLE INITIALLY DEFERRED
);

CREATE INDEX idx_category_shift_types_category ON category_shift_types (category_id, sort_order);

ALTER TABLE schedules
    ADD COLUMN shift_type_id UUID REFERENCES category_shift_types (id) ON DELETE SET NULL,
    ADD COLUMN shift_code    VARCHAR(3),
    ADD COLUMN shift_name    VARCHAR(20),
    ADD COLUMN shift_color   VARCHAR(16),
    ADD COLUMN shift_date    DATE,
    ADD COLUMN overtime_minutes  INT,
    ADD COLUMN overtime_side     VARCHAR(8),
    ADD COLUMN overtime_note_enc BYTEA,
    -- 복사값과 근무 날은 함께 있거나 함께 없다. 시간대 id는 복사값이 있을 때만 있다(지우면 id만 빈다).
    ADD CONSTRAINT ck_schedules_personal_shift
        CHECK ((shift_code IS NULL) = (shift_date IS NULL) AND (shift_type_id IS NULL OR shift_code IS NOT NULL)),
    ADD CONSTRAINT ck_schedules_overtime_minutes
        CHECK (overtime_minutes IS NULL OR overtime_minutes BETWEEN 1 AND 720),
    ADD CONSTRAINT ck_schedules_overtime_side
        CHECK ((overtime_minutes IS NULL) = (overtime_side IS NULL)
               AND (overtime_side IS NULL OR overtime_side IN ('BEFORE', 'AFTER'))),
    ADD CONSTRAINT ck_schedules_overtime_note
        CHECK (overtime_note_enc IS NULL OR overtime_minutes IS NOT NULL),
    ADD CONSTRAINT ck_schedules_overtime_shift_only
        CHECK (overtime_minutes IS NULL OR shift_code IS NOT NULL);

CREATE UNIQUE INDEX ux_schedules_shift_day
    ON schedules (shift_type_id, shift_date)
    WHERE deleted_at IS NULL AND shift_type_id IS NOT NULL;
