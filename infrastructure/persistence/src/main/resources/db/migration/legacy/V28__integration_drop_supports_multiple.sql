-- 모든 제공자를 여러 개 연동할 수 있게 두기로 했다. Webex도 개인 계정과 회사 계정을 따로 붙일 수
-- 있고, 스키마는 이미 (user_id, provider_key, external_account_id)로 그것을 허용한다. 화면도
-- "연동 목록 + 추가하기"로 통일되므로 제공자마다 다르게 그릴 일이 없다.
--
-- 아무도 읽지 않는 컬럼을 남겨두면 다음 사람이 이 값에 의미가 있다고 믿는다.
ALTER TABLE integration_providers DROP COLUMN supports_multiple;
