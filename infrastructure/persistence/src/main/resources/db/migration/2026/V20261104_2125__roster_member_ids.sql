-- 근무표 임시 멤버 서버 1: 근무하는 사람을 회원 번호 대신 근무 멤버 번호로 가리킨다(설계: 근무표 임시 멤버 서버 변경 2026-11-04 1-1·2절).
-- 앱이 보는 것은 그대로다 — 응답의 userId는 계속 회원 번호이고, 앱 서버가 회원 줄로 옮긴다.
--
-- roster_members                user_id → member_id. 번호에 뜻이 없다(회원 번호가 아니다). 지금 줄은 값이 그대로(옛 user_id)이고, 이 뒤로
--                               넣는 멤버는 앱 서버가 새 번호(UUID v7)를 만든다 — 두 번호가 같다고 기대하는 코드가 있으면 시험에서 드러난다.
--                               users 외래 키를 뗀다(회원은 곁 표가 가리킨다). 회원 번호로 찾던 색인(idx_roster_members_user)은 곁 표로 옮긴다.
-- roster_member_accounts  (새)  회원 멤버 — (roster_id, member_id) → roster_members CASCADE, user_id → users CASCADE, (roster_id, user_id) 유일.
--                               지금 근무 멤버마다 한 줄(user_id = 옛 user_id = member_id 값)을 넣는다.
-- roster_member_guests    (새)  임시 멤버 — 이 근무표 안에서만 있는 이름(1~20자, 근무표 안에서 유일). 지금은 비어 있다(만드는 길은 다음 PR).
--                               근무 멤버 하나는 두 곁 표 중 정확히 하나에 줄이 있다 — 넣는 코드가 한 트랜잭션에서 지키고 점검 조회문이 본다
--                               (roster_member_has_one_kind).
-- roster_member_positions · roster_cells · roster_draft_cells · roster_requests · roster_request_days
--                               user_id → member_id. users 외래 키 대신 (roster_id, member_id) → roster_members CASCADE(멤버 포지션·신청 날은 이미
--                               멤버·신청을 가리켜 칸 이름만 바뀐다). 근무 멤버를 지우면(게시 전 멤버 빼기, 탈퇴 파기) 칸·신청이 함께 사라진다.
-- roster_candidate_cells · roster_draft_undo_cells · roster_solve_shortage_users
--                               user_id → member_id. users 외래 키를 뗀다. roster_id가 없어 근무 멤버 외래 키는 걸지 않는다 — 다시 적으면 계산을
--                               거쳐 따라갈 수 있는 값의 반복이다. 계산 중간물이라 근무표·계산과 함께 지워지는 지금 길 그대로다.
-- 그대로 user_id인 표            roster_pairs — 근무 규칙 틀에서 복사한 짝이라 근무할 멤버가 아닌 모임 멤버도 든다(근무 멤버 외래 키를 걸 수 없다).
--                               앱에도 회원 번호로 나간다. 계산이 쓸 때 앱 서버가 근무 멤버 번호로 옮긴다.
--                               roster_swaps · roster_swap_cells · roster_swap_invitees · roster_swap_shift_alerts · roster_asks ·
--                               roster_request_reminders — 회원끼리만 하는 일(근무 바꾸기·물어보기·다시 알리기)이고 알림이 회원에게 간다. 바꾸기
--                               칸·알린 근무도 근무표 칸을 가리키지만 회원 번호로 적고, 앱 서버가 회원 줄로 근무 멤버 번호와 옮긴다.
-- 계산 결과 JSON                roster_solve_runs.conflict · roster_candidates.scores에는 사람이 없다(PR-B가 칸을 표로 옮겼다) — 손대지 않는다.
-- 탈퇴 파기                      users 행을 지우면 회원 줄만 CASCADE로 사라진다. 근무 멤버·칸·신청은 파기(JdbcWithdrawnUserPurger)가 users보다 먼저
--                               회원 줄을 거쳐 지운다 — 지금처럼 함께 사라진다.
--
-- 멈춤: 근무 멤버 줄이 없는 사람을 가리키는 게시본·다듬기 칸, 신청이 있으면 외래 키를 걸 수 없어 멈춘다(지금 코드로 생길 수 있는 것은 대안
--       고르는 중에 뺀 멤버의 신청 — 어느 화면에도 보이지 않지만 지울지는 사람이 정한다). 옮긴 뒤 수가 어긋나도 멈춘다. 이 파일 전체가 한
--       트랜잭션이라 아무것도 바뀌지 않는다.

-- ============================================================ 0. 옮기기 전 확인
DO $$
DECLARE
    bad TEXT;
BEGIN
    WITH person_rows AS (
        SELECT 'cells' AS source, roster_id, user_id FROM roster_cells
        UNION ALL SELECT 'draft_cells', roster_id, user_id FROM roster_draft_cells
        UNION ALL SELECT 'requests', roster_id, user_id FROM roster_requests
        UNION ALL SELECT 'request_days', roster_id, user_id FROM roster_request_days)
    SELECT string_agg(DISTINCT p.source || ' ' || p.roster_id || ' ' || p.user_id, ', ') INTO bad
      FROM person_rows p
     WHERE NOT EXISTS (SELECT 1 FROM roster_members m WHERE m.roster_id = p.roster_id AND m.user_id = p.user_id);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster rows refer to people without a roster member row: %', bad;
    END IF;
END $$;

CREATE TEMP TABLE roster_member_ids_before ON COMMIT DROP AS
SELECT 'members' AS source, COUNT(*) AS n FROM roster_members
UNION ALL SELECT 'positions', COUNT(*) FROM roster_member_positions
UNION ALL SELECT 'cells', COUNT(*) FROM roster_cells
UNION ALL SELECT 'draft_cells', COUNT(*) FROM roster_draft_cells
UNION ALL SELECT 'requests', COUNT(*) FROM roster_requests
UNION ALL SELECT 'request_days', COUNT(*) FROM roster_request_days
UNION ALL SELECT 'candidate_cells', COUNT(*) FROM roster_candidate_cells
UNION ALL SELECT 'undo_cells', COUNT(*) FROM roster_draft_undo_cells
UNION ALL SELECT 'shortage_users', COUNT(*) FROM roster_solve_shortage_users;

-- ============================================================ 1. 근무 멤버 번호
ALTER TABLE roster_members DROP CONSTRAINT roster_members_user_id_fkey;
DROP INDEX idx_roster_members_user;
ALTER TABLE roster_members RENAME COLUMN user_id TO member_id;

-- 회원 멤버. 지금 줄은 근무 멤버 번호가 옛 회원 번호와 같은 값이다(값만 같다 — 뜻은 싣지 않는다).
CREATE TABLE roster_member_accounts (
    roster_id UUID NOT NULL,
    member_id UUID NOT NULL,
    user_id   UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    PRIMARY KEY (roster_id, member_id),
    CONSTRAINT uq_roster_member_accounts_user UNIQUE (roster_id, user_id),
    CONSTRAINT fk_roster_member_accounts_member FOREIGN KEY (roster_id, member_id)
        REFERENCES roster_members (roster_id, member_id) ON DELETE CASCADE
);
-- 회원 한 사람이 든 근무표(모임 카드·탈퇴 파기)를 찾는다.
CREATE INDEX idx_roster_member_accounts_user ON roster_member_accounts (user_id);

INSERT INTO roster_member_accounts (roster_id, member_id, user_id)
SELECT roster_id, member_id, member_id FROM roster_members;

-- 임시 멤버(이름만). 회원 멤버와 이름이 같아도 된다 — 화면이 "임시"로 가른다.
CREATE TABLE roster_member_guests (
    roster_id UUID        NOT NULL,
    member_id UUID        NOT NULL,
    name      VARCHAR(20) NOT NULL CHECK (char_length(btrim(name)) >= 1),
    PRIMARY KEY (roster_id, member_id),
    CONSTRAINT uq_roster_member_guests_name UNIQUE (roster_id, name),
    CONSTRAINT fk_roster_member_guests_member FOREIGN KEY (roster_id, member_id)
        REFERENCES roster_members (roster_id, member_id) ON DELETE CASCADE
);

-- ============================================================ 2. 근무 멤버를 가리키는 표
-- 멤버 포지션은 이미 근무 멤버를 가리킨다(외래 키가 칸 이름을 따라간다).
ALTER TABLE roster_member_positions RENAME COLUMN user_id TO member_id;

ALTER TABLE roster_cells DROP CONSTRAINT roster_cells_user_id_fkey;
ALTER TABLE roster_cells RENAME COLUMN user_id TO member_id;
ALTER INDEX idx_roster_cells_user RENAME TO idx_roster_cells_member;
ALTER TABLE roster_cells ADD CONSTRAINT fk_roster_cells_member FOREIGN KEY (roster_id, member_id)
    REFERENCES roster_members (roster_id, member_id) ON DELETE CASCADE;

ALTER TABLE roster_draft_cells DROP CONSTRAINT roster_draft_cells_user_id_fkey;
ALTER TABLE roster_draft_cells RENAME COLUMN user_id TO member_id;
ALTER TABLE roster_draft_cells ADD CONSTRAINT fk_roster_draft_cells_member FOREIGN KEY (roster_id, member_id)
    REFERENCES roster_members (roster_id, member_id) ON DELETE CASCADE;

-- 신청 날은 신청을 가리킨다(fk_roster_request_days_request가 칸 이름을 따라간다).
ALTER TABLE roster_requests DROP CONSTRAINT roster_requests_user_id_fkey;
ALTER TABLE roster_requests RENAME COLUMN user_id TO member_id;
ALTER TABLE roster_requests ADD CONSTRAINT fk_roster_requests_member FOREIGN KEY (roster_id, member_id)
    REFERENCES roster_members (roster_id, member_id) ON DELETE CASCADE;
ALTER TABLE roster_request_days RENAME COLUMN user_id TO member_id;

-- 계산 중간물 — roster_id가 없어 근무 멤버 외래 키를 걸지 않는다(머리말).
ALTER TABLE roster_candidate_cells DROP CONSTRAINT roster_candidate_cells_user_id_fkey;
ALTER TABLE roster_candidate_cells RENAME COLUMN user_id TO member_id;
ALTER TABLE roster_draft_undo_cells DROP CONSTRAINT roster_draft_undo_cells_user_id_fkey;
ALTER TABLE roster_draft_undo_cells RENAME COLUMN user_id TO member_id;
ALTER TABLE roster_solve_shortage_users DROP CONSTRAINT roster_solve_shortage_users_user_id_fkey;
ALTER TABLE roster_solve_shortage_users RENAME COLUMN user_id TO member_id;

-- ============================================================ 3. 옮긴 뒤 확인
DO $$
DECLARE
    bad TEXT;
BEGIN
    SELECT string_agg(b.source || ' ' || b.n || ' -> ' || a.n, ', ') INTO bad
      FROM roster_member_ids_before b
      JOIN (SELECT 'members' AS source, COUNT(*) AS n FROM roster_members
            UNION ALL SELECT 'positions', COUNT(*) FROM roster_member_positions
            UNION ALL SELECT 'cells', COUNT(*) FROM roster_cells
            UNION ALL SELECT 'draft_cells', COUNT(*) FROM roster_draft_cells
            UNION ALL SELECT 'requests', COUNT(*) FROM roster_requests
            UNION ALL SELECT 'request_days', COUNT(*) FROM roster_request_days
            UNION ALL SELECT 'candidate_cells', COUNT(*) FROM roster_candidate_cells
            UNION ALL SELECT 'undo_cells', COUNT(*) FROM roster_draft_undo_cells
            UNION ALL SELECT 'shortage_users', COUNT(*) FROM roster_solve_shortage_users) a ON a.source = b.source
     WHERE a.n <> b.n;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster row counts changed while renaming people to members: %', bad;
    END IF;

    SELECT string_agg(m.roster_id || ' ' || m.member_id, ', ') INTO bad
      FROM roster_members m
     WHERE (SELECT COUNT(*) FROM roster_member_accounts a WHERE a.roster_id = m.roster_id AND a.member_id = m.member_id)
         + (SELECT COUNT(*) FROM roster_member_guests g WHERE g.roster_id = m.roster_id AND g.member_id = m.member_id) <> 1;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster members without exactly one kind row: %', bad;
    END IF;

    SELECT string_agg(a.roster_id || ' ' || a.member_id, ', ') INTO bad
      FROM roster_member_accounts a
     WHERE a.member_id <> a.user_id;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'moved account members whose member id is not their old user id: %', bad;
    END IF;
END $$;
