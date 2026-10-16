-- AI 지시문의 판과 켠 기록(2026-10-16). 글은 저장소의 prompts/ 파일에서 검토·시험하고, 서버가 뜰 때 실린 판을 여기 올린다.
-- 어느 판을 쓸지만 운영 콘솔에서 정한다 — 운영에서 글을 고치는 길은 없다.
--
-- body는 조각을 푼 글이고 끼우는 값은 {이름} 그대로다. 예전 판을 다시 켜면 그 글은 지금 배포 파일에 없으므로 여기서 읽는다.
-- 사용자 글이 아니라 개발자가 쓴 지시문이라 잠그지 않는다.
CREATE TABLE ai_prompt_versions (
    prompt_key      VARCHAR(64)  NOT NULL,
    version         VARCHAR(64)  NOT NULL,
    -- 답 모양 번호. 답을 읽는 코드가 아는 번호와 같아야 켤 수 있다.
    schema_version  INT          NOT NULL CHECK (schema_version > 0),
    body            TEXT         NOT NULL,
    -- 판 이름이 같은데 글이 바뀌었는지(판 이름 올리기를 잊었다)를 이것으로 본다. 바뀌면 새 글로 덮고 updated_at을 바꾼다.
    body_sha256     CHAR(64)     NOT NULL,
    registered_at   TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (prompt_key, version)
);

-- 켠 기록. 쌓기만 한다 — 열쇠마다 가장 늦게 켠 줄이 지금 쓰는 판이고, 되돌리기도 한 줄이다.
-- activated_by가 비어 있으면 서버가 스스로 켰다(처음 배포, 또는 켜진 판의 답 모양을 새 서버가 읽지 못할 때).
-- 운영자는 지우지 않으므로(정지만 한다) 외래 키를 건다.
CREATE TABLE ai_prompt_activations (
    id            UUID         PRIMARY KEY,
    prompt_key    VARCHAR(64)  NOT NULL,
    version       VARCHAR(64)  NOT NULL,
    activated_by  UUID         REFERENCES admins(id),
    activated_at  TIMESTAMPTZ  NOT NULL,
    FOREIGN KEY (prompt_key, version) REFERENCES ai_prompt_versions (prompt_key, version)
);

CREATE INDEX idx_ai_prompt_activations_key_at ON ai_prompt_activations (prompt_key, activated_at DESC, id DESC);
