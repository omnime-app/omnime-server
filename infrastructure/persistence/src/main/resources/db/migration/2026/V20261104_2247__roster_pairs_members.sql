-- 근무표 임시 멤버 서버 2: 근무표의 근무 짝을 회원 번호 대신 근무 멤버 번호로 적는다(설계: 근무표 임시 멤버 서버 변경 2026-11-04 8절).
-- 임시 멤버도 근무 짝에 넣는다(사용자 11-04) — 임시 멤버에게는 회원 번호가 없어 짝이 근무 멤버를 가리켜야 한다.
--
-- roster_pairs   first_user_id/second_user_id(→ users SET NULL) → first_member_id/second_member_id(→ roster_members CASCADE, 비지 않음).
--                지금 줄은 근무표의 회원 줄(roster_member_accounts)로 옮긴다. 근무 규칙(모임 틀)의 짝은 회원 번호 그대로다(roster_templates.body).
--                근무표의 짝은 이제 그 근무표의 근무 멤버끼리만 — 만들 때 근무 규칙에서 둘 다 멤버인 짝만 옮겨 담는다(앱 서버).
-- 지우는 줄      둘 중 하나라도 그 근무표의 근무 멤버가 아닌 짝(근무 규칙 틀에서 복사해 온 모임 멤버, 탈퇴 파기로 빈 칸). 지금도 계산·검사가
--                근무할 멤버끼리의 짝만 보고 나머지는 건너뛰었다 — 한 번도 쓰이지 않은 줄이다. 지운 수는 NOTICE로 남긴다.
-- 차례           근무표마다 남은 짝을 지금 차례대로 0부터 다시 매긴다(PK (roster_id, sort_order)). 계산의 부딪힌 짝 번호는 계산마다 그때 읽은
--                목록의 자리라 옛 계산 결과와 엇갈리지 않는다(결과 JSON에 짝 번호가 없다).
-- 근무 멤버를 지우면(게시 전 멤버 빼기, 탈퇴 파기) 그 사람이 든 짝도 함께 사라진다. 게시된 근무표에서 뺀 멤버는 줄이 남아 짝도 남는다 —
-- 계산·검사가 근무할 멤버끼리의 짝만 보는 지금 길 그대로다.
--
-- 멈춤: 옮긴 뒤 수가 (옮기기 전 수 - 지운 수)와 다르면 멈춘다. 이 파일 전체가 한 트랜잭션이라 아무것도 바뀌지 않는다.

CREATE TEMP TABLE roster_pairs_moved ON COMMIT DROP AS
SELECT p.roster_id,
       (ROW_NUMBER() OVER (PARTITION BY p.roster_id ORDER BY p.sort_order) - 1)::int AS sort_order,
       p.kind, f.member_id AS first_member_id, s.member_id AS second_member_id, p.from_date, p.to_date, p.hard
  FROM roster_pairs p
  JOIN roster_member_accounts f ON f.roster_id = p.roster_id AND f.user_id = p.first_user_id
  JOIN roster_member_accounts s ON s.roster_id = p.roster_id AND s.user_id = p.second_user_id;

DO $$
DECLARE
    before_count BIGINT;
    moved_count  BIGINT;
BEGIN
    SELECT COUNT(*) INTO before_count FROM roster_pairs;
    SELECT COUNT(*) INTO moved_count FROM roster_pairs_moved;
    RAISE NOTICE 'roster_pairs: % rows, % move to members, % dropped (a person is not a member of that roster)',
        before_count, moved_count, before_count - moved_count;
END $$;

CREATE TEMP TABLE roster_pairs_before ON COMMIT DROP AS
SELECT (SELECT COUNT(*) FROM roster_pairs_moved) AS n;

DELETE FROM roster_pairs;

ALTER TABLE roster_pairs DROP CONSTRAINT roster_pairs_first_user_id_fkey;
ALTER TABLE roster_pairs DROP CONSTRAINT roster_pairs_second_user_id_fkey;
ALTER TABLE roster_pairs RENAME COLUMN first_user_id TO first_member_id;
ALTER TABLE roster_pairs RENAME COLUMN second_user_id TO second_member_id;
ALTER TABLE roster_pairs ALTER COLUMN first_member_id SET NOT NULL;
ALTER TABLE roster_pairs ALTER COLUMN second_member_id SET NOT NULL;
ALTER TABLE roster_pairs ADD CONSTRAINT ck_roster_pairs_two_people CHECK (first_member_id <> second_member_id);
ALTER TABLE roster_pairs ADD CONSTRAINT fk_roster_pairs_first_member FOREIGN KEY (roster_id, first_member_id)
    REFERENCES roster_members (roster_id, member_id) ON DELETE CASCADE;
ALTER TABLE roster_pairs ADD CONSTRAINT fk_roster_pairs_second_member FOREIGN KEY (roster_id, second_member_id)
    REFERENCES roster_members (roster_id, member_id) ON DELETE CASCADE;
-- 근무 멤버를 지울 때 외래 키가 그 사람이 든 짝을 찾는다.
CREATE INDEX idx_roster_pairs_first_member ON roster_pairs (roster_id, first_member_id);
CREATE INDEX idx_roster_pairs_second_member ON roster_pairs (roster_id, second_member_id);

INSERT INTO roster_pairs (roster_id, sort_order, kind, first_member_id, second_member_id, from_date, to_date, hard)
SELECT roster_id, sort_order, kind, first_member_id, second_member_id, from_date, to_date, hard FROM roster_pairs_moved;

DO $$
DECLARE
    expected BIGINT;
    actual   BIGINT;
BEGIN
    SELECT n INTO expected FROM roster_pairs_before;
    SELECT COUNT(*) INTO actual FROM roster_pairs;
    IF actual <> expected THEN
        RAISE EXCEPTION 'roster pairs moved to members: expected % rows, found %', expected, actual;
    END IF;
END $$;
