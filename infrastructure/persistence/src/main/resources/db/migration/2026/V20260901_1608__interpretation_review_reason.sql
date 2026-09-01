-- 제안의 두 축을 나눈다. `type`은 "무엇을 하자는 제안인가"(생성·변경·취소)이고, `review_reason`은
-- "왜 사용자에게 물었는가"다.
--
-- **한 컬럼이던 것이 문제였다.** 신뢰도 미달이 `type`을 NEEDS_REVIEW로 덮어써서, 그 제안이 원래
-- 생성이었는지 변경이었는지가 사라졌다. 생성밖에 없을 때는 드러나지 않았지만 변경·취소가 더해지면
-- 취소 제안에 "추가하기" 버튼이 붙는다. 자동화 설정은 이미 조치별로 판정하는데(반자동은 생성만 자동)
-- 조치가 남아 있지 않으면 그 판정이 설 자리도 없다.
ALTER TABLE interpretations ADD COLUMN review_reason VARCHAR(32);

-- NULL이 "물을 이유가 없었다" = 자동 반영이다. 확인 여부를 boolean으로 따로 두지 않는 이유는 두
-- 컬럼이 어긋날 수 있고, 어긋나면 어느 쪽이 맞는지 알 방법이 없기 때문이다. 이유의 유무가 곧
-- 확인 여부다.

-- NEEDS_REVIEW로 저장된 행은 전부 신뢰도 미달에서 나왔다 — 그 값을 만드는 자리가 코드에 한 곳뿐이었다.
-- 조치를 CREATE로 되돌리고 붙잡고 있던 이유를 새 컬럼으로 옮긴다.
UPDATE interpretations
   SET type = 'CREATE',
       review_reason = 'BELOW_CONFIDENCE'
 WHERE type = 'NEEDS_REVIEW';

-- 아직 대기 중인 나머지는 확인을 받으려고 남아 있는 것이므로 모드에 의한 확인으로 본다.
UPDATE interpretations
   SET review_reason = 'AUTOMATION_MODE'
 WHERE review_reason IS NULL
   AND status = 'PENDING';

-- 이미 끝난 행(ACCEPTED / REJECTED)은 자동 반영이었는지 사용자가 결정한 것인지 지금 데이터로 가를 수
-- 없어 NULL로 남긴다. 그 구간만 "자동으로 처리된 비율"을 소급해 셀 수 없다 — 없는 사실을 지어내는
-- 것보다 낫다.
