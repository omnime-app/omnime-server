-- 변경·취소 제안이 가리키는 확정 일정들. 대상이 하나에서 여럿이 된다.
--
-- "이번 주 회의 전부 4시로"처럼 한 마디가 여러 일정을 가리키는 일은 흔하고, 같은 명령을 대상마다 한 번씩
-- 적용하면 그대로 성립한다 — 변경은 초안이 말한 값만 얹으므로 장소만 바뀐 초안이 시각을 건드리지 않고,
-- 종료 시각을 말해 주지 않은 변경은 대상마다 그 일정의 길이를 지킨다.

-- **후보와 대상은 다른 것이라 테이블을 나눈다.** 후보는 서버가 제시한 것이라 순위와 점수를 갖고, 대상은
-- 실제로 적용될 것이다. interpretation_target_candidates에 플래그 한 칸을 얹어 합치면 "점수는 있는데 안
-- 골린 것"과 "골랐는데 점수가 없는 것"이 같은 줄에 앉는다.
--
-- jsonb 컬럼이 아니라 링크 행인 이유는 후보·자산 링크와 같다. 일정이 지워진 뒤에도 죽은 id가 남으면
-- 없는 일정을 고치려 드는 제안이 된다. FK가 그것을 알아서 막는다.
CREATE TABLE interpretation_targets (
    interpretation_id UUID NOT NULL REFERENCES interpretations(id) ON DELETE CASCADE,
    schedule_id       UUID NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    -- 사용자가 고른 순서. 실패한 대상을 되짚어 보여줄 때 화면에 보이던 차례를 그대로 쓴다.
    position          SMALLINT NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (interpretation_id, schedule_id)
);

-- 이미 대상이 정해진 제안을 새 테이블로 옮긴다. 옮기지 않으면 지금 인박스에 있는 변경·취소 제안이
-- 전부 "대상을 모른다"가 되어 수락이 거절된다.
INSERT INTO interpretation_targets (interpretation_id, schedule_id, position)
SELECT id, target_schedule_id, 0
FROM interpretations
WHERE target_schedule_id IS NOT NULL;

-- **옛 컬럼을 지운다.** 두 표현이 남으면 반드시 한쪽만 고쳐진다 — 대상을 여럿 고른 수락이 컬럼에는 첫
-- 하나만 적고, 다음에 그 컬럼을 읽는 코드가 나머지를 못 본 채로 동작한다.
ALTER TABLE interpretations
    DROP COLUMN target_schedule_id;

-- 여는 질의는 "이 제안의 대상 전부"와 "이 제안들의 대상 전부" 둘뿐이고, 기본키의 앞 컬럼이 그대로
-- 쓰인다. 대상으로 되짚는 조회는 없어 추가 인덱스를 만들지 않는다.
