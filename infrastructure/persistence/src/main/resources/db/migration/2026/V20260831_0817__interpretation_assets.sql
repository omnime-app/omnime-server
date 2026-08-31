-- AI가 사진에서 만든 일정에서 그 사진으로 되돌아갈 수 있게 한다.
--
-- 왜: interpretations는 original_message로 텍스트 근거를 들고 있었지만 이미지 근거는 어디에도 없었다.
-- request 컬럼이 그 자리였는데 V1 이후 아무도 값을 쓰지 않았고, 잡(interpretation_jobs)이 든
-- input_object_keys는 잡에만 있고 해석 결과에는 이어지지 않는다. 그래서 사진으로 만든 제안을
-- 수락하고 나면 원본으로 가는 길이 끊겼다.
--
-- jsonb 컬럼이 아니라 링크 테이블인 이유: 근거는 assets의 실재하는 행을 가리키므로 FK로 지켜야 한다.
-- jsonb 배열에 담으면 자산이 지워져도 죽은 id가 남고, 그걸 알아채는 곳이 응답을 만드는 코드가 된다.
--
-- 묶음(group_id)이 아니라 해석 행마다 붙인다. 같은 입력에서 나온 제안들은 근거도 같지만, 한 건짜리
-- 해석에는 group_id가 아예 없고(NULL) group_id는 어느 테이블의 키도 아니라 FK를 걸 대상이 되지
-- 못한다. 묶음에 걸려면 interpretation_groups 같은 부모 테이블을 새로 만들어야 하고, 그러면 한 건짜리
-- 해석마다 실체 없는 부모 행이 하나씩 생긴다. 행마다 붙이면 한 건짜리와 여러 건짜리가 같은 모양이고
-- 조회는 언제나 조인 하나로 끝난다. 중복되는 행은 입력당 최대 (이미지 3장 × 일정 5건) = 15개다.
CREATE TABLE interpretation_assets (
    interpretation_id UUID     NOT NULL REFERENCES interpretations(id) ON DELETE CASCADE,
    asset_id          UUID     NOT NULL REFERENCES assets(id) ON DELETE CASCADE,
    -- 사용자가 고른 순서. 앱이 한 번에 세 장까지 올리고 그 순서대로 보여 준다.
    position          SMALLINT NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (interpretation_id, asset_id)
);

-- 같은 해석 안에서 자리가 겹치면 순서가 정해지지 않는다.
CREATE UNIQUE INDEX ux_interpretation_assets_position
    ON interpretation_assets(interpretation_id, position);

-- assets 쪽 CASCADE가 이 인덱스로 삭제 대상을 찾는다. 없으면 자산 하나를 지울 때마다 전체 스캔이다.
CREATE INDEX idx_interpretation_assets_asset
    ON interpretation_assets(asset_id);
