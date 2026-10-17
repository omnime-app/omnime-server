-- 새 일정 제안마다 미리 골라 둔 사용자 종류(2026-10-16). 제안이 만들어질 때 한 번 정해 적고, 그 뒤로는 그대로 보여 준다 — 예전에는
-- 그릴 때마다 규칙으로 다시 골랐다. 고르는 것은 Jev(보기 고르기 모델)이고, 그 유형의 종류가 하나뿐이면 묻지 않고 그것이다.
--
-- category_id가 비어 있으면 "물었지만 맞는 종류가 없었다" 또는 "그 종류가 지워졌다"다. 둘 다 추천 없음이고 다시 고르지 않는다
-- (사용자 결정: 지워지면 추천 없음). 제안이 지워지면 줄도 지워진다.
CREATE TABLE proposal_category_recommendations (
    interpretation_id  UUID         PRIMARY KEY REFERENCES interpretations(id) ON DELETE CASCADE,
    category_id        UUID         REFERENCES schedule_categories(id) ON DELETE SET NULL,
    confidence         REAL         NOT NULL CHECK (confidence >= 0 AND confidence <= 1),
    -- 물은 질문 글의 판. 하나뿐이라 묻지 않았으면 비어 있다.
    prompt_version     VARCHAR(64),
    recommended_at     TIMESTAMPTZ  NOT NULL
);
