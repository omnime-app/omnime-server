-- 자동화 반영 방식을 연동한 계정 **하나하나**에 걸 수 있게 한다.
--
-- automation_source_overrides는 제공자 단위다("slack" 한 줄). 그런데 같은 제공자를 여럿 연동하는 것이
-- 실재한다 — Slack은 워크스페이스마다(V26의 supports_multiple), Discord는 서버(길드)마다 연동 행이
-- 생긴다. 회사 워크스페이스는 자동으로 넣고 사이드 프로젝트는 확인을 받고 싶은데, 제공자 단위 키
-- 하나로는 그 둘을 가를 수 없었다.
--
-- **기존 테이블을 넓히지 않고 새 테이블을 둔다.** 두 가지가 다른 것이기 때문이다. 제공자 재정의는
-- "Slack에서 오는 것 전부"이고 이쪽은 "이 워크스페이스에서 오는 것"이라, 한 테이블에 섞으면
-- (user_id, source_kind) PK에 nullable 컬럼을 끼워 넣어야 하고 Postgres에서 NULL은 유니크를
-- 만들지 못한다. 부분 인덱스나 센티널 값으로 우회하는 것보다 테이블을 가르는 편이 읽힌다.
--
-- **connection_id의 외래키가 정리까지 해 준다.** 연동을 끊으면 integration_connections의 행이
-- 사라지고 이 재정의도 함께 사라진다 — 끊긴 연동의 설정이 남아 다시 연동했을 때 되살아나는 일이
-- 없다. 그것이 automation_settings(user_id)가 아니라 여기에 CASCADE를 두 벌 거는 이유다.
CREATE TABLE automation_connection_overrides (
    user_id       UUID NOT NULL REFERENCES automation_settings(user_id) ON DELETE CASCADE,
    connection_id UUID NOT NULL REFERENCES integration_connections(id) ON DELETE CASCADE,
    mode          VARCHAR(16) NOT NULL,
    PRIMARY KEY (user_id, connection_id)
);

-- 판정은 사용자별로 이 사용자의 재정의를 통째로 읽는다. PK의 선두가 user_id라 그 조회는 PK 인덱스가
-- 받는다. 반대 방향(이 연동의 재정의)은 CASCADE가 쓰는 길이라 인덱스를 따로 만든다 — 없으면 연동을
-- 끊을 때마다 이 테이블을 전부 훑는다.
CREATE INDEX idx_automation_connection_overrides_connection
    ON automation_connection_overrides(connection_id);
