-- 메신저 메시지는 이제 방에서 출발해 받을 사람을 찾는다 — "이 제공자의 이 방을 고른 연동 전부".
-- 같은 방을 여러 사람이 골랐어도 본문 조회와 관문을 한 번만 돌리고, 사람마다 갈라지는 것은 관문을 통과한 뒤다.
--
-- (connection_id, external_room_id) 유니크는 connection_id가 앞이라 방 id로 찾는 데 쓰이지 못한다. 메시지가
-- 들어올 때마다 도는 질의라 방 id 인덱스를 따로 둔다. 제공자는 연동 행에 있어(이 표에 provider_key가 없다) 조인으로 거른다.
CREATE INDEX idx_integration_rooms_external_room_id
    ON integration_rooms (external_room_id);
