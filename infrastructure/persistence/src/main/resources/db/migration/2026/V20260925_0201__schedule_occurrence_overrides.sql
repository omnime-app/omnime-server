-- 반복 계열의 회차 예외 — "이번 회차만" 지우기·옮기기·이름/장소 바꾸기.
--
-- 계열은 schedules 한 행 그대로 두고 예외만 따로 든다. 키는 원래 날짜(occurrence_date, 사용자 시간대)다 — 옮겨도
-- 같은 회차이고, 완료 기록(schedule_completions)도 원래 날짜로 남는다.
--
-- 봉인 칸(title_enc, location_enc)에는 색인도 CHECK도 걸지 않는다(V20260922_1150과 같은 까닭 — 같은 글도 잠글 때마다
-- 암호문이 달라 견줄 수 없다). user_id에 외래 키를 걸지 않는다: 사용자가 지워지면 일정이 지워지고, 일정의
-- ON DELETE CASCADE가 예외를 지운다. 되채움은 없다 — 이 표가 생기기 전에는 예외를 만들 길이 없었다.
CREATE TABLE schedule_occurrence_overrides (
    schedule_id     UUID        NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    -- 원래 회차가 시작하는 날(사용자 시간대).
    occurrence_date DATE        NOT NULL,
    -- 조회 색인용. 일정의 주인과 같고 바뀌지 않는다.
    user_id         UUID        NOT NULL,
    cancelled       BOOLEAN     NOT NULL DEFAULT FALSE,
    -- 옮긴 회차의 시작(순간). NULL이면 옮기지 않았다.
    start_at        TIMESTAMPTZ,
    end_at          TIMESTAMPTZ,
    -- 옮길 때만. start_at과 짝이다.
    all_day         BOOLEAN,
    -- 이 회차만의 이름(봉인). NULL이면 계열의 것.
    title_enc       BYTEA,
    -- 이 회차만의 장소(봉인). 빈 글이면 "이 회차는 장소 없음".
    location_enc    BYTEA,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (schedule_id, occurrence_date),
    -- 지운 회차는 다른 칸을 갖지 않는다.
    CONSTRAINT ck_occurrence_override_cancelled_bare CHECK (NOT cancelled OR
        (start_at IS NULL AND end_at IS NULL AND all_day IS NULL AND title_enc IS NULL AND location_enc IS NULL)),
    -- 지우지 않은 예외는 무엇이든 하나는 바꾼다(빈 예외 행 금지).
    CONSTRAINT ck_occurrence_override_changes CHECK (cancelled OR start_at IS NOT NULL
        OR title_enc IS NOT NULL OR location_enc IS NOT NULL),
    -- 시각은 짝으로: 시작·종일은 함께, 끝은 시작이 있을 때만, 종일이 아니면 끝이 있고, 끝 >= 시작.
    CONSTRAINT ck_occurrence_override_time CHECK ((start_at IS NULL) = (all_day IS NULL)
        AND (end_at IS NULL OR start_at IS NOT NULL)
        AND (start_at IS NULL OR all_day OR end_at IS NOT NULL)
        AND (end_at IS NULL OR end_at >= start_at))
);

-- "기간 밖 계열에서 기간 안으로 옮겨 온 회차"를 찾는 보조 조회(/range, /occurrences, 대상 찾기).
CREATE INDEX idx_occurrence_overrides_user_moved
    ON schedule_occurrence_overrides (user_id, start_at) WHERE start_at IS NOT NULL;
