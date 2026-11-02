-- 광고성 푸시의 대상 좁히기와 열람 수(관리 콘솔 리뉴얼 Q6).
--
-- 대상 좁히기 조건을 캠페인 행에 남긴다. 좁히지 않은 캠페인(지금까지의 것 전부)은 네 칸이 비어 있다.
-- 조건이 기록에 있어야 "누구에게 보냈나"를 나중에 말할 수 있다 — 받는 사람 행은 탈퇴하면 사라진다.
--   app_version_min / app_version_max: 앱 버전 범위(둘 다 포함, 1.12.0 꼴). 사람의 앱 버전은 마지막 앱 이벤트의 버전이다.
--   active_within_days: 오늘(UTC) 포함 N일 안에 쓴 사람만.
--   inactive_for_days: 쓴 지 N일 이상 지난 사람만(기록이 없는 사람 포함).
--
-- opened는 푸시를 눌러 앱을 연 사람 수다. delivered·failed·skipped처럼 캠페인 행에 쌓는다 — 받는 사람 행이 지워져도
-- 기록의 숫자는 그대로여야 한다.
ALTER TABLE marketing_push_campaigns
    ADD COLUMN app_version_min    VARCHAR(32),
    ADD COLUMN app_version_max    VARCHAR(32),
    ADD COLUMN active_within_days INTEGER,
    ADD COLUMN inactive_for_days  INTEGER,
    ADD COLUMN opened             INTEGER NOT NULL DEFAULT 0;

-- 그 사람이 푸시를 눌러 앱을 연 처음 시각. 한 사람은 한 번만 센다 — 비어 있을 때만 채우는 조건부 UPDATE가 막는다.
-- 찾기는 기본키(campaign_id, user_id)로 한 줄이라 색인을 따로 두지 않는다.
ALTER TABLE marketing_push_recipients
    ADD COLUMN opened_at TIMESTAMPTZ;
