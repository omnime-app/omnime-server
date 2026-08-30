-- 자동화 재정의의 입력 출처를 닫힌 enum에서 열린 문자열 키로 열고, 구현된 적 없는 음성 출처를 걷어낸다.
--
-- V13은 "소스가 늘어도 이 테이블만 행이 늘어난다"고 적어 두었지만, 실제로는 domain:user의
-- InputSourceKind enum이 WEBEX/SLACK/DISCORD를 상수로 들고 있어 Gmail이나 Google Calendar를 붙일
-- 때마다 연동과 무관한 도메인 모듈을 고쳐야 했다. 제공자는 이미 데이터다 — integration_providers에
-- 행을 넣어 등록한다. 그 키가 그대로 이 컬럼에 들어올 수 있어야 V13의 의도가 성립한다.

-- integration_providers.provider_key와 같은 길이로 맞춘다. 16이면 provider_key(32)에 들어갈 수 있는
-- 키가 여기서는 잘린다. 넓히는 방향이라 기존 행은 그대로 통과한다.
ALTER TABLE automation_source_overrides
    ALTER COLUMN source_kind TYPE VARCHAR(32);

-- 음성 입력은 구현된 적이 없다. 서버와 앱 양쪽 enum에 값만 있었고 녹음·업로드 진입점은 한 번도 없었다.
-- 그런데 자동화 설정 화면에는 "음성" 항목이 떠서, 사용자에게는 켜고 끌 수 있는 설정만 있고 그 설정이
-- 걸릴 기능은 없는 상태였다. 개인정보처리방침에서도 음성을 빼기로 정했으므로 여기서 함께 걷어낸다.
--
-- 남겨 두어도 코드가 사라진 뒤에는 "모르는 키"로 무시될 뿐이지만, 무시되는 행은 다음에 이 테이블을
-- 읽는 사람에게 음성이 한때 동작했다는 오해만 남긴다. 지금 개발 DB에 한 행 있다.
DELETE FROM automation_source_overrides
WHERE lower(source_kind) = 'audio';

-- 앞으로 이 컬럼에는 provider_key와 같은 소문자 키가 들어온다("slack", "gmail"). 직접 입력도 같은
-- 규칙을 따라 "text"/"image"다. enum 시절에 대문자로 저장된 기존 행을 여기서 한 번 맞춰 두지 않으면
-- 같은 출처가 대소문자만 다른 두 행으로 갈라져 재정의가 조용히 무시된다.
--
-- PK가 (user_id, source_kind)라 소문자로 내리는 과정에서 충돌할 수 있지만, 지금 값은 enum 상수뿐이라
-- 한 사용자가 같은 출처를 두 벌 가질 수 없다. 그래도 다음에 이 파일을 읽는 사람이 확인할 수 있도록
-- 충돌이 있으면 실패하게 둔다 — 조용히 하나를 버리지 않는다.
UPDATE automation_source_overrides
SET source_kind = lower(source_kind)
WHERE source_kind <> lower(source_kind);
