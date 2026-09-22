-- 하위 작업 제목을 잠근 칸. 평문 칸은 아직 남겨 둔다.
--
-- 칸을 바꾸지 않고 **더한다.** ddl-auto가 validate라 엔티티와 스키마가 한 배포에서 맞물려야 하고,
-- 한 번에 바꾸면 되돌릴 자리가 없다. 순서는 이렇다:
--
--   ① (여기) title_enc 를 더한다. 앱은 둘 다 쓰고, 읽기는 title_enc 가 있으면 그것을
--   ② 백필이 title_enc 가 빈 행을 채운다
--   ③ title_enc IS NULL 이 0건인지 세어 본 뒤, 다음 변경에서 title 을 지운다
--
-- 되돌릴 자리는 ②까지다. title 이 계속 쓰이고 있어 이 배포를 물려도 아무것도 잃지 않는다.
--
-- BYTEA인 까닭: 봉투가 [형식1B][열쇠번호1B][iv12B][암호문‖태그]라 평문보다 길고, 255자 한글 제목은
-- UTF-8로도 이미 765바이트다. VARCHAR에 담을 값이 아니다.
--
-- **인덱스도 CHECK도 걸지 않는다.** 같은 글도 잠글 때마다 다른 암호문이 되므로 찾을 수도 견줄 수도
-- 없고, 봉투 모양을 DB가 검사하기 시작하면 봉투 판을 올리는 날 마이그레이션이 하나 더 붙는다.
ALTER TABLE schedule_steps
    ADD COLUMN title_enc BYTEA;

COMMENT ON COLUMN schedule_steps.title_enc IS
    '앱에서 AES-256-GCM으로 잠근 제목. 열쇠 번호는 두 번째 바이트에 있다 — get_byte(title_enc, 1)';
