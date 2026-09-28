-- 메신저 방 묶음: 관문을 통과한 방 메시지를 방이 조용해질 때까지 모았다가, 받는 사람마다 묶음 하나를 해석 요청 하나로 만든다.
-- 요청 하나가 받아 둔 메시지 여럿을 담게 되므로 "요청이 가리키는 메시지 하나"(interpretation_jobs.source_message_id)를 둘로 가른다.
--
-- 1) 어느 연동·방·묶음에서 왔는지는 요청(잡)이 든다. 해석이 자동화 설정(연동)과 대상 판정 가산점(방)을 여기서 바로 읽는다 —
--    예전에는 메시지를 되짚어 알아냈지만 묶음의 어느 메시지를 되짚어도 답이 같다.
--    source_connection_id는 연동이 지워지면 요청도 함께 지운다(ON DELETE CASCADE). 받아 둔 메시지가 연동과 함께 지워지고 요청이
--    그 메시지와 함께 지워지던 것과 같은 결말이다. 사용자가 보낸 요청(앱 안 입력·공유하기·재시도·분석)에는 셋 다 없다.
--    source_bundle_id는 방 묶음 id다(Redis에만 있는 값이라 참조하지 않는다). 밴드 글처럼 묶지 않는 글은 비어 있다.
-- 2) 받아 둔 메시지는 말(interpretation_job_messages)마다 든다. 말한 사람의 가명(A, B, C …)도 함께 — 실명도 제공자의 사용자
--    id도 아니다. 사용자가 보낸 말에는 둘 다 없다.
ALTER TABLE interpretation_jobs
    ADD COLUMN source_connection_id UUID REFERENCES integration_connections(id) ON DELETE CASCADE,
    ADD COLUMN source_room_id       VARCHAR(255),
    ADD COLUMN source_bundle_id     UUID;

ALTER TABLE interpretation_job_messages
    ADD COLUMN source_message_id UUID REFERENCES integration_received_messages(id) ON DELETE CASCADE,
    ADD COLUMN speaker           VARCHAR(8);

-- 지금까지의 메신저 요청은 전부 메시지 하나다. 연동·방은 그 메시지에서, 말의 보낸 때는 방에 올라온 때로 옮긴다 — 해석이 이제
-- 메시지를 되짚지 않고 말의 보낸 때로 "내일"을 풀기 때문이다(예전에는 받아 둔 때가 적혀 있고 해석이 올라온 때를 따로 찾았다).
UPDATE interpretation_jobs j
   SET source_connection_id = m.connection_id,
       source_room_id = m.external_room_id
  FROM integration_received_messages m
 WHERE m.id = j.source_message_id;

UPDATE interpretation_job_messages jm
   SET source_message_id = j.source_message_id,
       sent_at = m.occurred_at
  FROM interpretation_jobs j
  JOIN integration_received_messages m ON m.id = j.source_message_id
 WHERE jm.job_id = j.id;

-- 받아 둔 메시지 하나는 말 하나에만 담긴다 — 같은 메시지를 두 번 해석하지 않는다. 사용자가 보낸 말은 비어 있어 부분 인덱스다.
CREATE UNIQUE INDEX ux_interpretation_job_messages_source_message
    ON interpretation_job_messages(source_message_id)
    WHERE source_message_id IS NOT NULL;

-- 묶음 하나는 받는 사람(연동)마다 요청 하나다. 나눠 주다 죽은 묶음을 다른 서버가 이어받아 다시 나눠 줘도 두 번 생기지 않는다.
CREATE UNIQUE INDEX ux_interpretation_jobs_source_bundle
    ON interpretation_jobs(source_bundle_id, source_connection_id)
    WHERE source_bundle_id IS NOT NULL;

-- 대화 턴 인덱스(V20260928_1500)의 부분 조건이 "메신저 메시지에서 온 것이 아니다"를 source_message_id로 적었다. 같은 뜻을 새 칸으로
-- 다시 건다 — 질의가 같은 조건을 맨 바깥에 적어야 계획기가 이 인덱스를 고른다.
DROP INDEX idx_interpretation_jobs_conversation;
DROP INDEX ux_interpretation_jobs_source_message;

ALTER TABLE interpretation_jobs DROP COLUMN source_message_id;

CREATE INDEX idx_interpretation_jobs_conversation
    ON interpretation_jobs (user_id, created_at)
    WHERE source_connection_id IS NULL AND retried_from_job_id IS NULL;
