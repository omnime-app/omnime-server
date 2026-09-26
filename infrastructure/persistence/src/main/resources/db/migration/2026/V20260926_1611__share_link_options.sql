-- 링크마다의 옵션(설계: 공유 링크 옵션 2026-09-26). 링크를 여러 개 두는 까닭은 보내는 곳이 다르기 때문이라, 링크가
-- 보낸 곳의 이름·인원·가릴 칸·권한을 따로 갖는다. 전부 더하기만 한다 — 옛 행은 지금과 같은 뜻으로 읽힌다.

-- 체크만 가능(CHECKER). 보기와 편집 사이의 자리 — 완료·하위 작업 체크만 되고 내용은 못 바꾼다.
ALTER TABLE schedule_members DROP CONSTRAINT schedule_members_role_check;
ALTER TABLE schedule_members
    ADD CONSTRAINT schedule_members_role_check CHECK (role IN ('EDITOR', 'CHECKER', 'VIEWER'));
ALTER TABLE schedule_share_links DROP CONSTRAINT schedule_share_links_role_check;
ALTER TABLE schedule_share_links
    ADD CONSTRAINT schedule_share_links_role_check CHECK (role IN ('EDITOR', 'CHECKER', 'VIEWER'));

-- 가릴 칸. 쉼표로 이은 목록(MEMO·LOCATION·STEPS), 비어 있으면 전부 보인다. 링크에 적고, 들어올 때 멤버 행에
-- 옮겨 적는다 — 링크를 끄거나 정리 작업이 지워도 그 링크로 들어온 사람에게는 계속 가려져야 한다.
ALTER TABLE schedule_share_links
    ADD COLUMN hidden_fields VARCHAR(32)
        CHECK (hidden_fields ~ '^(MEMO|LOCATION|STEPS)(,(MEMO|LOCATION|STEPS))*$');
ALTER TABLE schedule_members
    ADD COLUMN hidden_fields VARCHAR(32)
        CHECK (hidden_fields ~ '^(MEMO|LOCATION|STEPS)(,(MEMO|LOCATION|STEPS))*$');

-- 이 링크로 들어올 수 있는 사람 수. 비어 있으면 일정 한도까지다. 일정 한도는 그대로 위에 있어, 링크마다의 수를
-- 더한 것이 일정 한도보다 커도 먼저 온 사람까지만 들어온다.
ALTER TABLE schedule_share_links
    ADD COLUMN max_joins SMALLINT CHECK (max_joins > 0);

-- 보낸 곳의 이름("하객 단톡"). 사용자가 적은 글이라 제목처럼 잠가 둔다.
ALTER TABLE schedule_share_links
    ADD COLUMN label_enc BYTEA;

-- 끄기 전까지 켜 두는 링크. 비어 있으면 끝나지 않는다 — 켜진 링크를 세는 곳은 전부 "비었거나 지금보다 뒤"로 본다.
ALTER TABLE schedule_share_links
    ALTER COLUMN expires_at DROP NOT NULL;

-- 이 링크로 들어온 사람 세기(링크마다의 인원). 링크를 지워도 멤버는 남으므로 외래 키는 여전히 없다.
CREATE INDEX idx_schedule_members_joined_via ON schedule_members (joined_via) WHERE joined_via IS NOT NULL;
