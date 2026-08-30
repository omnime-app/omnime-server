-- V27이 넣은 Slack 안내 문구를 줄인다. 카탈로그에 둔 값이라 앱 배포 없이 다듬을 수 있고,
-- 그 다듬기는 V27을 고치는 게 아니라 다음 버전을 올려서 한다(.claude/rules/migrations.md).
UPDATE integration_providers
SET consent_notice = '워크스페이스에 Omnime 앱이 설치돼요. 회사 정책에 따라 관리자 승인이 필요할 수 있어요.'
WHERE provider_key = 'slack';
