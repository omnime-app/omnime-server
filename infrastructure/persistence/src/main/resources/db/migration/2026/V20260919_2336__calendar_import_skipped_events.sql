-- 가져오지 않기로 한 외부 이벤트와 그때 본 버전. 가져오기 기간(기본 30일)보다 오래된 예약과, 처음 볼 때부터
-- 취소 표시만 남아 있던 예약이 여기 든다.
--
-- 기억하지 않으면 동기화마다 이것들을 "대응표에 없는 새 이벤트"로 보고 본문을 다시 받는다. 네이버는 목록에
-- 본문을 싣지 않아 본문은 따로 받아야 하므로(calendar-multiget), 몇 년 치 예약이 있는 계정이면 30분마다
-- 수십 건을 다시 받게 된다. 버전(etag)이 바뀌면 — 예약 날짜를 옮기는 등 — 다시 받아 판정한다.
--
-- calendar_sync_links에 schedule_id 없이 넣지 않는 이유: 그 표는 앱이 읽는 대응표라 schedule_id가 비는
-- 순간 이미 배포된 앱의 계약이 깨진다.
CREATE TABLE calendar_import_skipped_events (
    account_id        UUID NOT NULL REFERENCES calendar_import_accounts(id) ON DELETE CASCADE,
    external_event_id VARCHAR(255) NOT NULL,
    remote_version    VARCHAR(255) NOT NULL,
    PRIMARY KEY (account_id, external_event_id)
);
