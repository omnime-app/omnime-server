-- 확정 일정이 어느 **방**에서 왔는지. 지금까지 남던 source_channel_name은 사용자에게 보여 주는
-- 표시용 이름이라 판정에 쓸 수 없다 — 이름은 바뀌고 겹친다. 워크스페이스마다 #일반이 있고, 팀 이름이
-- 바뀌면 어제 만든 일정과 오늘 들어온 요청이 남남이 된다.
--
-- external_room_id는 제공자 안에서 변하지 않는다. 변경·취소의 대상 판정이 "같은 방에서 왔는가"를
-- 물을 때 맞대 보는 값이 이것이고, 이름은 그대로 화면에만 남는다.
--
-- 이미 쌓인 행은 NULL로 남는다. 백필하려면 그 일정을 낳은 메시지가 아직 있어야 하는데 연동이 끊기면
-- 함께 지워지므로 전부는 되메울 수 없다. 그래서 판정에서 NULL은 벌점이 아니라 "방 모름"이라는
-- 중간 등급이다 — 낮게 두면 이 기능을 켜는 순간 예전 일정이 통째로 후보에서 밀린다.
ALTER TABLE schedules ADD COLUMN source_room_id VARCHAR(255);

-- 같은 방에서 최근에 온 일정을 되짚는 조회(재공지로 같은 일정이 두 번 생기는 것을 막는다)가 이
-- 순서로 연다. 출처가 없는 일정이 대다수라 부분 인덱스로 두어야 인덱스가 연동 일정만큼만 커진다.
CREATE INDEX idx_schedules_source_room
    ON schedules(user_id, source_platform, source_room_id, start_at)
    WHERE source_room_id IS NOT NULL;
