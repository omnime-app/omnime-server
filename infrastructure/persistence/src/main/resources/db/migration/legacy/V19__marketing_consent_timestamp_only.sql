-- 마케팅 수신 동의를 timestamp 하나로 합친다. marketing_enabled와 marketing_agreed_at은 같은 사실을
-- 두 번 들고 있어 어긋날 수 있었고, 그때 어느 쪽이 맞는지 판단할 근거가 없었다. V8이 적어 둔 대로
-- 법적 근거가 되는 것은 시각이므로 시각을 남긴다.
--
-- 지우기 전에 두 컬럼이 어긋난 행을 맞춘다. boolean만 켜져 있던 행은 남은 시각이 없으므로 이 테이블에
-- created_at이 없는 이상 updated_at이 유일한 근사치다. 정확한 동의 시각은 아니지만, 동의 사실 자체를
-- 버리는 것보다 낫다. 반대로 시각만 남고 boolean이 꺼져 있던 행은 철회한 것으로 본다.
UPDATE notification_settings
SET marketing_agreed_at = updated_at
WHERE marketing_enabled AND marketing_agreed_at IS NULL;

UPDATE notification_settings
SET marketing_agreed_at = NULL
WHERE NOT marketing_enabled AND marketing_agreed_at IS NOT NULL;

ALTER TABLE notification_settings DROP COLUMN marketing_enabled;
