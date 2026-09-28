-- 해석 요청 하나가 말 여러 번을 담는다. 글·사진·메모를 잡의 칸 셋에서 말마다 한 줄인 이 표로 옮긴다.
--
-- **왜 옮기나.** AI가 앞의 요청을 읽는 동안 사용자가 이어 보낸 말은 새 요청이 아니라 기다리는 묶음에 붙는다 — "아 그리고
-- 장소는 강남" 같은 덧붙임이 따로 해석되면 앞뒤가 끊겨 반쪽짜리 제안 둘이 된다. 그러려면 한 요청이 말 목록을 들어야 하고,
-- 말마다 제 보낸 때(sent_at)가 있어야 한다 — 자정을 넘겨 이어 보낸 "내일"은 앞의 "내일"과 다른 날이다.
--
-- seq는 보낸 차례다(0부터). 잡 안에서 유일하다.
--
-- text_enc·memos_enc는 옛 칸(input_text_enc·input_memos_enc)과 같은 봉투(SealedText)이고 object_keys도 같은 JSON
-- 배열 글자다. **봉투는 칸을 가리지 않는다** — 잠글 때 칸 이름 같은 덧붙인 문맥(AAD)을 섞지 않으므로 옛 칸의 암호문을
-- 바이트 그대로 옮겨도 새 칸에서 그대로 풀린다. 그래서 옮기는 데 열쇠가 필요 없다.
--
-- client_message_id는 앱이 보내기 전에 붙인 id다. 응답을 못 받은 앱이 같은 말을 다시 보내도 요청이 두 번 생기지 않게 하는
-- 열쇠이고, 사람마다 유일하다. 앱이 만들지 않은 말(메신저·재시도·분석·옛 행)은 비어 있다.
--
-- user_id는 잡에도 있지만 여기 다시 둔다. 같은 말을 다시 보냈는지를 (user_id, client_message_id) 인덱스 하나로 판정하려면
-- 한 표 안에 둘이 함께 있어야 한다.
CREATE TABLE interpretation_job_messages (
    id                UUID PRIMARY KEY,
    job_id            UUID NOT NULL REFERENCES interpretation_jobs(id) ON DELETE CASCADE,
    user_id           UUID NOT NULL,
    seq               INT NOT NULL,
    text_enc          BYTEA,
    -- 객체 키의 JSON 배열. 사진 없이 보낸 말은 비어 있다.
    object_keys       TEXT,
    -- [{"text":…,"writtenAt":"…Z"}, …] JSON 배열을 칸째로 잠근 것. 메모 없이 보낸 말은 비어 있다.
    memos_enc         BYTEA,
    sent_at           TIMESTAMPTZ NOT NULL,
    client_message_id UUID,
    CONSTRAINT ux_interpretation_job_messages_seq UNIQUE (job_id, seq)
);

CREATE UNIQUE INDEX ux_interpretation_job_messages_client
    ON interpretation_job_messages(user_id, client_message_id)
    WHERE client_message_id IS NOT NULL;

-- 지금까지의 잡은 전부 말 하나다. 보낸 때는 잡이 만들어진 때다 — 해석도 지금껏 그 시각을 말한 때로 읽었다.
-- 말의 id로 잡의 id를 그대로 쓴다. 표가 달라 겹칠 일이 없고, 잡 id가 UUIDv7이라 새로 뽑는 것과 같은 성질이다.
INSERT INTO interpretation_job_messages (id, job_id, user_id, seq, text_enc, object_keys, memos_enc, sent_at)
SELECT id, id, user_id, 0, input_text_enc, input_object_keys, input_memos_enc, created_at
  FROM interpretation_jobs;

ALTER TABLE interpretation_jobs
    DROP COLUMN input_text_enc,
    DROP COLUMN input_object_keys,
    DROP COLUMN input_memos_enc;
