-- 목록을 훑는 단계에서 제약을 알 수 있게 한다.
--
-- consent_notice가 이미 있는데 컬럼을 하나 더 두는 이유는 둘이 쓰이는 시점이 다르기 때문이다.
-- consent_notice는 제공자를 누른 뒤 알럿으로 뜨는 긴 문장이고 "무슨 일이 일어나는지"를 설명한다.
-- requirement_notice는 누르기 전 목록 행에 붙는 한 줄이고 "네가 이걸 할 수 있는지"를 알린다.
-- 하나로 합치면 목록 행에 알럿 문장이 들어가 잘리거나, 알럿이 한 줄로 줄어 설명을 잃는다.
--
-- Discord가 이 컬럼을 만든 계기다. 서버에 봇을 추가할 권한이 없으면 동의 화면 드롭다운에 서버가
-- 아예 나오지 않는다. 사용자는 이유를 모른 채 고장으로 읽고, 알럿은 이미 누른 뒤라 늦다.
--
-- 문구를 앱이 아니라 카탈로그에 두는 이유는 consent_notice와 같다(V27). 제공자가 정책을 바꾸거나
-- 표현을 다듬을 때 앱을 새로 배포하게 만들지 않는다.
ALTER TABLE integration_providers ADD COLUMN requirement_notice TEXT;

-- Discord는 권한이 없으면 확정적으로 못 하므로 단정한다.
UPDATE integration_providers
SET requirement_notice = '서버 관리 권한 필요'
WHERE provider_key = 'discord';

-- Slack은 워크스페이스 정책에 따라 다르다. 단정하면 승인이 필요 없는 워크스페이스의 사용자에게
-- 거짓이 된다.
UPDATE integration_providers
SET requirement_notice = '관리자 승인 필요할 수 있음'
WHERE provider_key = 'slack';

-- Webex는 목록 단계에서 알릴 제약이 없어 NULL로 둔다. 빈 문자열이 아니라 NULL인 이유는
-- consent_notice와 같다 — 앱이 "없음"과 "비어 있는 문구"를 구분하지 않아도 되게 한다.
