-- "전부" 취소가 상한(maximum-targets, 5)에서 잘려 남겨 둔 수.
--
-- "이번 주 회의 전부 취소"에 회의가 여덟이면 제안은 다섯만 가리키고 셋을 남긴다. 앱이 "남은 3개 불러오기"를
-- 보여 주고, POST /v1/schedule-proposals/{id}/continue가 같은 조건으로 다음 묶음을 새 제안으로 만든다.
-- 조회 상한 안에서 센 수라 실제로는 더 많을 수 있다. 잘리지 않은 제안과 기존 행은 0이다.
ALTER TABLE interpretations
    ADD COLUMN target_remaining_count INTEGER NOT NULL DEFAULT 0;
