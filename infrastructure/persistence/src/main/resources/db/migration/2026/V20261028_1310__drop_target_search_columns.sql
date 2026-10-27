-- 대상 찾기만 채우던 제안의 칸을 지운다(기획 plan/2026-10-27 부록 D-3). 앱 1.12.0이 이 칸을 읽지 않는다.
--
--   target_not_found_reason   왜 못 찾았는지(NOTHING_THERE·NO_CLOSE_MATCH·NOT_A_TODO·LOOKUP_FAILED·PICKED_GONE)
--   target_search_widened     말한 기간 밖에서 비슷한 일정을 찾았는지
--   target_blocked_match_enc  검색어가 가리킨 바꿀 수 없는 일정(공휴일·가져온 일정·권한으로 막힌 일정)
--   target_remaining_count    "전부" 취소가 상한에서 잘려 남긴 수(이어서 불러오기)
--   target_picked_by          "그거·방금 만든 일정"을 무엇으로 짚었는지
--   interpretation_target_candidates.weak  문턱에 못 미친 "비슷한 일정" 깃발
--
-- 남기는 것: target_reference_enc(가리킨 일정·회차 범위 — 반영이 읽는다), target_snapshots(수락할 때 그사이 바뀌었는지),
-- change_unclear_reason, 고를 후보 링크(weak = FALSE인 행).
--
-- **비슷한 일정 행을 먼저 지운다.** 깃발만 지우면 그 행이 고를 후보로 바뀌어 지난 제안의 고르기 목록에 끼어든다.
DELETE FROM interpretation_target_candidates WHERE weak;

ALTER TABLE interpretation_target_candidates
    DROP COLUMN weak;

ALTER TABLE interpretations
    DROP COLUMN target_not_found_reason,
    DROP COLUMN target_search_widened,
    DROP COLUMN target_blocked_match_enc,
    DROP COLUMN target_remaining_count,
    DROP COLUMN target_picked_by;
