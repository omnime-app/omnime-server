-- 닉네임을 사용자 사이에서 유일하게 만든다. 서로를 닉네임으로 알아보는 기능이 생기면 중복은 사람을
-- 구별할 수 없게 만든다. 애플리케이션의 "이미 쓰는 이름인가" 검사만으로는 부족하다 — 동시에 들어온
-- 두 가입이 둘 다 검사를 통과하고 둘 다 저장된다. 유일성은 DB가 소유한다.
--
-- 표현식이 두 가지를 함께 접는다.
--   lower()     : 'Jaeyong'과 'jaeyong'이 공존하지 않게 한다.
--   normalize() : 한글은 조합형(자모)과 완성형 두 가지로 인코딩될 수 있어 눈으로 같은 두 이름이
--                 바이트로 다를 수 있다. NFC로 합친 뒤 비교한다. Postgres 13+의 normalize()는
--                 IMMUTABLE이라 인덱스 표현식에 쓸 수 있다.
--
-- 애플리케이션도 저장 전에 같은 정규화(NFC + 공백 축약)를 걸어 두므로 새로 들어오는 값은 이미
-- 정규형이다. 인덱스는 그 경로를 거치지 않고 들어온 값까지 막는 마지막 방어선이다.

-- 기존 행을 애플리케이션과 같은 형태로 옮긴다. 연속 공백을 하나로 줄인 뒤 앞뒤를 자른다.
UPDATE users
SET nickname = btrim(regexp_replace(normalize(nickname, NFC), '\s+', ' ', 'g'))
WHERE nickname <> btrim(regexp_replace(normalize(nickname, NFC), '\s+', ' ', 'g'));

-- 중복이 남아 있으면 여기서 실패한다. 그게 맞다 — 서버가 한쪽 이름을 임의로 바꾸면 그 사용자는
-- 자기가 모르는 이름으로 불리게 된다. 적용 시점의 운영 데이터에 중복이 없음을 확인하고 넣는다.
-- 행이 몇 개뿐이라 CONCURRENTLY 없이 잠깐 잠그고 만든다.
CREATE UNIQUE INDEX ux_users_nickname ON users (lower(normalize(nickname, NFC)));
