-- 대상을 못 찾은 변경·취소·하위 작업 제안이 **왜** 못 찾았는지, 다시 찾을 재료, 그리고 문턱 아래에서 가장
-- 가까웠던 일정.
--
-- "못 찾음"은 한 가지가 아니다. 정말 그런 일정이 없는 것, 있는데 문턱에 못 미친 것, 하위 작업을 넣을 수 없는
-- 종류인 것, 찾는 도중 고장 난 것은 사용자가 할 일이 다르다. review_reason(TARGET_NOT_FOUND)은 이미 나가 있는
-- 앱이 읽으므로 쪼개지 않고 까닭을 칸 하나로 따로 둔다.
--   target_reference_enc     모델이 뽑아 둔 "바뀌기 전" 조건과 요청의 출처 — JSON. 검색어와 장소는 사용자가 쓴
--                            글이라 봉인한다. 찾다가 고장 난 제안을 AI를 다시 부르지 않고 같은 조건으로 다시
--                            찾는 재료다. 이 칸이 생기기 전의 제안에는 없고, 그런 제안은 다시 찾지 못한다
--   target_not_found_reason  NOTHING_THERE / NO_CLOSE_MATCH / NOT_A_TASK / LOOKUP_FAILED. 못 찾았을 때만
ALTER TABLE interpretations
    ADD COLUMN target_reference_enc BYTEA,
    ADD COLUMN target_not_found_reason VARCHAR(32);

-- 문턱에 못 미쳤지만 가장 가까웠던 일정("비슷한 일정")은 고를 후보와 **같은 링크 행**에 깃발로 둔다.
--
-- interpretation_targets를 따로 뗀 것과 반대 판단인 이유는 성격이 같기 때문이다. 대상은 실제로 적용될 것이라
-- 점수가 없지만, 비슷한 일정은 고를 후보처럼 서버가 점수 순으로 내민 것이고 차이는 문턱을 넘었는지뿐이다.
-- 링크 행이어야 하는 이유도 같다 — 일정이 지워지면 FK가 알아서 목록에서 뺀다. 한 제안에 둘이 함께 차는 일은
-- 없다(후보가 있으면 못 찾은 것이 아니다).
ALTER TABLE interpretation_target_candidates
    ADD COLUMN weak BOOLEAN NOT NULL DEFAULT FALSE;
