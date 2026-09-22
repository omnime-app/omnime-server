-- 일정의 자유 입력 글 셋을 잠근 칸. 평문 칸은 아직 남겨 둔다.
--
-- 하위 작업 제목(V20260922_1150)과 같은 절차다: 칸을 더하고 → 둘 다 쓰고 → 백필이 채우고 →
-- *_enc IS NULL 이 0건임을 확인한 뒤 다음 변경에서 평문 칸을 지운다. 되돌릴 자리는 확인 전까지다.
--
-- **여기가 '무엇'이다.** start_at·end_at은 잠그지 않는다 — 모든 조회가 그 값으로 거르고 인덱스도
-- 거기 걸려 있어, 잠그면 달력이 통째로 죽는다. 언제는 남고 무엇이 가려진다.
--
-- source_channel_name도 사용자가 속한 대화방 이름이라 개인정보지만, 이 변경에 넣지 않는다.
-- 셋을 옮기면서 검색을 다시 짜는 것이 한 번에 할 수 있는 최대치다.
ALTER TABLE schedules
    ADD COLUMN title_enc       BYTEA,
    ADD COLUMN description_enc BYTEA,
    ADD COLUMN location_enc    BYTEA;

COMMENT ON COLUMN schedules.title_enc IS
    '앱에서 AES-256-GCM으로 잠근 제목. 열쇠 번호는 두 번째 바이트 — get_byte(title_enc, 1)';
