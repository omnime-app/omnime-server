-- 메모장. 아직 일정이 되지 못한 흐릿한 계획("다음 주 목요일쯤 민지랑 저녁")을 적어 두는 자리다. 기기 사이에 맞추고 요금제의
-- 개수·글자 수 한도를 서버가 막으려고 서버에 둔다.
--
-- written_at은 "쓴 시각"이다 — 처음 쓸 때 정하고 고칠 때마다 고친 시각으로 바꾼다. 목록 차례가 이것을 따르고, 메모 안의 상대
-- 날짜("다음 주")도 나중에 이 시각을 기준으로 푼다. created_at은 처음 만든 때로 남는다.
-- 글은 다른 사용자 글처럼 잠가 둔다(SealedText). 평문 칸은 없다. 계정이 지워지면 함께 지운다.
CREATE TABLE memos (
    id         UUID        PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    text_enc   BYTEA       NOT NULL,
    written_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 목록 차례(쓴 시각이 늦은 것부터, 같으면 id)와 커서 조건 (written_at, id) < (?, ?)를 그대로 탄다. 개수 세기도 user_id로 여기를 쓴다.
CREATE INDEX idx_memos_user_written ON memos (user_id, written_at DESC, id DESC);
