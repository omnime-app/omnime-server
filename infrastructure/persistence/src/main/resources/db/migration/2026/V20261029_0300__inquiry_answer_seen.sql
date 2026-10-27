-- 문의함(2026-10-28): 사용자가 자기 문의와 답을 본다. 답을 처음 열어 본 때를 적을 자리와, 문의함 목록·읽지 않은 답 세기가 탈 색인.
--
-- 이미 답이 달린 문의는 비어 있는 채로 남는다 — 지금까지 사용자가 답을 볼 길이 없었으므로 실제로 읽지 않은 답이다. 문의함이 나가면 점으로
-- 보인다.
ALTER TABLE inquiries
    ADD COLUMN answer_seen_at TIMESTAMPTZ;

-- 답이 없는 문의를 "읽었다"고 적을 수 없게 한다. 갈리면 답이 왔을 때 점이 켜지지 않는다.
ALTER TABLE inquiries
    ADD CONSTRAINT ck_inquiries_answer_seen_needs_answer CHECK (answer_seen_at IS NULL OR status = 'ANSWERED');

-- 문의함 목록은 내 것, 새것부터이고 커서가 (created_at, id)다. 접수 시각만 있던 색인에 id를 붙여 정렬과 커서 비교가 같은 색인을 타게 한다.
DROP INDEX idx_inquiries_user_created_at;
CREATE INDEX idx_inquiries_user_created_at ON inquiries (user_id, created_at DESC, id DESC);

-- 읽지 않은 답 세기는 앱이 자주 묻는다(문의함·설정의 점). 해당하는 줄만 담아 작게 둔다.
CREATE INDEX idx_inquiries_unread_answer ON inquiries (user_id)
    WHERE status = 'ANSWERED' AND answer_seen_at IS NULL;
