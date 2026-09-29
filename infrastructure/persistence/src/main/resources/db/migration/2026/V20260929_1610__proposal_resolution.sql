-- 제안이 **언제** 정해졌는지와 **고쳐서** 수락했는지. 새 어드민(2026-09-29)의 "AI로 등록" 등록 결과와 회원 최근 활동이 읽는다.
--
--   resolved_at      대기(PENDING)를 벗어난 때 — 수락·거절·고쳐짐·대화에서 닫힘·재시도가 거둠, 그리고 확인 없이 반영된
--                    제안은 저장된 때. 대기로 돌아가면(수락하다 실패해 되돌림) 비운다. 수락 ↔ 되돌림(ACCEPTED ↔ REVERTED)은
--                    처음 정해진 때를 그대로 둔다.
--   accepted_edited  제안 카드의 "고쳐서 추가"(POST /v1/schedule-proposals/{id}/accept-edited)로 수락했다. 상태로 가르지 않는
--                    이유는 이미 나간 앱이 모르는 상태를 대기로 읽기 때문이다. 대기로 돌아가면 함께 지운다.
--
-- **resolved_at은 트리거가 찍는다.** 상태를 바꾸는 길이 하나가 아니다 — 조건부 UPDATE 셋(수락·거절, 고쳐짐, 대화에서 닫힘)과
-- 엔티티 저장(확인 없이 반영, 재시도가 옛 답을 거둠)이 모두 상태를 바꾸고, 도메인 모델에는 이 칸이 없다. 길마다 찍으면 새 길이
-- 생기는 날 빠뜨린다. 트리거는 상태가 실제로 바뀔 때만 움직이므로(IS DISTINCT FROM), 엔티티 저장이 같은 상태를 다시 적어도
-- 시각이 밀리지 않는다. 엔티티는 두 칸을 매핑하지 않아 저장이 덮어쓰지도 않는다.
--
-- 지금까지 쌓인 행은 비어 있다. 읽는 쪽은 COALESCE(resolved_at, created_at)로 읽는다 — 확인 없이 반영된 제안은 그 값이
-- 정확하고, 사람이 정한 옛 제안은 만든 때로 가까이 댄다.
ALTER TABLE interpretations
    ADD COLUMN resolved_at TIMESTAMPTZ,
    ADD COLUMN accepted_edited BOOLEAN NOT NULL DEFAULT FALSE;

CREATE FUNCTION stamp_interpretation_resolution() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'PENDING' AND NEW.resolved_at IS NULL THEN
            NEW.resolved_at := now();
        END IF;
        RETURN NEW;
    END IF;
    IF NEW.status IS DISTINCT FROM OLD.status THEN
        IF NEW.status = 'PENDING' THEN
            NEW.resolved_at := NULL;
            NEW.accepted_edited := FALSE;
        ELSIF OLD.status = 'PENDING' THEN
            NEW.resolved_at := now();
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER interpretations_resolution
    BEFORE INSERT OR UPDATE OF status ON interpretations
    FOR EACH ROW
EXECUTE FUNCTION stamp_interpretation_resolution();

-- 회원 최근 활동이 한 사람의 정해진 제안을 시각순으로 읽는다.
CREATE INDEX idx_interpretations_user_resolved
    ON interpretations (user_id, resolved_at DESC)
    WHERE resolved_at IS NOT NULL;
