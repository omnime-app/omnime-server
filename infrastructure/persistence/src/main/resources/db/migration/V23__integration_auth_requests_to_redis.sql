-- 인가 흐름의 state는 수명이 분 단위다. TTL이 있는 Redis가 제자리이고, 관계형 테이블에 두면 만료분을
-- 훑어 지우는 청소 코드를 손으로 유지해야 한다. 잃어버려도 사용자가 다시 누르면 그만인 값이라
-- 내구성도 필요 없다.
DROP TABLE integration_authorization_requests;
