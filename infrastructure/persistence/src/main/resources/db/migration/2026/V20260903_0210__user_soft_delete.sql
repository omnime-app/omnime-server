-- 회원 탈퇴를 지우는 대신 표시로 바꾼다.
--
-- 지금까지는 users 행 하나가 지워지면 열네 개 표가 CASCADE로 함께 사라졌다. 그 결과 탈퇴한 사람의
-- 행동 기록이 남지 않았는데, 그것을 남기기로 했다.
--
-- **닉네임과 소셜 신원에 접두어를 붙인다.** 행을 남기면 유니크 제약도 함께 남기 때문이다 —
-- ux_users_nickname 때문에 쓰던 닉네임을 아무도 다시 쓸 수 없고, (provider, subject) 때문에 같은
-- 소셜 계정으로 다시 가입할 수 없다. 접두어가 그 둘을 풀어 준다.
--
-- 접두어는 delete-<uuid 앞 8자리>- 다. 탈퇴 건마다 다른 값이라 같은 닉네임으로 두 번 탈퇴해도
-- 서로 부딪히지 않는다.
--
-- **읽는 쪽이 deleted_at IS NULL을 걸어야 한다.** 행이 남으므로 거르지 않으면 탈퇴한 사용자가 살아
-- 있는 액세스 토큰으로 그대로 들어온다. 세션 폐기에만 기대지 않는 이유는, 그 폐기가 커밋 뒤에
-- 일어나고 실패할 수 있기 때문이다.
ALTER TABLE users ADD COLUMN deleted_at TIMESTAMPTZ;

-- 살아 있는 사용자만 훑는 조회가 기본이다. 대부분의 행이 살아 있으므로 부분 인덱스가 크지 않다.
CREATE INDEX idx_users_alive ON users(created_at DESC) WHERE deleted_at IS NULL;
