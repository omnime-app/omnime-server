-- 개인 일정 성격에 근무(SHIFT)를 더하고, 지금 회원 모두에게 기본 종류 ‘근무’를 한 번 넣는다(개인 근무 서버 설계 2026-10-31).
-- 지금 회원에게 종류를 넣는 첫 마이그레이션이다(9-29는 표시만 비웠다).

-- (1) 성격 제약. 있는 값은 건드리지 않는다 — 제약만 넓힌다(9-27 여정과 같은 꼴).
ALTER TABLE schedule_categories DROP CONSTRAINT schedule_categories_type_check;
ALTER TABLE schedule_categories
    ADD CONSTRAINT schedule_categories_type_check
    CHECK (type IN ('PLAIN', 'TODO', 'CHALLENGE', 'ANNIVERSARY', 'ITINERARY', 'SHIFT'));

-- (2) 자리 번호 범위 0~19 → 0~255. 코드 CreateCategory.MAX_SORT_SLOTS(256)와 같은 값이다. 전에는 코드 50·DB 20이라 Plus 30의
-- 21번째가 DB 오류로 떨어졌다. 아래 넣기가 맨 끝 번호(20 이상일 수 있다)를 쓰므로 먼저 넓힌다.
-- NOT VALID는 0905 제약과 같은 까닭이다 — 지난 행은 다시 훑지 않고 앞으로 들어오는 행만 막는다.
ALTER TABLE schedule_categories DROP CONSTRAINT ck_schedule_categories_slot_range;
ALTER TABLE schedule_categories
    ADD CONSTRAINT ck_schedule_categories_slot_range CHECK (sort_order >= 0 AND sort_order < 256) NOT VALID;

-- (3) 지금 회원 모두에게 ‘근무’ 하나.
--   누가: 익명화되기 전의 모든 회원. 탈퇴 유예 중(deleted_at 있음, anonymized_at 없음)인 사람도 받는다 — 돌아오면 다른
--         사람처럼 여섯을 갖는다(Q1 ①).
--   겹침: 이름 ‘근무’가 이미 있으면 넣지 않을 뿐 찾거나 바꾸지 않는다. ON CONFLICT에 대상을 적지 않아 (user_id, name)·
--         (user_id, built_in_key) 두 유니크 모두 조용히 넘긴다 — 배포 중 가입해 시드로 이미 받은 사람도 여기서 건너뛴다.
--   자리: 그 사람 종류의 맨 끝(MAX + 1). 근무 시간대는 비워 둔다(그 표는 다음 PR에서 생긴다).
--   색:   BuiltInCategory.SHIFT·앱 EventCategory.builtIns와 같은 값(ShiftCategoryMigrationTest가 맞대 본다).
-- 값은 모두 이 파일 안에 적혀 있다 — 바깥 파일·변수에서 읽지 않으므로 빈 값으로 이어 갈 자리가 없다.
DO $$
DECLARE
    inserted INT;
    missing  INT;
BEGIN
    INSERT INTO schedule_categories (id, user_id, name, color, type, built_in_key, sort_order, created_at)
    SELECT gen_random_uuid(), u.id, '근무', '#637387', 'SHIFT', 'SHIFT',
           COALESCE((SELECT MAX(c.sort_order) FROM schedule_categories c WHERE c.user_id = u.id), -1) + 1,
           NOW()
      FROM users u
     WHERE u.anonymized_at IS NULL
    ON CONFLICT DO NOTHING;
    GET DIAGNOSTICS inserted = ROW_COUNT;

    -- 확인은 "‘근무’ 이름의 종류가 없는 회원 = 0" 하나로 한다. 넣은 수를 대상 수와 맞대면 배포 중 동시 가입(시드로 이미
    -- 받음) 때문에 1이 어긋날 수 있다. 어긋나면 트랜잭션째 되돌린다.
    SELECT COUNT(*) INTO missing
      FROM users u
     WHERE u.anonymized_at IS NULL
       AND NOT EXISTS (SELECT 1 FROM schedule_categories c WHERE c.user_id = u.id AND c.name = '근무');

    RAISE NOTICE 'shift category: inserted %, missing %', inserted, missing;
    IF missing IS NULL OR missing <> 0 THEN
        RAISE EXCEPTION 'shift category insert left % member(s) without 근무 (inserted %)', missing, inserted;
    END IF;
END $$;
