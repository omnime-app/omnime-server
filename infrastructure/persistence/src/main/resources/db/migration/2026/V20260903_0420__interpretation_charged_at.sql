-- 한도를 깎은 시각. 만든 시각과 갈라 두는 이유는 둘이 더 이상 같지 않기 때문이다.
--
-- 무료 한도를 다 쓰면 요청은 거절되지 않고 HELD로 붙잡힌다. 붙잡힌 잡은 모델을 부른 적이 없으므로
-- 아직 아무것도 깎지 않았고, 사용자가 보관함에서 푸는 날 비로소 그 달의 한도를 깎는다. 만든 시각으로
-- 세면 두 군데가 어긋난다 -- 보류가 쓰지도 않은 한도를 먹어 사용량 화면이 65/60을 보여주고, 다음 달에
-- 푼 요청은 지난달 자리에 앉아 이번 달 한도를 하나도 깎지 않는다.
ALTER TABLE interpretation_jobs ADD COLUMN charged_at timestamptz;

-- 이 값이 있다는 것 자체가 "사용자가 눌러서 온 것"이라는 뜻이다. 세는 쪽에서 출처 목록과 재시도 링크를
-- 매번 다시 따지지 않아도 되고, 모달리티가 늘어날 때 세는 자리를 함께 고치는 일도 없어진다.
UPDATE interpretation_jobs
   SET charged_at = created_at
 WHERE input_source IN ('text', 'image', 'share')
    OR retried_from_job_id IS NOT NULL;

CREATE INDEX idx_interpretation_jobs_charged
    ON interpretation_jobs (user_id, charged_at)
 WHERE charged_at IS NOT NULL;
