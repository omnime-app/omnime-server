-- 공휴일을 "연도가 달라져도 그대로인 규칙"과 "그 해에만 정해지는 사실"로 가른다.
--
-- 지금까지는 둘이 한 표에 섞여 있었고, 그래서 표에 행이 있다는 것과 그 해를 안다는 것을 구별할 수
-- 없었다. 시드가 넣은 168행(양력 고정 8개 × 2020~2040)은 완전한 한 해처럼 보이지만 설날도 추석도
-- 대체공휴일도 없다. 앱은 그것을 완전한 답으로 받아 그린다.
--
-- KASI 특일 정보를 직접 물어본 결과 **2004~2028년만 답한다**(그 밖은 resultCode 00에 0건). 그래서
-- 규칙표가 실제로 일하는 구간은 그 위아래이고, 그 사이는 출처가 채운다.

-- 양력 고정 공휴일의 규칙. 한 행이 여러 해를 덮는다.
--
-- **유효 구간이 이 표의 핵심이다.** "연도가 달라져도 안 바뀌는 공휴일"이 실은 바뀐다 — 식목일은
-- 2006년에 빠졌고, 제헌절은 2008년에 빠졌다가 2026년에 돌아왔고, 한글날은 1991~2012년에 공휴일이
-- 아니었다. 구간이 없으면 과거 달력이 자신 있게 거짓말한다.
CREATE TABLE holiday_rules (
    id        UUID PRIMARY KEY,
    country   VARCHAR(2)  NOT NULL,
    -- KASI가 쓰는 이름으로 통일한다. 출처가 시기마다 다르게 부르는 것은 어댑터가 정규화한다
    -- ('신정' -> '1월1일', '석가탄신일' -> '부처님오신날').
    name      VARCHAR(64) NOT NULL,
    month     INTEGER     NOT NULL CHECK (month BETWEEN 1 AND 12),
    day       INTEGER     NOT NULL CHECK (day BETWEEN 1 AND 31),
    from_year INTEGER     NOT NULL,
    -- NULL이면 아직 유효하다.
    to_year   INTEGER,
    CHECK (to_year IS NULL OR to_year >= from_year),
    -- 한 공휴일이 폐지·재지정으로 여러 구간을 가질 수 있어 이름만으로는 잡히지 않는다.
    UNIQUE (country, name, from_year)
);

CREATE INDEX idx_holiday_rules_country ON holiday_rules(country);

-- **음력 기반은 여기 없다.** 규칙(음 1/1, 음 8/15, 음 4/8)은 안정적이지만 양력 환산을 우리가 하면
-- 안 된다 — 한국 음력은 KST 삭(朔) 기준이라 중국 농력과 드물게 하루 어긋나고, 하루 밀린 설날은 빈
-- 달력보다 나쁘다. 대체공휴일과 임시공휴일, 선거일도 같은 이유로 출처만 안다.
--
-- 하한이 2004인 것은 그 아래를 확인하지 않았기 때문이다. KASI가 답하지 않고 우리도 근거가 없으므로
-- 2003년 이하는 규칙으로도 답하지 않는다.
INSERT INTO holiday_rules (id, country, name, month, day, from_year, to_year) VALUES
    (gen_random_uuid(), 'KR', '1월1일',    1,  1,  2004, NULL),
    (gen_random_uuid(), 'KR', '삼일절',    3,  1,  2004, NULL),
    (gen_random_uuid(), 'KR', '어린이날',  5,  5,  2004, NULL),
    (gen_random_uuid(), 'KR', '현충일',    6,  6,  2004, NULL),
    (gen_random_uuid(), 'KR', '광복절',    8,  15, 2004, NULL),
    (gen_random_uuid(), 'KR', '개천절',    10, 3,  2004, NULL),
    (gen_random_uuid(), 'KR', '기독탄신일', 12, 25, 2004, NULL),
    -- 2005년까지만 공휴일이었다. KASI도 2004~2005년에만 준다.
    (gen_random_uuid(), 'KR', '식목일',    4,  5,  2004, 2005),
    -- 2007년까지, 그리고 2026년부터. KASI 응답이 그대로 그렇다.
    (gen_random_uuid(), 'KR', '제헌절',    7,  17, 2004, 2007),
    (gen_random_uuid(), 'KR', '제헌절',    7,  17, 2026, NULL),
    -- 1991~2012년은 공휴일이 아니었다. KASI도 2013년부터 준다.
    (gen_random_uuid(), 'KR', '한글날',    10, 9,  2013, NULL),
    -- KASI가 2026년부터 준다. 그 이전 응답에는 없다.
    (gen_random_uuid(), 'KR', '노동절',    5,  1,  2026, NULL);

-- 그 해를 어디까지 아는가. **holidays의 행 수로는 유추할 수 없다** — 출처가 모르는 해와 호출이
-- 실패한 해가 표에서 똑같이 0행이기 때문이다. 물었다는 사실 자체를 적어야 그 둘이 갈린다.
CREATE TABLE holiday_year_coverage (
    country   VARCHAR(2)  NOT NULL,
    year      INTEGER     NOT NULL,
    -- CONFIRMED   : 출처가 그 해를 답했다
    -- UNAVAILABLE : 물었으나 출처가 그 해를 모른다고 했다
    status    VARCHAR(16) NOT NULL,
    -- 언제 물었나. **미래의 UNAVAILABLE은 다시 물어야 한다** — KASI는 해가 갈수록 앞을 늘려서,
    -- 지금 2028까지 알고 2029는 모른다. 반대로 과거의 UNAVAILABLE은 다시 물을 이유가 없다.
    asked_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (country, year)
);

-- 시드가 넣은 168행을 지운다. 이제 규칙표가 그 일을 하고, 규칙표는 유효 구간을 알기 때문에
-- 2006년 식목일이나 2029년 제헌절 같은 것을 이 표보다 정확히 안다.
--
-- 출처 칸을 두어 가르지 않는다. 이 표에 들어오는 경로가 이제 출처 하나뿐이라 값이 하나인 칸이
-- 되고, 그 칸으로 지울 행을 고르려면 먼저 기존 행에 값을 채워 넣어야 해서 문제가 한 겹 돌아온다.
-- 대신 시드가 넣을 수 있었던 이름으로 특정한다 — 시드는 대체공휴일도 음력 공휴일도 넣은 적이 없다.
--
-- KASI가 채운 2026~2027년의 같은 이름 행도 함께 지워진다. 그래도 되는 이유는 커버리지가 비어 있어
-- 백필이 그 해를 다시 물어 채우고, 그 사이에는 규칙표가 답하기 때문이다 — 오히려 규칙표 쪽이
-- 제헌절과 노동절을 알아서 지금 시드보다 정확하다.
DELETE FROM holidays
WHERE country = 'KR'
  AND substitute = FALSE
  AND name IN ('1월1일', '3·1절', '삼일절', '어린이날', '현충일', '광복절', '개천절', '한글날', '기독탄신일');
