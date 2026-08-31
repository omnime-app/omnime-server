-- 받아 둔 메시지에 붙는 선별 상태.
--
-- 벡터는 **수신 시점에** 뜬다. 판정은 워커가 하지만 벡터는 메시지의 성질이라 메시지와 함께 남는다 —
-- 워커가 일을 받았을 때 필요한 것이 이미 DB에 있어야 큐가 사라져도 복구된다.
ALTER TABLE integration_received_messages
    ADD COLUMN embedding       vector(384),
    ADD COLUMN embedding_model VARCHAR(64),
    -- PENDING = 아직 안 봤다, ACCEPTED = 일정 얘기라 해석으로 넘겼다, REJECTED = 잡담이라 걸렀다.
    ADD COLUMN screening_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    -- 일정 앵커와의 유사도에서 잡담 앵커와의 유사도를 뺀 값. 임계값을 실사용 분포 위에서 다시
    -- 그으려면 걸러 낸 것의 점수가 남아 있어야 한다.
    ADD COLUMN relevance_score REAL;

-- 걸러 낸 메시지는 행을 남기고 본문만 지운다. 행을 지우면 제공자가 재전송했을 때 유니크 제약이
-- 일하지 못해 같은 잡담을 다시 임베딩한다. 지운 자리는 빈 문자열이 아니라 NULL이어야, 본문이 없는
-- 것과 본문이 비어 온 것이 구분된다.
ALTER TABLE integration_received_messages ALTER COLUMN body DROP NOT NULL;

-- 이미 들어와 있는 메시지는 선별을 거치지 않고 해석까지 간 것들이다. PENDING으로 두면 복구 스윕이
-- 지난 메시지를 전부 다시 집어 든다.
UPDATE integration_received_messages SET screening_status = 'ACCEPTED';

-- 스윕이 여는 질의는 "아직 안 본 것"뿐이다. 대다수 행이 끝난 상태라 부분 인덱스로 둔다.
CREATE INDEX idx_received_messages_pending_screening
    ON integration_received_messages(received_at)
    WHERE screening_status = 'PENDING';
