-- 구독을 방 단위에서 연동 단위로 내린다.
--
-- V30은 방마다 등록을 거는 것을 전제로 만들었다. 실제로 제공자를 붙여 보니 그것이 비싸다 — Webex는
-- 웹훅에 roomId 필터를 받지만, 방을 열 개 고르면 웹훅이 열 개 생기고 5분 내 100회 전달 실패 시
-- 웹훅마다 각각 자동 비활성화된다(자동 복구도 없다). 관리할 대상이 사용자의 방 선택 수만큼 늘어난다.
--
-- 그래서 필터 없이 연동마다 하나만 걸고, 어느 방의 메시지를 남길지는 우리가 거른다. 그 걸러 내기는
-- ReceiveIntegrationMessage가 이미 모든 제공자에게 하는 일이라(설치 단위로 구독하는 제공자 때문에
-- 어차피 필요했다) 수신 쪽에 새로 만든 것이 없다. id 비교라 비용도 없다.

-- 등록이 방을 가리키지 않으므로 이 컬럼은 담을 사실이 없다. nullable로 남기지 않는다 — Postgres는
-- NULL을 서로 다른 값으로 보므로 UNIQUE (connection_id, external_room_id)가 NULL 행의 중복을 전혀
-- 막지 못하고, "비어 있는 것이 정상"인 컬럼은 다음에 읽는 사람에게 방 단위였다는 오해만 남긴다.
-- 컬럼을 지우면 그것을 쓰던 UNIQUE (connection_id, external_room_id)도 함께 사라진다.
ALTER TABLE integration_message_subscriptions DROP COLUMN external_room_id;

-- 연동 하나에 등록 하나. 둘이면 같은 메시지가 두 번 배달되고 본문 조회도 두 번 난다.
--
-- 지금 이 테이블은 비어 있다. 행을 만드는 구현이 하나도 없었고(app:api의 기본 게이트웨이가 언제나 빈
-- 목록을 돌려주었다) 이 마이그레이션과 함께 첫 어댑터가 들어온다. 그래서 옮길 데이터도, 먼저 정리할
-- 중복도 없다.
ALTER TABLE integration_message_subscriptions
    ADD CONSTRAINT integration_message_subscriptions_connection_id_key UNIQUE (connection_id);
