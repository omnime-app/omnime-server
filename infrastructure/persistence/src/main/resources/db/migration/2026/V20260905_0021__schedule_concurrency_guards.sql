-- 같은 행을 동시에 만지는 요청을 DB가 판정하게 만든다. 두 가지다.
--
-- (1) schedules.version — 일정 부분 수정은 바꾸지 않는 필드를 알아야 해서 한 문장으로 줄일 수 없는
--     읽기·수정·쓰기다. 버전이 없으면 두 요청이 각자 읽은 옛 값으로 서로를 덮어써서, 둘 다 200을
--     받고도 한쪽의 수정이 사라진다. 버전이 붙으면 UPDATE가 "내가 읽은 그 버전"에만 닿는다.
--     NOT NULL DEFAULT 0이라 기존 행도 그대로 쓸 수 있다.
--
-- (2) schedule_categories의 자리 번호 — 사용자당 20개 상한을 애플리케이션이 세는 것으로 지키면
--     동시에 들어온 요청들이 모두 같은 개수를 보고 모두 저장한다. sort_order를 0..19의 자리 번호로
--     쓰고 (user_id, sort_order)에 유니크를 걸면, 자리가 20개뿐이라 행도 20개를 넘을 수 없다.
ALTER TABLE schedules ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- 유니크를 걸기 전에 **이미 있는 중복부터 없앤다.** 지금까지 sort_order는 "만들 때의 개수"였고,
-- 가운데를 지우면 다음 생성이 이미 쓰이는 번호를 집었다 — 그래서 중복이 남아 있을 수 있고, 그 상태로
-- 제약을 걸면 마이그레이션 자체가 적용되지 않는다.
--
-- 다시 매기는 순서는 지금 보이는 순서 그대로다(sort_order, created_at). 목록 정렬이 그 두 값을 쓰므로
-- 화면에서 카테고리가 뒤바뀌지 않는다.
WITH renumbered AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY sort_order, created_at, id) - 1 AS slot
      FROM schedule_categories
)
UPDATE schedule_categories c
   SET sort_order = r.slot
  FROM renumbered r
 WHERE c.id = r.id AND c.sort_order <> r.slot;

ALTER TABLE schedule_categories ADD CONSTRAINT uq_schedule_categories_user_slot UNIQUE (user_id, sort_order);

-- 자리 번호의 상한. NOT VALID인 이유는 상한을 넘겨 만들어진 행이 이미 있을 수 있기 때문이다 —
-- 그것들은 그대로 두고 앞으로 들어오는 행만 막는다. 지난 데이터를 이 마이그레이션이 조용히 지우는
-- 것보다, 상한이 지금부터 성립하는 편이 낫다.
ALTER TABLE schedule_categories
    ADD CONSTRAINT ck_schedule_categories_slot_range CHECK (sort_order >= 0 AND sort_order < 20) NOT VALID;
