-- 일정마다 제목·설명의 의미 벡터를 잠가서 둔다. 날짜 없이 이름만 말한 변경·취소("PT 취소해줘")가 가까운 20건
-- 밖의 일정을 가리킬 때 찾는 데 쓴다.
--
-- **벡터도 잠근다(BYTEA, 제목과 같은 열쇠).** 제목을 잠가 두고 그 뜻을 평문 벡터로 남기면 잠근 의미가 반쯤
-- 사라진다. 그래서 vector 타입도 색인도 없다 — DB는 견주지 못하고, 서버가 한 사람의 것만 꺼내 풀어서 잰다.
--
-- **일정 행과 따로 둔다.** 다시 뜨는 일이 일정 애그리거트(version)를 건드리면 안 된다. 제목·설명이 바뀌면
-- 저장소가 이 행을 지우고, 서버가 커밋 뒤 또는 채우기 작업으로 다시 뜬다. 빈 행은 없는 것으로 읽는다.
CREATE TABLE schedule_match_embeddings (
    schedule_id    UUID PRIMARY KEY REFERENCES schedules(id) ON DELETE CASCADE,
    -- float32 리틀엔디언 바이트를 Base64로 옮긴 글을 잠근 것.
    embedding_enc  BYTEA NOT NULL,
    -- 어느 모델로 뜬 벡터인지. 모델이 바뀌면 좌표계가 달라져 견줄 수 없으므로 없는 것으로 보고 다시 뜬다.
    model          VARCHAR(64) NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
